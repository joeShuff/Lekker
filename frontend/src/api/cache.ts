import type { QueryClient, QueryKey } from "@tanstack/react-query";

/** Where the browser keeps the last data, so the app opens without a signal. */
export const CACHE_KEY = "lekker.cache";

/** Undoes a change that failed, unless the data has been forgotten since: they may have signed out while it was being sent. */
export function putBack<T>(qc: QueryClient, key: QueryKey, before: T | undefined) {
  if (before !== undefined) qc.setQueryData<T>(key, (now: T | undefined) => (now === undefined ? undefined : before));
}
