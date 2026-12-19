import { useEffect, useRef } from "react";

type Marked = { lekkerSheet?: string } | null;
const marked = () => (window.history.state as Marked)?.lekkerSheet;

// A sheet that has just closed leaves its history entry here for a moment, so a sheet that opens
// straight after (or React's StrictMode re-running the effect) takes it over instead of going back.
let leaving: { marker: string; timer: ReturnType<typeof setTimeout> } | null = null;

/**
 * While [open], the system back button (or gesture) calls [onClose] instead of leaving the page.
 * It adds a history entry with the same URL when the sheet opens, and removes it again when the
 * sheet is closed some other way.
 */
export function useCloseOnBack(open: boolean, onClose: () => void) {
  const close = useRef(onClose);
  useEffect(() => {
    close.current = onClose;
  });

  useEffect(() => {
    if (!open) return;
    let marker: string;
    if (leaving && marked() === leaving.marker) {
      clearTimeout(leaving.timer);
      marker = leaving.marker;
    } else {
      marker = Math.random().toString(36).slice(2);
      // Keep React Router's own state (key, idx) so it sees the same page.
      window.history.pushState({ ...window.history.state, lekkerSheet: marker }, "");
    }
    leaving = null;

    const onPop = () => {
      if (marked() !== marker) close.current();
    };
    window.addEventListener("popstate", onPop);
    return () => {
      window.removeEventListener("popstate", onPop);
      // Already gone: back was pressed, or the sheet navigated somewhere else.
      if (marked() !== marker) return;
      const timer = setTimeout(() => {
        leaving = null;
        if (marked() === marker) window.history.back();
      });
      leaving = { marker, timer };
    };
  }, [open]);
}
