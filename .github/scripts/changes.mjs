// Lists the pull requests merged between two commits, for the release PR and the release notes.
// Usage: changes.mjs <from> <to>, where each is a branch, tag or commit.
import { pathToFileURL } from "node:url";
import { api } from "./github.mjs";

/** The PR numbers in commit messages, from merge commits and squash merges. Leaves out PRs between main and develop. */
export function mergedPrs(messages) {
  const numbers = messages
    .map((message) => message.split("\n")[0])
    .filter((title) => !/^Merge pull request #\d+ from [^/]+\/(develop|main)$/.test(title))
    .map((title) => title.match(/^Merge pull request #(\d+) |\(#(\d+)\)$/))
    .map((match) => Number(match?.[1] ?? match?.[2]))
    .filter(Boolean);
  return [...new Set(numbers)];
}

/** The commits in `to` that aren't in `from`, and a Markdown list of their PRs. */
export async function changes(from, to) {
  const messages = [];
  for (let page = 1; ; page++) {
    const { commits } = await api(`compare/${from}...${to}?per_page=100&page=${page}`);
    messages.push(...commits.map((c) => c.commit.message));
    if (commits.length < 100) break;
  }
  // GitHub shows "#12" in a list as the PR's title.
  const list = mergedPrs(messages).map((number) => `- #${number}`).join("\n");
  return { commits: messages.length, list: list || "No pull requests, only direct commits." };
}

if (import.meta.url === pathToFileURL(process.argv[1]).href) {
  console.log((await changes(process.argv[2], process.argv[3])).list);
}
