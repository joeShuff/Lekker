import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render } from "@testing-library/react";
import { useSwipeLeft } from "./swipe";

function Row({ onSwipe, onTap, enabled }: { onSwipe: () => void; onTap: () => void; enabled?: boolean }) {
  return <div {...useSwipeLeft(onSwipe, enabled).bind}><button onClick={onTap}>Milk</button></div>;
}

describe("useSwipeLeft", () => {
  beforeEach(() => {
    vi.useFakeTimers();
    vi.spyOn(HTMLElement.prototype, "offsetWidth", "get").mockReturnValue(300);
    // jsdom has no real pointers to capture.
    HTMLElement.prototype.setPointerCapture = vi.fn();
  });
  afterEach(() => {
    cleanup();
    vi.restoreAllMocks();
    vi.useRealTimers();
  });

  /** Drags from (200, 50) by way of the first point to the last, lets go, and clicks as a mouse would. */
  const drag = (points: [number, number][], enabled = true) => {
    const onSwipe = vi.fn();
    const onTap = vi.fn();
    const el = render(<Row onSwipe={onSwipe} onTap={onTap} enabled={enabled} />).getByText("Milk");
    const at = ([clientX, clientY]: [number, number]) => ({ button: 0, isPrimary: true, clientX, clientY });
    fireEvent.pointerDown(el, at([200, 50]));
    points.forEach((p) => fireEvent.pointerMove(el, at(p)));
    fireEvent.pointerUp(el, at(points.at(-1) ?? [200, 50]));
    fireEvent.click(el);
    vi.advanceTimersByTime(500);
    return { onSwipe, onTap };
  };

  it("removes after a long swipe left, without tapping", () => {
    const { onSwipe, onTap } = drag([[180, 52], [60, 55]]);
    expect(onSwipe).toHaveBeenCalledOnce();
    expect(onTap).not.toHaveBeenCalled();
  });

  it("springs back after a short swipe, without tapping", () => {
    const { onSwipe, onTap } = drag([[180, 50], [150, 50]]);
    expect(onSwipe).not.toHaveBeenCalled();
    expect(onTap).not.toHaveBeenCalled();
  });

  it("ignores scrolling, even if the finger drifts left later", () => {
    expect(drag([[195, 80], [40, 90]]).onSwipe).not.toHaveBeenCalled();
  });

  it("ignores swipes to the right, and rows that can't be swiped", () => {
    expect(drag([[230, 50], [299, 50]]).onSwipe).not.toHaveBeenCalled();
    cleanup();
    expect(drag([[180, 50], [40, 50]], false).onSwipe).not.toHaveBeenCalled();
  });

  it("leaves a tap alone", () => {
    const { onSwipe, onTap } = drag([]);
    expect(onSwipe).not.toHaveBeenCalled();
    expect(onTap).toHaveBeenCalledOnce();
  });
});
