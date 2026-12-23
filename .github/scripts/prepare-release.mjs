// Opens the PR that releases develop to main, or updates its description if it is already open.
// DRY_RUN=1 prints without opening it.
import { api } from "./github.mjs";
import { changes } from "./changes.mjs";
import { checkOpenPrs } from "./develop-only.mjs";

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
  const repo = process.env.GITHUB_REPOSITORY;
  const owner = repo.split("/")[0];
  const [open] = await api(`pulls?state=open&base=main&head=${owner}:develop`);
  let pr;
  try {
    pr = open
      ? await api(`pulls/${open.number}`, { method: "PATCH", body: JSON.stringify({ body }) })
      : await api("pulls", { method: "POST", body: JSON.stringify({ title, body, base: "main", head: "develop" }) });
  } catch (e) {
    if (!e.message.includes("not permitted to create")) throw e;
    throw new Error(
      "GitHub Actions isn't allowed to open pull requests here. Turn on \"Allow GitHub Actions to create and approve " +
        `pull requests" at https://github.com/${repo}/settings/actions, or open it yourself: ` +
        `https://github.com/${repo}/compare/main...develop?expand=1`,
    );
  }
  console.log(`${open ? "Updated" : "Opened"} ${pr.html_url}`);
  // A PR opened with the workflow's own token doesn't start other workflows, so post its check here.
  await checkOpenPrs();
}
