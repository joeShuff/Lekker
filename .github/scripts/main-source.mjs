// Gives every open PR into main a "main-source" commit status, which fails unless the PR is from
// this repository's develop branch (a release) or a hotfix/ branch. DRY_RUN=1 prints without posting.
import { pathToFileURL } from "node:url";
import { all, api } from "./github.mjs";
import { DIR as MIGRATIONS } from "./migration-order.mjs";

/** Takes a PR and its files as GitHub's API returns them. `head.repo` is null when a fork has been deleted. */
export function check(pr, files) {
  const ownBranch = pr.head.repo?.full_name === pr.base.repo.full_name;
  if (ownBranch && pr.head.ref === "develop") return { ok: true, description: "Release from develop" };
  if (!ownBranch || !pr.head.ref.startsWith("hotfix/")) {
    return { ok: false, description: "Only develop and hotfix/ branches merge into main. Change the base to develop" };
  }
  // A hotfix's migration would run on the live database before any lower numbers waiting on
  // develop, and Flyway then refuses to start with those.
  if (files.some((f) => f.filename.startsWith(`${MIGRATIONS}/`))) {
    return { ok: false, description: "A hotfix can't change migrations. Release it through develop" };
  }
  return { ok: true, description: "Hotfix" };
}

export async function checkOpenPrs() {
  for (const pr of await all("pulls?state=open&base=main")) {
    const { ok, description } = check(pr, await all(`pulls/${pr.number}/files`));
    console.log(`#${pr.number} ${ok ? "ok" : "BLOCKED"}: ${description}`);
    if (process.env.DRY_RUN) continue;
    await api(`statuses/${pr.head.sha}`, {
      method: "POST",
      body: JSON.stringify({ context: "main-source", state: ok ? "success" : "failure", description }),
    });
  }
}

if (import.meta.url === pathToFileURL(process.argv[1]).href) await checkOpenPrs();
