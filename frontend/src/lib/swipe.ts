import { useEffect, useRef, useState, type MouseEvent, type PointerEvent } from "react";

const MOVE_PX = 10;
const SLIDE_OUT_MS = 150;

/** How far left a row of this width has to go before letting go removes it. */
const threshold = (width: number) => Math.min(width * 0.35, 140);

/**
 * Lets a row be swiped left. Spread [bind] on the part that moves and shift it by [dx].
 * It needs `touch-action: pan-y`, so the browser keeps up and down for scrolling.
 * [armed] is true once letting go would call [onSwipe].
 */
export function useSwipeLeft(onSwipe: () => void, enabled = true) {
  const [dx, setDx] = useState(0);
  const [dragging, setDragging] = useState(false);
  const [armed, setArmed] = useState(false);
  const start = useRef<{ x: number; y: number; width: number } | null>(null);
  const swiping = useRef(false);
  const swiped = useRef(false);
  const timer = useRef<ReturnType<typeof setTimeout>>(undefined);
  useEffect(() => () => clearTimeout(timer.current), []);

  const reset = () => {
    start.current = null;
    swiping.current = false;
    setDragging(false);
    setArmed(false);
    setDx(0);
  };

  const bind = {
    onPointerDown: (e: PointerEvent<HTMLElement>) => {
      swiped.current = false;
      if (!enabled || e.button !== 0 || !e.isPrimary) return;
      start.current = { x: e.clientX, y: e.clientY, width: e.currentTarget.offsetWidth };
    },
    onPointerMove: (e: PointerEvent<HTMLElement>) => {
      const s = start.current;
      if (!s || !e.isPrimary) return;
      const x = e.clientX - s.x;
      const y = e.clientY - s.y;
      if (!swiping.current) {
        if (Math.hypot(x, y) <= MOVE_PX) return;
        // The first real movement decides: anything but left is a scroll or a stray drag.
        if (x >= 0 || Math.abs(x) <= Math.abs(y)) {
          start.current = null;
          return;
        }
        swiping.current = true;
        swiped.current = true;
        setDragging(true);
        e.currentTarget.setPointerCapture?.(e.pointerId);
      }
      setDx(Math.min(0, x));
      setArmed(-x >= threshold(s.width));
    },
    onPointerUp: (e: PointerEvent<HTMLElement>) => {
      const s = start.current;
      if (!s || !swiping.current || s.x - e.clientX < threshold(s.width)) return reset();
      start.current = null;
      swiping.current = false;
      setDragging(false);
      setDx(-s.width);
      timer.current = setTimeout(onSwipe, SLIDE_OUT_MS);
    },
    onPointerCancel: reset,
    // With a mouse, letting go also clicks: that shouldn't tick the item off.
    onClickCapture: (e: MouseEvent) => {
      if (!swiped.current) return;
      swiped.current = false;
      e.preventDefault();
      e.stopPropagation();
    },
  };

  return { dx, dragging, armed, bind };
}
