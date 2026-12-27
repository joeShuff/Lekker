import { afterEach, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter } from "react-router";
import { api } from "../api/client";
import { ShoppingHistoryPage } from "./ShoppingHistoryPage";

const event = {
  id: 1, kind: "changed", by: "Joe", at: "2026-12-27T08:53:00Z", name: "Chopped tomatoes",
  details: { wantedFor: [], changes: [{ field: "checkIfNeeded", from: "true", to: "false" }], listName: "Shopping" },
};

function show(lists: string[], events: unknown[]) {
  const data: Record<string, unknown> = { "/api/shopping-history": events, "/api/shopping-lists": lists.map((name, id) => ({ id, name })) };
  vi.spyOn(api, "get").mockImplementation(async (path: string) => (data[path] ?? null) as never);
  render(<QueryClientProvider client={new QueryClient()}><MemoryRouter><ShoppingHistoryPage /></MemoryRouter></QueryClientProvider>);
}

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

it("says which item, who and what", async () => {
  show(["Shopping"], [event]);
  await screen.findByText("Chopped tomatoes");
  screen.getByText("Changed by Joe");
  screen.getByText("Checked, and it is needed");
});

it("names the list when there are several", async () => {
  show(["Shopping", "Party"], [event]);
  await screen.findByText("Chopped tomatoes · Shopping");
});

it("undoes what can be undone", async () => {
  show(["Shopping"], [{ ...event, canUndo: true }, { ...event, id: 2, name: "Milk" }]);
  const post = vi.spyOn(api, "post").mockResolvedValue(undefined as never);
  await screen.findByText("Milk");
  fireEvent.click(screen.getByRole("button", { name: "Undo: Chopped tomatoes, Changed by Joe" }));
  await vi.waitFor(() => expect(post).toHaveBeenCalledWith("/api/shopping-history/1/undo"));
  expect(screen.getAllByRole("button")).toHaveLength(1);
});

it("says when nothing happened", async () => {
  show(["Shopping"], []);
  await screen.findByText("Nothing in the last two weeks");
});
