// Opens the PR that releases develop to main, or updates its description if it is already open.
// DRY_RUN=1 prints without opening it.
import { openPr } from "./github.mjs";
import { changes } from "./changes.mjs";
import { checkOpenPrs } from "./main-source.mjs";

const { commits, list } = await changes("main", "develop");
if (commits === 0) throw new Error("Nothing to release: everything on develop is already on main.");

const title = "Release develop to main";
const body = `Merging this builds the next version from \`main\` and publishes it as \`latest\`.

Use a merge commit, not squash or rebase, so \`main\` and \`develop\` keep the same history.

## Changes

${list}
`;

if (process.env.DRY_RUN) {
  console.log(`${title}\n\n${body}`);
} else {
  await openPr({ head: "develop", base: "main", title, body });
  // A PR opened with the workflow's own token doesn't start other workflows, so post its check here.
  await checkOpenPrs();
}
