import { useCallback, useEffect, useState } from "react";

/** Ticked items stay where they are until the list has been left alone for this long. */
export const LINGER_MS = 10_000;

export interface Lingering<T> {
  item: T;
  /** The ids shown above it when it was ticked, top first, to keep its place. */
  above: number[];
}

/** Puts [lingering] items back among [items] where they were. One that is in both keeps its place but shows the fresh copy. */
export function withLingering<T extends { id: number }>(items: T[], lingering: Lingering<T>[]): T[] {
  const kept = new Set(lingering.map((l) => l.item.id));
  const result = items.filter((i) => !kept.has(i.id));
  for (const { item, above } of lingering) {
    const ids = new Map(result.map((i, index) => [i.id, index]));
    const neighbour = above.findLast((id) => ids.has(id));
    result.splice(neighbour === undefined ? 0 : ids.get(neighbour)! + 1, 0, items.find((i) => i.id === item.id) ?? item);
  }
  return result;
}

/**
 * Remembers items that were just ticked. They all leave together, [LINGER_MS] after the last
 * [keep] or [touch], so rows never move while someone is still using the list.
 */
export function useLingering<T extends { id: number }>() {
  const [lingering, setLingering] = useState<Lingering<T>[]>([]);

  useEffect(() => {
    if (!lingering.length) return;
    const timer = setTimeout(() => setLingering([]), LINGER_MS);
    return () => clearTimeout(timer);
  }, [lingering]);

  const keep = useCallback((item: T, shown: T[]) => {
    const above = shown.slice(0, shown.findIndex((i) => i.id === item.id)).map((i) => i.id);
    setLingering((old) => (old.some((l) => l.item.id === item.id) ? [...old] : [...old, { item, above }]));
  }, []);
  // A new array restarts the timer.
  const touch = useCallback(() => setLingering((old) => (old.length ? [...old] : old)), []);

  return { lingering, keep, touch };
}
