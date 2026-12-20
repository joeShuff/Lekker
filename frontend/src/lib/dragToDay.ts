import { useEffect, useRef, useState, type DragEvent, type MouseEvent, type PointerEvent } from "react";

const HOLD_MS = 350;
const MOVE_PX = 8;
// Big enough to start scrolling above the bottom navigation bar on a phone.
const EDGE_PX = 100;

export interface Drag<T> {
  item: T;
  x: number;
  y: number;
  /** Where in the dragged element the pointer took hold, so the ghost doesn't jump. */
  offsetX: number;
  offsetY: number;
  width: number;
  /** The day under the pointer: the `data-day` of the nearest element that has one. */
  over: string | null;
}

/**
 * Drag items onto days. With a mouse a drag starts once the pointer moves; on a touch screen
 * the item is pressed and held first, so a swipe still scrolls the page. Holding near the top
 * or bottom of the screen scrolls it. Drop targets are elements with a `data-day` attribute.
 */
export function useDragToDay<T>(onDrop: (item: T, day: string) => void) {
  const [drag, setDrag] = useState<Drag<T> | null>(null);
  const dragRef = useRef<Drag<T> | null>(null);
  const dropRef = useRef(onDrop);
  dropRef.current = onDrop;
  const dragged = useRef(false);
  const cleanup = useRef<() => void>(() => {});

  const update = (next: Drag<T> | null) => {
    dragRef.current = next;
    setDrag(next);
  };

  useEffect(() => {
    // Once a touch drag has started, stop the page scrolling under the finger. This has to be
    // there before the touch starts and not be passive, or the browser won't wait for it.
    const onTouchMove = (e: TouchEvent) => dragRef.current && e.cancelable && e.preventDefault();
    window.addEventListener("touchmove", onTouchMove, { passive: false });
    return () => {
      window.removeEventListener("touchmove", onTouchMove);
      cleanup.current();
    };
  }, []);

  const dayAt = (x: number, y: number) =>
    document.elementFromPoint(x, y)?.closest<HTMLElement>("[data-day]")?.dataset.day ?? null;

  function bind(item: T) {
    return {
      onPointerDown: (e: PointerEvent<HTMLElement>) => {
        if (e.button !== 0 || dragRef.current) return;
        cleanup.current();
        dragged.current = false;
        const el = e.currentTarget;
        const sx = e.clientX;
        const sy = e.clientY;
        const touch = e.pointerType !== "mouse";
        let x = sx;
        let y = sy;
        let timer: ReturnType<typeof setTimeout> | undefined;
        let frame = 0;

        const start = () => {
          const r = el.getBoundingClientRect();
          dragged.current = true;
          navigator.vibrate?.(15);
          update({ item, x, y, offsetX: sx - r.left, offsetY: sy - r.top, width: r.width, over: dayAt(x, y) });
          frame = requestAnimationFrame(scroll);
        };
        // Near the top or bottom edge, scroll so days off screen can be reached.
        const scroll = () => {
          const d = dragRef.current;
          if (!d) return;
          const speed = y < EDGE_PX ? -(EDGE_PX - y) / 4 : y > innerHeight - EDGE_PX ? (y - innerHeight + EDGE_PX) / 4 : 0;
          if (speed) {
            window.scrollBy(0, speed);
            update({ ...d, over: dayAt(x, y) });
          }
          frame = requestAnimationFrame(scroll);
        };
        const move = (ev: globalThis.PointerEvent) => {
          x = ev.clientX;
          y = ev.clientY;
          const d = dragRef.current;
          if (d) update({ ...d, x, y, over: dayAt(x, y) });
          else if (Math.hypot(x - sx, y - sy) > MOVE_PX) {
            // A mouse starts dragging when it moves; a finger that moves before the hold is scrolling.
            if (touch) end();
            else start();
          }
        };
        const up = () => {
          const d = dragRef.current;
          end();
          if (d?.over) dropRef.current(d.item, d.over);
        };
        const key = (ev: KeyboardEvent) => ev.key === "Escape" && end();
        const end = () => {
          clearTimeout(timer);
          cancelAnimationFrame(frame);
          window.removeEventListener("pointermove", move);
          window.removeEventListener("pointerup", up);
          window.removeEventListener("pointercancel", end);
          window.removeEventListener("keydown", key);
          cleanup.current = () => {};
          if (dragRef.current) update(null);
        };
        cleanup.current = end;
        window.addEventListener("pointermove", move);
        window.addEventListener("pointerup", up);
        window.addEventListener("pointercancel", end);
        window.addEventListener("keydown", key);
        if (touch) timer = setTimeout(start, HOLD_MS);
      },
      // Pictures are draggable by default: the browser's own drag of the image would take over
      // the pointer (and cancel ours) when a meal is picked up by its photo.
      onDragStart: (e: DragEvent) => e.preventDefault(),
      // A long press on Android opens the context menu: hide it, the hold starts a drag instead.
      onContextMenu: (e: MouseEvent) => e.preventDefault(),
      // The click that ends a drag shouldn't also open the item.
      onClickCapture: (e: MouseEvent) => {
        if (dragged.current) {
          dragged.current = false;
          e.preventDefault();
          e.stopPropagation();
        }
      },
    };
  }

  return { drag, bind };
}
