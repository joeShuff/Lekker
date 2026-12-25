import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { act, cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter, useLocation } from "react-router";
import { api } from "../api/client";
import type { UseSoonItem, UseSoonList } from "../api/types";
import { addDays } from "../lib/dates";
import { todayIso } from "../lib/time";
import { UNDO_MS } from "../lib/undoableRemove";
import { UseSoon } from "./UseSoon";

const today = todayIso();
const item = (id: number, name: string, extra: Partial<UseSoonItem> = {}): UseSoonItem => ({
  source: "shopping", id, name, since: addDays(today, -5), keepDays: 5, keepName: name, bestBy: today, covered: false, ...extra,
});

function Where() {
  const { pathname, search } = useLocation();
  return <output>{pathname + search}</output>;
}

describe("use soon", () => {
  let list: UseSoonList;
  let me: unknown;
  let post: ReturnType<typeof vi.spyOn>;
  let put: ReturnType<typeof vi.spyOn>;
  beforeEach(() => {
    me = null;
    list = {
      items: [
        item(1, "broccoli", { ingredientId: 35 }),
        item(2, "quiche"),
        item(3, "Tuna pasta bake", { source: "stock", recipeId: 9, keepName: "Leftovers" }),
        item(4, "sausages", { covered: true, meal: { id: 7, title: "Bangers and mash", date: today } }),
      ],
      hidden: [],
    };
    vi.spyOn(api, "get").mockImplementation(async (path: string) => (path === "/api/me" ? me : list) as never);
    post = vi.spyOn(api, "post").mockResolvedValue(undefined as never);
    put = vi.spyOn(api, "put").mockResolvedValue(undefined as never);
  });
  afterEach(() => {
    cleanup();
    vi.useRealTimers();
    vi.restoreAllMocks();
  });

  const show = async () => {
    render(
      <QueryClientProvider client={new QueryClient()}>
        <MemoryRouter><UseSoon /><Where /></MemoryRouter>
      </QueryClientProvider>,
    );
    fireEvent.click(await screen.findByRole("button", { name: /Use soon/ }));
  };

  it("lists what to eat, and what a meal already covers", async () => {
    await show();
    expect(screen.getByText("Eat the broccoli, quiche and tuna pasta bake today.")).toBeTruthy();
    expect(screen.getByText(/Sausages: Bangers and mash, today/)).toBeTruthy();
    expect(screen.queryByRole("button", { name: "Sausages is used up" })).toBeNull();
  });

  it("only tells the server something is used once the undo has gone", async () => {
    await show();
    vi.useFakeTimers();
    fireEvent.click(screen.getByRole("button", { name: "Broccoli is used up" }));
    expect(screen.queryByRole("button", { name: "Broccoli is used up" })).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "Undo" }));
    fireEvent.click(screen.getByRole("button", { name: "Quiche is used up" }));
    await act(() => vi.advanceTimersByTimeAsync(UNDO_MS));
    expect(post.mock.calls.map((c: unknown[]) => c[0])).toEqual(["/api/use-soon/shopping/2/used"]);
    expect(screen.getByRole("button", { name: "Broccoli is used up" })).toBeTruthy();
  });

  it("looks for meals with the fresh things, not the leftovers", async () => {
    await show();
    fireEvent.click(screen.getByRole("button", { name: "Find a meal that uses these" }));
    expect(screen.getByRole("status", { hidden: true }).textContent).toBe("/recipes/find?have=35&have=quiche");
  });

  it("corrects how long leftovers keep, and freezes them", async () => {
    await show();
    fireEvent.click(screen.getByText("Tuna pasta bake"));
    expect(screen.queryByRole("button", { name: "Find a meal that uses it" })).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: "One day less" }));
    await waitFor(() => expect(put).toHaveBeenCalledWith("/api/use-soon/keep-times", { name: "Leftovers", days: 4 }));
    fireEvent.click(screen.getByRole("button", { name: "Put it in the freezer" }));
    await waitFor(() => expect(post).toHaveBeenCalledWith("/api/use-soon/stock/3/freeze"));
  });

  it("can hide something and show it again", async () => {
    await show();
    fireEvent.click(screen.getByText("Quiche"));
    list = { items: list.items.filter((i) => i.name !== "quiche"), hidden: ["quiche"] };
    fireEvent.click(screen.getByRole("button", { name: "Never show quiche here" }));
    fireEvent.click(await screen.findByRole("button", { name: "Show quiche again" }));
    await waitFor(() => expect(put).toHaveBeenLastCalledWith("/api/use-soon/keep-times", { name: "quiche", hidden: false }));
  });

  it("leaves out storage when the household has it turned off", async () => {
    me = { currentHouseholdId: 1, households: [{ id: 1, features: { plan: true, shopping: true, freezer: false } }] };
    await show();
    await waitFor(() => expect(screen.queryByText(/tuna pasta bake/i)).toBeNull());
    fireEvent.click(screen.getByRole("button", { name: /^Broccoli(?! is)/ }));
    expect(screen.getByRole("button", { name: "Used it up" })).toBeTruthy();
    expect(screen.queryByRole("button", { name: "Put it in the freezer" })).toBeNull();
  });
});
