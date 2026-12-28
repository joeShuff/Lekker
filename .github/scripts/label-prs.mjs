// Labels every open PR with the areas it touches ("area: backend") and its size ("size: small").
//
// Only labels starting with "area: " or "size: " are added or removed, so any others are left
// alone. Missing labels are created, and their colours can then be changed on GitHub.
// Reads everything through the API and never runs a PR's code. DRY_RUN=1 prints without labelling.
import { pathToFileURL } from "node:url";
import { all, api } from "./github.mjs";

// A file counts towards every area it matches, so a migration is both backend and database.
const AREAS = {
  frontend: { color: "1d76db", description: "The web app", files: /^frontend\/(?!.*\.md$)/ },
  backend: { color: "5319e7", description: "The server", files: /^backend\/(?!.*\.md$)/ },
  app: { color: "0e8a16", description: "The Android and iOS app", files: /^app\/(?!.*\.md$)/ },
  shared: { color: "006b75", description: "Code or data used by more than one part", files: /^shared\/(?!.*\.md$)/ },
  database: { color: "b60205", description: "Adds a database migration", files: /^backend\/src\/main\/resources\/db\// },
  docs: { color: "c5def5", description: "Documentation", files: /^docs\/|\.md$/ },
  infra: {
    color: "bfd4f2",
    description: "GitHub Actions and Docker",
    files: /^(\.github\/|Dockerfile$|docker-compose\.yml$|\.dockerignore$|backup\/|\.env\.example$)/,
  },
};

// By lines added plus lines removed. The first size the PR is under wins.
const SIZES = {
  small: { color: "c2e0c6", description: "Under 200 changed lines", under: 200 },
  medium: { color: "fef2c0", description: "200 to 999 changed lines", under: 1000 },
  large: { color: "f9d0c4", description: "1,000 changed lines or more", under: Infinity },
};

// Written by tools, so they don't make a PR any bigger to review.
const GENERATED = /(^|\/)(package-lock\.json|gradlew|gradlew\.bat)$/;

const LABELS = Object.fromEntries([
  ...Object.entries(AREAS).map(([name, label]) => [`area: ${name}`, label]),
  ...Object.entries(SIZES).map(([name, label]) => [`size: ${name}`, label]),
]);

/** Takes the files as GitHub's "list pull request files" returns them. */
export function labelsFor(files) {
  // A moved file affects the place it left too.
  const paths = files.flatMap((f) => [f.filename, f.previous_filename]).filter(Boolean);
  const areas = Object.keys(AREAS).filter((name) => paths.some((path) => AREAS[name].files.test(path)));

  const lines = files
    .filter((f) => !GENERATED.test(f.filename))
    .reduce((sum, f) => sum + f.additions + f.deletions, 0);
  const size = Object.keys(SIZES).find((name) => lines < SIZES[name].under);

  return [...areas.map((name) => `area: ${name}`), `size: ${size}`];
}

async function createMissingLabels() {
  const existing = (await all("labels")).map((l) => l.name.toLowerCase());
  for (const [name, { color, description }] of Object.entries(LABELS)) {
    if (existing.includes(name)) continue;
    await api("labels", { method: "POST", body: JSON.stringify({ name, color, description }) });
  }
}

async function main() {
  if (!process.env.DRY_RUN) await createMissingLabels();
  for (const pr of await all("pulls?state=open")) {
    const wanted = labelsFor(await all(`pulls/${pr.number}/files`));
    const current = pr.labels.map((l) => l.name);
    const add = wanted.filter((name) => !current.includes(name));
    const remove = current.filter((name) => /^(area|size): /.test(name) && !wanted.includes(name));
    console.log(`#${pr.number} ${wanted.join(", ")}${remove.length ? ` (removing ${remove.join(", ")})` : ""}`);
    if (process.env.DRY_RUN) continue;
    if (add.length) {
      await api(`issues/${pr.number}/labels`, { method: "POST", body: JSON.stringify({ labels: add }) });
    }
    for (const name of remove) {
      await api(`issues/${pr.number}/labels/${encodeURIComponent(name)}`, { method: "DELETE" });
    }
  }
}

if (import.meta.url === pathToFileURL(process.argv[1]).href) await main();
