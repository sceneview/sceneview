import { PACKAGE_VERSION } from "./generated/version.js";

interface GitHubIssue {
  number: number;
  title: string;
  html_url: string;
  body: string | null;
  labels: Array<{ name: string }>;
  created_at: string;
  updated_at: string;
  user: { login: string };
}

interface CacheEntry {
  data: string;
  fetchedAt: number;
}

// Cache for 10 minutes — avoids hammering the GitHub API on every tool call
const CACHE_TTL_MS = 10 * 60 * 1000;
let cache: CacheEntry | null = null;

export async function fetchKnownIssues(): Promise<string> {
  const now = Date.now();
  if (cache && now - cache.fetchedAt < CACHE_TTL_MS) {
    return cache.data;
  }

  let issues: GitHubIssue[] = [];
  let fetchError: string | null = null;

  try {
    const response = await fetch(
      "https://api.github.com/repos/sceneview/sceneview/issues?state=open&per_page=30",
      {
        headers: {
          Accept: "application/vnd.github+json",
          // Plumb the actual MCP package version so GitHub abuse-watch
          // logs show which MCP build is hitting them — was hardcoded
          // to "3.5.4" pre-#941, far behind the current release.
          "User-Agent": `sceneview-mcp/${PACKAGE_VERSION}`,
          "X-GitHub-Api-Version": "2022-11-28",
        },
      }
    );

    if (!response.ok) {
      fetchError = `GitHub API returned ${response.status}: ${response.statusText}`;
    } else {
      const json = await response.json();
      if (!Array.isArray(json)) {
        fetchError = "GitHub API returned unexpected response format (expected array).";
      } else {
        issues = json
          .filter(
            (item: unknown): item is Record<string, unknown> =>
              typeof item === "object" &&
              item !== null &&
              typeof (item as Record<string, unknown>).number === "number" &&
              typeof (item as Record<string, unknown>).title === "string"
          )
          .map(normalizeIssue);
      }
    }
  } catch (err) {
    fetchError = `Failed to fetch issues: ${err instanceof Error ? err.message : String(err)}`;
  }

  const result = formatIssues(issues, fetchError);
  cache = { data: result, fetchedAt: now };
  return result;
}

/**
 * Coerce a loosely-validated GitHub API item into a complete {@link GitHubIssue}.
 *
 * The upstream type guard only asserts `number` + `title`. A malformed API
 * response — or a partial item served during a GitHub incident — can be
 * missing `user`, `labels` or `updated_at`. Reading those unconditionally in
 * `formatIssues` throws a `TypeError` and takes down the whole
 * `sceneview://known-issues` resource. Default every optional field here so
 * formatting can never crash.
 */
function normalizeIssue(item: Record<string, unknown>): GitHubIssue {
  const rawLabels = item.labels;
  const labels: Array<{ name: string }> = Array.isArray(rawLabels)
    ? rawLabels
        .map((l): { name: string } | null => {
          if (typeof l === "string") return { name: l };
          if (l !== null && typeof l === "object") {
            const name = (l as Record<string, unknown>).name;
            if (typeof name === "string") return { name };
          }
          return null;
        })
        .filter((l): l is { name: string } => l !== null)
    : [];

  const rawUser = item.user;
  const login =
    rawUser !== null &&
    typeof rawUser === "object" &&
    typeof (rawUser as Record<string, unknown>).login === "string"
      ? ((rawUser as Record<string, unknown>).login as string)
      : "unknown";

  const updatedAt = typeof item.updated_at === "string" ? item.updated_at : "";
  const createdAt = typeof item.created_at === "string" ? item.created_at : "";

  return {
    number: item.number as number,
    title: item.title as string,
    html_url: typeof item.html_url === "string" ? item.html_url : "",
    body: typeof item.body === "string" ? item.body : null,
    labels,
    created_at: createdAt,
    updated_at: updatedAt,
    user: { login },
  };
}

function formatIssues(issues: GitHubIssue[], fetchError: string | null): string {
  const lines: string[] = ["# SceneView — Open GitHub Issues\n"];

  if (fetchError) {
    lines.push(`> ⚠️ ${fetchError}. Showing cached data if available.\n`);
  } else {
    lines.push(
      `*Fetched live from GitHub — ${issues.length} open issue(s). Cached for 10 minutes.*\n`
    );
  }

  if (issues.length === 0) {
    lines.push("No open issues. 🎉");
    return lines.join("\n");
  }

  // Group by label: bugs first, then questions/other
  const bugs = issues.filter((i) => i.labels.some((l) => l.name === "bug"));
  const others = issues.filter((i) => !i.labels.some((l) => l.name === "bug"));

  const renderGroup = (title: string, group: GitHubIssue[]) => {
    if (group.length === 0) return;
    lines.push(`## ${title}\n`);
    for (const issue of group) {
      const labelStr =
        issue.labels.length > 0 ? ` [${issue.labels.map((l) => l.name).join(", ")}]` : "";
      lines.push(`### #${issue.number} — ${issue.title}${labelStr}`);
      lines.push(`*Opened by @${issue.user.login} · ${issue.updated_at.slice(0, 10)}*`);
      lines.push(issue.html_url);

      // Include first 300 chars of body as context
      if (issue.body) {
        const excerpt = issue.body
          .replace(/\r\n/g, "\n")
          .replace(/```[\s\S]*?```/g, "[code block]") // strip code blocks for brevity
          .trim()
          .slice(0, 300);
        lines.push(`\n> ${excerpt.replace(/\n/g, "\n> ")}${issue.body.length > 300 ? "…" : ""}`);
      }
      lines.push("");
    }
  };

  renderGroup("🐛 Bug Reports", bugs);
  renderGroup("📋 Other Issues", others);

  return lines.join("\n");
}
