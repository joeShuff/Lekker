import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter } from "react-router";
import { api } from "../api/client";
import type { RebuyList, ShoppingItem } from "../api/types";
import { Rebuy } from "./Rebuy";

let list: RebuyList;
let post: ReturnType<typeof vi.spyOn>;
let put: ReturnType<typeof vi.spyOn>;
beforeEach(() => {
  list = {
    items: [
      { name: "Coffee", ingredientId: 3, amount: 2, unit: null, everyDays: 28, daysSince: 29, lastBought: "2026-12-01", snoozeDays: 7 },
      { name: "Bin bags", everyDays: 60, daysSince: 61, lastBought: "2026-11-01", snoozeDays: 14 },
    ],
    hidden: [],
  };
  vi.spyOn(api, "get").mockImplementation(async () => list as never);
  post = vi.spyOn(api, "post").mockResolvedValue({} as never);
  put = vi.spyOn(api, "put").mockResolvedValue(undefined as never);
});
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

const show = async (listItems: ShoppingItem[] = []) => {
  render(<QueryClientProvider client={new QueryClient()}><MemoryRouter><Rebuy listId={1} listItems={listItems} system="metric" /></MemoryRouter></QueryClientProvider>);
  fireEvent.click(await screen.findByRole("button", { name: /^Time to buy again/ }));
};

it("adds what's due, in the usual amount", async () => {
  await show();
  expect(screen.getByText("You usually buy coffee and bin bags about now.")).toBeTruthy();
  expect(screen.getByText("Every 4 weeks, last bought 4 weeks ago")).toBeTruthy();
  fireEvent.click(screen.getByRole("button", { name: "Add coffee to the list" }));
  await waitFor(() => expect(post).toHaveBeenCalledWith("/api/shopping-lists/1/items", { name: "Coffee", ingredientId: 3, amount: 2, unit: null }));
});

it("leaves out what's on the list already", async () => {
  await show([{ id: 1, listId: 1, name: "Bin bag", priority: "normal", tags: [], createdAt: "" }]);
  expect(screen.queryByRole("button", { name: "Add bin bags to the list" })).toBeNull();
  expect(screen.getByRole("button", { name: "Add coffee to the list" })).toBeTruthy();
});

it("can put something off", async () => {
  await show();
  fireEvent.click(screen.getByRole("button", { name: /^Coffee/ }));
  list = { ...list, items: list.items.slice(1) };
  fireEvent.click(screen.getByRole("button", { name: "Not yet, ask me in a week" }));
  await waitFor(() => expect(post).toHaveBeenCalledWith("/api/rebuy/snooze", { name: "Coffee", days: 7 }));
  await waitFor(() => expect(screen.queryByRole("button", { name: "Add coffee to the list" })).toBeNull());
});

// Apart from the test above: a sheet opened within moments of another closing can be closed by the first one's step back.
it("can hide something and show it again", async () => {
  await show();
  fireEvent.click(screen.getByRole("button", { name: /^Bin bags/ }));
  list = { items: [], hidden: ["Bin bags"] };
  fireEvent.click(screen.getByRole("button", { name: "Never suggest bin bags" }));
  await waitFor(() => expect(put).toHaveBeenCalledWith("/api/rebuy/hidden", { name: "Bin bags", hidden: true }));
  fireEvent.click(await screen.findByRole("button", { name: "Suggest bin bags again" }));
  await waitFor(() => expect(put).toHaveBeenLastCalledWith("/api/rebuy/hidden", { name: "Bin bags", hidden: false }));
});
