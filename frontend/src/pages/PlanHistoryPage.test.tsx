import { afterEach, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter } from "react-router";
import { api } from "../api/client";
import { PlanHistoryPage } from "./PlanHistoryPage";

const pie = {
  id: 7, mealId: 3, kind: "removed", by: "Joe", at: "2026-12-27T08:53:00Z", title: "Pie", canUndo: true,
  details: { date: "2026-12-26", slot: "dinner", changes: [], swappedWith: [] },
};

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

it("shows what happened to the plan, and undoes what can be undone", async () => {
  const soup = { ...pie, id: 6, title: "Soup", canUndo: false };
  vi.spyOn(api, "get").mockImplementation(async (path: string) => (path === "/api/meal-plan/changes" ? [pie, soup] : null) as never);
  const post = vi.spyOn(api, "post").mockResolvedValue(undefined as never);
  render(<QueryClientProvider client={new QueryClient()}><MemoryRouter><PlanHistoryPage /></MemoryRouter></QueryClientProvider>);
  await screen.findByText("Pie");
  expect(screen.getAllByText("Was on Sat 26 Dec")).toHaveLength(2);
  expect(screen.getAllByRole("button", { name: /^Undo/ })).toHaveLength(1);
  fireEvent.click(screen.getByRole("button", { name: "Undo: Pie, Taken off the plan by Joe" }));
  await vi.waitFor(() => expect(post).toHaveBeenCalledWith("/api/meal-plan/changes/7/undo"));
});
