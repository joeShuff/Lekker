// After a hotfix reaches main, opens the PR that brings it back to develop. Does nothing after a
// normal release, because develop already has all of it. DRY_RUN=1 prints without opening it.
import { api, openPr } from "./github.mjs";
import { changes } from "./changes.mjs";
import { checkOpenPrs } from "./migration-order.mjs";

// What main has changed since it last shared a commit with develop.
const { files } = await api("compare/develop...main");
if (files.length === 0) {
  console.log("develop already has everything on main.");
} else {
  const pr = {
    head: "main",
    base: "develop",
    title: "Bring hotfix back to develop",
    body: `Without this, edge builds don't have the fix. Use a merge commit, not squash or rebase, so \`main\` and \`develop\` keep the same history.

## Changes

${(await changes("develop", "main")).list}
`,
  };
  if (process.env.DRY_RUN) {
    console.log(`${pr.title}\n\n${pr.body}`);
  } else {
    await openPr(pr);
    // A PR opened with the workflow's own token doesn't start other workflows, so post its check here.
    await checkOpenPrs();
  }
}
