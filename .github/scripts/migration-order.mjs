// Gives every open PR into develop a "migration-order" commit status. It fails when the PR adds a
// Flyway migration that isn't the next number after the ones on develop, so a later migration can't
// be merged (and run on the live database) before an earlier one.
//
// A draft PR doesn't hold its number: later migrations can skip it, and the draft then has to be
// renumbered before it can merge. Leaving a number unused is fine, Flyway only minds the order.
//
// Every run checks all open PRs, because a merge into develop changes the answer for the others.
// Reads everything through the API and never runs a PR's code. DRY_RUN=1 prints without posting.
import { pathToFileURL } from "node:url";
import { all, api } from "./github.mjs";

export const DIR = "backend/src/main/resources/db/migration";
const CONTEXT = "migration-order";

const versioned = (names) => names.filter((n) => /^V.*\.sql$/.test(n));
const version = (name) => Number(name.match(/^V(\d+)__/)?.[1] ?? NaN);

/** The numbers that only draft PRs add. Each PR is `{ draft, added }`, with file names in `added`. */
export function draftOnly(prs) {
  const numbers = (draft) => prs.filter((pr) => pr.draft === draft).flatMap((pr) => versioned(pr.added).map(version));
  const ready = numbers(false);
  return numbers(true).filter((v) => !ready.includes(v));
}

/** The first two are file names, such as "V6__applied_changes.sql". `skippable` is from draftOnly. */
export function check(onDevelop, addedByPr, skippable = []) {
  // A PR stacked on another still lists that PR's migrations after a squash merge.
  const added = versioned(addedByPr).filter((n) => !onDevelop.includes(n));
  if (added.length === 0) return { ok: true, description: "No new migrations" };

  const badName = added.find((n) => Number.isNaN(version(n)));
  if (badName) return { ok: false, description: `${badName} should be named V<number>__name.sql` };

  const versions = added.map(version).sort((a, b) => a - b);
  let latest = Math.max(0, ...versioned(onDevelop).map(version));
  for (const v of versions) {
    if (v <= latest) return { ok: false, description: `V${v} is taken or too late, renumber it` };
    for (let missing = v - 1; missing > latest; missing--) {
      if (!skippable.includes(missing)) {
        return { ok: false, description: `V${v} has to wait until V${missing} is merged` };
      }
    }
    latest = v;
  }
  return { ok: true, description: `Next in order: ${versions.map((v) => `V${v}`).join(", ")}` };
}

export async function checkOpenPrs() {
  const onDevelop = (await api(`contents/${DIR}?ref=develop`)).map((f) => f.name);
  const prs = await all("pulls?state=open&base=develop");
  for (const pr of prs) {
    pr.added = (await all(`pulls/${pr.number}/files`))
      .filter((f) => ["added", "renamed", "copied"].includes(f.status) && f.filename.startsWith(`${DIR}/`))
      .map((f) => f.filename.slice(DIR.length + 1));
  }
  const skippable = draftOnly(prs);
  for (const pr of prs) {
    const { ok, description } = check(onDevelop, pr.added, skippable);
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

if (import.meta.url === pathToFileURL(process.argv[1]).href) await checkOpenPrs();
