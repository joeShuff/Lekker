// Calls to the GitHub API for this repository, shared by the scripts here.

export async function api(path, options = {}) {
  const res = await fetch(`https://api.github.com/repos/${process.env.GITHUB_REPOSITORY}/${path}`, {
    ...options,
    headers: { Accept: "application/vnd.github+json", Authorization: `Bearer ${process.env.GITHUB_TOKEN}` },
  });
  if (!res.ok) throw new Error(`${path}: ${res.status} ${await res.text()}`);
  return res.json();
}

export async function all(path) {
  const items = [];
  for (let page = 1; ; page++) {
    const batch = await api(`${path}${path.includes("?") ? "&" : "?"}per_page=100&page=${page}`);
    items.push(...batch);
    if (batch.length < 100) return items;
  }
}

/** Runs [work] for every PR, so one that goes wrong doesn't stop the others being checked. Fails at the end if any did. */
export async function eachPr(prs, work) {
  for (const pr of prs) {
    try {
      await work(pr);
    } catch (e) {
      console.error(`#${pr.number} failed: ${e.message}`);
      process.exitCode = 1;
    }
  }
}

/** Opens a PR between two branches of this repository, or updates its description if it is already open. */
export async function openPr({ head, base, title, body }) {
  const repo = process.env.GITHUB_REPOSITORY;
  const [open] = await api(`pulls?state=open&base=${base}&head=${repo.split("/")[0]}:${head}`);
  let pr;
  try {
    pr = open
      ? await api(`pulls/${open.number}`, { method: "PATCH", body: JSON.stringify({ body }) })
      : await api("pulls", { method: "POST", body: JSON.stringify({ title, body, base, head }) });
  } catch (e) {
    if (!e.message.includes("not permitted to create")) throw e;
    throw new Error(
      "GitHub Actions isn't allowed to open pull requests here. Turn on \"Allow GitHub Actions to create and approve " +
        `pull requests" at https://github.com/${repo}/settings/actions, or open it yourself: ` +
        `https://github.com/${repo}/compare/${base}...${head}?expand=1`,
    );
  }
  console.log(`${open ? "Updated" : "Opened"} ${pr.html_url}`);
}
