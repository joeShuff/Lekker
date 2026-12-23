// Picks the next version and claims it by creating its git tag. The day's first build is just the
// date, such as 2026.12.23, and later ones add a number: 2026.12.23.1, 2026.12.23.2. Edge builds end
// in "e" and have their own count (2026.12.23e, 2026.12.23.1e), so they don't use up release numbers.
// Usage: claim-version.mjs [--edge]. DRY_RUN=1 prints without tagging.
import { appendFileSync } from "node:fs";
import { pathToFileURL } from "node:url";
import { api } from "./github.mjs";

/** The date in the UK, so a late evening build isn't dated by another time zone. */
export function today(now = new Date()) {
  const parts = new Intl.DateTimeFormat("en-GB", {
    timeZone: "Europe/London",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  }).formatToParts(now);
  return ["year", "month", "day"].map((type) => parts.find((p) => p.type === type).value).join(".");
}

/** `tags` are all the existing tag names, or at least that day's. */
export function nextVersion(tags, date, edge) {
  const suffix = edge ? "e" : "";
  const builds = tags
    .filter((tag) => tag.startsWith(date))
    .map((tag) => tag.slice(date.length).match(/^(?:\.(\d+))?(e?)$/))
    .filter((match) => match?.[2] === suffix)
    .map((match) => Number(match[1] ?? 0));
  if (builds.length === 0) return `${date}${suffix}`;
  return `${date}.${Math.max(...builds) + 1}${suffix}`;
}

async function main() {
  const edge = process.argv.includes("--edge");
  for (let attempt = 1; ; attempt++) {
    const date = today();
    const refs = await api(`git/matching-refs/tags/${date}`);
    const version = nextVersion(refs.map((r) => r.ref.slice("refs/tags/".length)), date, edge);
    if (!process.env.DRY_RUN) {
      try {
        await api("git/refs", {
          method: "POST",
          body: JSON.stringify({ ref: `refs/tags/${version}`, sha: process.env.GITHUB_SHA }),
        });
      } catch (e) {
        // Another build can take the number between reading the tags and creating this one.
        if (attempt < 5 && e.message.includes("already exists")) continue;
        throw e;
      }
    }
    console.log(version);
    if (process.env.GITHUB_OUTPUT) appendFileSync(process.env.GITHUB_OUTPUT, `version=${version}\n`);
    return;
  }
}

if (import.meta.url === pathToFileURL(process.argv[1]).href) await main();
