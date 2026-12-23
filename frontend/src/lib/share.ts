/** Where a shared recipe opens. App.tsx shows this page without signing in. */
export const sharePath = (token: string) => `/share/${token}`;

/** The token when the address is a share link, otherwise null. */
export function shareToken(path: string): string | null {
  return path.match(/^\/share\/([\w-]+)\/?$/)?.[1] ?? null;
}
