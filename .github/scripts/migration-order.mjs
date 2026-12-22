// Gives every open PR into main a "migration-order" commit status. It fails when the PR adds a
// Flyway migration that isn't the next number after the ones on main, so a later migration can't
// be merged (and run on the live database) before an earlier one.
//
// Every run checks all open PRs, because a merge into main changes the answer for the others.
// Reads everything through the API and never runs a PR's code. DRY_RUN=1 prints without posting.
import { pathToFileURL } from "node:url";

const DIR = "backend/src/main/resources/db/migration";
const CONTEXT = "migration-order";

/** Both arguments are file names, such as "V6__applied_changes.sql". */
export function check(onMain, addedByPr) {
  const versioned = (names) => names.filter((n) => /^V.*\.sql$/.test(n));
  const version = (name) => Number(name.match(/^V(\d+)__/)?.[1] ?? NaN);

  // A PR stacked on another still lists that PR's migrations after a squash merge.
  const added = versioned(addedByPr).filter((n) => !onMain.includes(n));
  if (added.length === 0) return { ok: true, description: "No new migrations" };

  const badName = added.find((n) => Number.isNaN(version(n)));
  if (badName) return { ok: false, description: `${badName} should be named V<number>__name.sql` };

  const versions = added.map(version).sort((a, b) => a - b);
  let latest = Math.max(0, ...versioned(onMain).map(version));
  for (const v of versions) {
    if (v <= latest) return { ok: false, description: `V${v} is already taken, renumber it` };
    if (v > latest + 1) return { ok: false, description: `V${v} has to wait until V${v - 1} is merged` };
    latest = v;
  }
  return { ok: true, description: `Next in order: ${versions.map((v) => `V${v}`).join(", ")}` };
}

async function api(path, options = {}) {
  const res = await fetch(`https://api.github.com/repos/${process.env.GITHUB_REPOSITORY}/${path}`, {
    ...options,
    headers: { Accept: "application/vnd.github+json", Authorization: `Bearer ${process.env.GITHUB_TOKEN}` },
  });
  if (!res.ok) throw new Error(`${path}: ${res.status} ${await res.text()}`);
  return res.json();
}

async function all(path) {
  const items = [];
  for (let page = 1; ; page++) {
    const batch = await api(`${path}${path.includes("?") ? "&" : "?"}per_page=100&page=${page}`);
    items.push(...batch);
    if (batch.length < 100) return items;
  }
}

async function main() {
  const onMain = (await api(`contents/${DIR}?ref=main`)).map((f) => f.name);
  for (const pr of await all("pulls?state=open&base=main")) {
    const added = (await all(`pulls/${pr.number}/files`))
      .filter((f) => ["added", "renamed", "copied"].includes(f.status) && f.filename.startsWith(`${DIR}/`))
      .map((f) => f.filename.slice(DIR.length + 1));
    const { ok, description } = check(onMain, added);
    console.log(`#${pr.number} ${ok ? "ok" : "BLOCKED"}: ${description}`);
    if (process.env.DRY_RUN) continue;
    await api(`statuses/${pr.head.sha}`, {
      method: "POST",
      body: JSON.stringify({
        context: CONTEXT,
        state: ok ? "success" : "failure",
        description: description.slice(0, 140), // GitHub's limit
      }),
    });
  }
}

if (import.meta.url === pathToFileURL(process.argv[1]).href) await main();
