import { useCallback, useEffect, useRef, useState } from "react";

export const UNDO_MS = 6_000;

/**
 * Holds removed items back for [UNDO_MS] so they can be undone, then hands them to [commit].
 * Leaving the page or the app commits them straight away, so a removal is never forgotten.
 */
export function useUndoableRemove<T>(commit: (item: T) => void) {
  const [removed, setRemoved] = useState<T[]>([]);
  const waiting = useRef<T[]>([]);
  const commitRef = useRef(commit);
  commitRef.current = commit;

  const set = useCallback((next: T[]) => {
    waiting.current = next;
    setRemoved(next);
  }, []);
  const flush = useCallback(() => {
    const items = waiting.current;
    if (!items.length) return;
    set([]);
    items.forEach((i) => commitRef.current(i));
  }, [set]);

  useEffect(() => {
    if (!removed.length) return;
    const timer = setTimeout(flush, UNDO_MS);
    return () => clearTimeout(timer);
  }, [removed, flush]);

  useEffect(() => {
    const onHide = () => document.visibilityState === "hidden" && flush();
    document.addEventListener("visibilitychange", onHide);
    return () => {
      document.removeEventListener("visibilitychange", onHide);
      flush();
    };
  }, [flush]);

  return {
    removed,
    remove: useCallback((item: T) => set([...waiting.current, item]), [set]),
    undo: useCallback(() => set([]), [set]),
  };
}
