import { afterEach, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter } from "react-router";
import { api } from "../api/client";
import type { Features } from "../api/types";
import { HouseholdHistoryPage } from "./HouseholdHistoryPage";

const at = "2026-12-27T08:53:00Z";
const pie = { id: 7, mealId: 3, kind: "removed", by: "Joe", at, title: "Pie", canUndo: true, details: { date: "2026-12-26", slot: "dinner", changes: [], swappedWith: [] } };
const history = [
  { area: "plan", at, meal: pie },
  { area: "shopping", at, item: { id: 7, kind: "ticked", by: "Vita", at, name: "Milk", canUndo: true, details: { wantedFor: [], changes: [] } } },
  { area: "freezer", at, stock: { id: 7, kind: "added", by: "Vita", at, name: "Peas", locationName: "Freezer", quantity: 1 } },
  { area: "recipes", at, event: { id: 7, kind: "recipe_added", by: "Joe", at, name: "Soup", details: { changes: [], parts: [], imported: {} } } },
];

function show(page: React.ReactNode, features: Features = { plan: true, shopping: true, freezer: true }) {
  const me = { id: 1, displayName: "Joe", currentHouseholdId: 1, households: [{ id: 1, name: "Home", features }] };
  const data: Record<string, unknown> = { "/api/me": me, "/api/household": { id: 1, features }, "/api/household/history": history, "/api/shopping-lists": [] };
  vi.spyOn(api, "get").mockImplementation(async (path: string) => (data[path] ?? null) as never);
  const qc = new QueryClient();
  qc.setQueryData(["me"], me);
  qc.setQueryData(["household"], data["/api/household"]);
  render(<QueryClientProvider client={qc}><MemoryRouter>{page}</MemoryRouter></QueryClientProvider>);
  return vi.spyOn(api, "post").mockResolvedValue(undefined as never);
}

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

it("shows everything together, and undoes each in its own place", async () => {
  const post = show(<HouseholdHistoryPage />);
  await screen.findByText("Pie");
  for (const text of ["Taken off the plan by Joe", "Ticked off by Vita", "Put in the freezer by Vita", "Recipe added by Joe"]) screen.getByText(text);
  expect(screen.getAllByRole("button", { name: /^Undo/ })).toHaveLength(2);
  fireEvent.click(screen.getByRole("button", { name: "Undo: Pie, Taken off the plan by Joe" }));
  await vi.waitFor(() => expect(post).toHaveBeenCalledWith("/api/meal-plan/changes/7/undo"));
  await vi.waitFor(() => expect(screen.getByRole<HTMLButtonElement>("button", { name: /Undo: Milk/ }).disabled).toBe(false));
  fireEvent.click(screen.getByRole("button", { name: /Undo: Milk/ }));
  await vi.waitFor(() => expect(post).toHaveBeenCalledWith("/api/shopping-history/7/undo"));
});

it("narrows down to one part", async () => {
  show(<HouseholdHistoryPage />);
  await screen.findByText("Pie");
  fireEvent.click(screen.getByRole("button", { name: "Recipes" }));
  screen.getByText("Soup");
  expect(screen.queryByText("Pie")).toBeNull();
  fireEvent.click(screen.getByRole("button", { name: "People & settings" }));
  screen.getByText("Nothing in the last two weeks");
});

it("leaves out what the household has turned off", async () => {
  show(<HouseholdHistoryPage />, { plan: false, shopping: true, freezer: false });
  await screen.findByText("Milk");
  for (const name of ["Pie", "Peas"]) expect(screen.queryByText(name)).toBeNull();
  for (const name of ["Plan", "Freezer"]) expect(screen.queryByRole("button", { name })).toBeNull();
});
