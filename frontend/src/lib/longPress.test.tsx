import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render } from "@testing-library/react";
import { useLongPress } from "./longPress";

function Row({ onTap, onHold }: { onTap: () => void; onHold: () => void }) {
  return <button {...useLongPress(onTap, onHold)}>Milk</button>;
}

describe("useLongPress", () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => {
    cleanup();
    vi.useRealTimers();
  });

  const setup = () => {
    const onTap = vi.fn();
    const onHold = vi.fn();
    const { getByText } = render(<Row onTap={onTap} onHold={onHold} />);
    return { onTap, onHold, el: getByText("Milk") };
  };

  it("taps on a quick press", () => {
    const { onTap, onHold, el } = setup();
    fireEvent.pointerDown(el, { button: 0, clientX: 5, clientY: 5 });
    vi.advanceTimersByTime(100);
    fireEvent.pointerUp(el);
    fireEvent.click(el);
    expect(onTap).toHaveBeenCalledOnce();
    expect(onHold).not.toHaveBeenCalled();
  });

  it("holds after a long press, and the click that follows doesn't tap", () => {
    const { onTap, onHold, el } = setup();
    fireEvent.pointerDown(el, { button: 0, clientX: 5, clientY: 5 });
    vi.advanceTimersByTime(500);
    fireEvent.contextMenu(el);
    fireEvent.pointerUp(el);
    fireEvent.click(el);
    expect(onHold).toHaveBeenCalledOnce();
    expect(onTap).not.toHaveBeenCalled();
  });

  it("does nothing when the finger moves to scroll", () => {
    const { onTap, onHold, el } = setup();
    fireEvent.pointerDown(el, { button: 0, clientX: 5, clientY: 5 });
    fireEvent.pointerMove(el, { clientX: 5, clientY: 40 });
    fireEvent.pointerCancel(el);
    vi.advanceTimersByTime(500);
    expect(onHold).not.toHaveBeenCalled();
    expect(onTap).not.toHaveBeenCalled();
  });

  it("treats a right click as a hold", () => {
    const { onTap, onHold, el } = setup();
    fireEvent.contextMenu(el);
    expect(onHold).toHaveBeenCalledOnce();
    expect(onTap).not.toHaveBeenCalled();
  });
});
