import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, cleanup, renderHook } from "@testing-library/react";
import { LINGER_MS, useLingering, withLingering } from "./linger";

const row = (id: number, name = `item ${id}`) => ({ id, name });
const ids = (items: { id: number }[]) => items.map((i) => i.id);

describe("withLingering", () => {
  it("keeps ticked items in place, whatever order they were ticked in", () => {
    const third = { item: row(3), above: [1, 2] };
    const second = { item: row(2), above: [1] };
    expect(ids(withLingering([row(1), row(4)], [third, second]))).toEqual([1, 2, 3, 4]);
    expect(ids(withLingering([row(1), row(4)], [second, third]))).toEqual([1, 2, 3, 4]);
  });

  it("goes to the top when nothing above it is left", () => {
    expect(ids(withLingering([row(3)], [{ item: row(2), above: [1] }]))).toEqual([2, 3]);
  });

  it("keeps the place of an item that was put back, with its fresh copy", () => {
    const list = withLingering([row(1), row(3), row(2, "fresh")], [{ item: row(2, "old"), above: [1] }]);
    expect(list).toEqual([row(1), row(2, "fresh"), row(3)]);
  });
});

describe("useLingering", () => {
  beforeEach(() => vi.useFakeTimers());
  afterEach(() => {
    cleanup();
    vi.useRealTimers();
  });

  it("lets everything go together once the list is left alone", () => {
    const { result } = renderHook(() => useLingering<{ id: number; name: string }>());
    const list = [row(1), row(2), row(3)];
    act(() => result.current.keep(list[0], list));
    act(() => vi.advanceTimersByTime(LINGER_MS - 1000));
    act(() => result.current.keep(list[2], list));
    act(() => vi.advanceTimersByTime(LINGER_MS - 1000));
    act(() => result.current.touch());
    act(() => vi.advanceTimersByTime(LINGER_MS - 1000));
    expect(result.current.lingering).toHaveLength(2);
    act(() => vi.advanceTimersByTime(1000));
    expect(result.current.lingering).toHaveLength(0);
  });
});
