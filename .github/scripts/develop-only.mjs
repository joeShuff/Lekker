// Gives every open PR into main a "develop-only" commit status, which fails unless the PR is from
// this repository's develop branch. DRY_RUN=1 prints without posting.
import { pathToFileURL } from "node:url";
import { all, api } from "./github.mjs";

/** Takes a PR as GitHub's API returns it. `head.repo` is null when a fork has been deleted. */
export function isRelease(pr) {
  return pr.head.ref === "develop" && pr.head.repo?.full_name === pr.base.repo.full_name;
}

export async function checkOpenPrs() {
  for (const pr of await all("pulls?state=open&base=main")) {
    const ok = isRelease(pr);
    console.log(`#${pr.number} ${ok ? "ok" : "BLOCKED"}: from ${pr.head.label}`);
    if (process.env.DRY_RUN) continue;
    await api(`statuses/${pr.head.sha}`, {
      method: "POST",
      body: JSON.stringify({
        context: "develop-only",
        state: ok ? "success" : "failure",
        description: ok ? "Release from develop" : "Only develop merges into main. Change this PR's base to develop",
      }),
    });
  }
}

if (import.meta.url === pathToFileURL(process.argv[1]).href) await checkOpenPrs();
