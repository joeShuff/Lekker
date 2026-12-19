import { useEffect, useRef, type MouseEvent, type PointerEvent } from "react";

const HOLD_MS = 450;
const MOVE_PX = 10;

/**
 * Props for an element that does [onTap] when tapped and [onHold] when pressed and held.
 * Moving the finger (to scroll) cancels both. A right click also counts as a hold.
 */
export function useLongPress(onTap: () => void, onHold: () => void) {
  const timer = useRef<ReturnType<typeof setTimeout>>(undefined);
  const start = useRef<{ x: number; y: number } | null>(null);
  const held = useRef(false);
  useEffect(() => () => clearTimeout(timer.current), []);

  const cancel = () => {
    clearTimeout(timer.current);
    start.current = null;
  };
  const hold = () => {
    held.current = true;
    cancel();
    navigator.vibrate?.(15);
    onHold();
  };

  return {
    onPointerDown: (e: PointerEvent) => {
      if (e.button !== 0) return;
      held.current = false;
      start.current = { x: e.clientX, y: e.clientY };
      clearTimeout(timer.current);
      timer.current = setTimeout(hold, HOLD_MS);
    },
    onPointerMove: (e: PointerEvent) => {
      const s = start.current;
      if (s && Math.hypot(e.clientX - s.x, e.clientY - s.y) > MOVE_PX) cancel();
    },
    onPointerUp: () => clearTimeout(timer.current),
    onPointerLeave: cancel,
    onPointerCancel: cancel,
    // Android fires contextmenu on a long press too: open the details once and hide the menu.
    onContextMenu: (e: MouseEvent) => {
      e.preventDefault();
      if (!held.current) hold();
    },
    onClick: () => {
      if (held.current) {
        held.current = false;
        return;
      }
      onTap();
    },
  };
}
