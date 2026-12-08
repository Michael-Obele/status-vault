/**
 * Our custom scheme is statussaver://<route>, so statussaver://statuses?new=1
 * becomes /statuses?new=1 and statussaver://viewer/<key> becomes /viewer/<key>.
 * Only routes that exist in the app are allowed: a deep link is untrusted input.
 */
const ROUTES = ["/", "/statuses", "/saved", "/settings", "/onboarding"];
const VIEWER = /^\/viewer\/[^/]+$/;

export function deepLinkTarget(url: string): string | null {
  try {
    const parsed = new URL(url);
    if (parsed.protocol !== "statussaver:") return null;
    const path =
      `${parsed.host ? `/${parsed.host}` : ""}${parsed.pathname}`.replace(
        /\/+$/,
        "",
      ) || "/";
    if (!ROUTES.includes(path) && !VIEWER.test(path)) return null;
    return `${path}${parsed.search}`;
  } catch {
    return null;
  }
}
