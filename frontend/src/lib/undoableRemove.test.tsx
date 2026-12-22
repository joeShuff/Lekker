import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, cleanup, renderHook } from "@testing-library/react";
import { UNDO_MS, useUndoableRemove } from "./undoableRemove";

describe("useUndoableRemove", () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => {
    cleanup();
    vi.useRealTimers();
  });
  const setup = () => {
    const commit = vi.fn();
    return { commit, ...renderHook(() => useUndoableRemove<string>(commit)) };
  };

  it("removes once the time to undo is up", () => {
    const { commit, result } = setup();
    act(() => result.current.remove("milk"));
    act(() => result.current.remove("eggs"));
    expect(commit).not.toHaveBeenCalled();
    act(() => vi.advanceTimersByTime(UNDO_MS));
    expect(commit.mock.calls).toEqual([["milk"], ["eggs"]]);
    expect(result.current.removed).toEqual([]);
  });

  it("removes nothing after undo", () => {
    const { commit, result, unmount } = setup();
    act(() => result.current.remove("milk"));
    act(() => result.current.undo());
    act(() => vi.advanceTimersByTime(UNDO_MS));
    unmount();
    expect(commit).not.toHaveBeenCalled();
  });

  it("removes straight away when the page is left", () => {
    const { commit, result, unmount } = setup();
    act(() => result.current.remove("milk"));
    unmount();
    expect(commit).toHaveBeenCalledExactlyOnceWith("milk");
  });
});
