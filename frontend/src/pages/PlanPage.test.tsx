import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter } from "react-router";
import { api } from "../api/client";
import { addDays } from "../lib/dates";
import { todayIso } from "../lib/time";
import { PlanPage } from "./PlanPage";

const today = todayIso();
const meal = (id: number, title: string, extra = {}) =>
  ({ id, title, date: addDays(today, 1), slot: "dinner", recipeId: id, stockGone: false, servings: 2, done: false, photoIds: [], ...extra });
const meals = [
  meal(1, "Lasagne"),
  meal(2, "Chilli"),
  meal(3, "Frozen curry", { stockItemId: 9 }),
  meal(4, "Eaten soup", { done: true }),
  meal(5, "Takeaway", { recipeId: null }),
];

describe("shopping for the plan", () => {
  let get: ReturnType<typeof vi.spyOn>;
  beforeEach(() => {
    get = vi.spyOn(api, "get").mockImplementation(async (path: string) => {
      if (path.startsWith("/api/meal-plan/ingredients")) {
        return [{ ingredientId: 7, name: "Beef mince", amount: 500, unit: "g", recipes: ["Chilli"], recipeIds: [2], inStock: false, optional: false }] as never;
      }
      if (path === "/api/use-soon") return { items: [], hidden: [] } as never;
      if (path.startsWith("/api/meal-plan?")) return meals as never;
      return (path === "/api/me" ? { households: [] } : []) as never;
    });
  });
  afterEach(() => {
    cleanup();
    vi.restoreAllMocks();
  });

  const box = (name: RegExp) => screen.getByRole("checkbox", { name });
  const asked = () => get.mock.calls.map((c: unknown[]) => String(c[0])).filter((p: string) => p.includes("/ingredients?"));

  it("asks which meals first, then only gets the ingredients for those", async () => {
    render(
      <QueryClientProvider client={new QueryClient()}>
        <MemoryRouter><PlanPage /></MemoryRouter>
      </QueryClientProvider>,
    );
    await screen.findByText("Lasagne");
    fireEvent.click(screen.getByRole("button", { name: "Shop" }));

    // Only the meals that need shopping for, all ticked.
    expect(screen.getAllByRole("checkbox").map((b) => b.getAttribute("aria-checked"))).toEqual(["true", "true"]);
    fireEvent.click(box(/Lasagne/));
    expect(asked()).toEqual([]);
    fireEvent.click(screen.getByRole("button", { name: "Next: ingredients for 1 meal" }));
    await screen.findByText("Beef mince");
    expect(asked()).toEqual([expect.stringMatching(/&meals=2$/)]);

    // Going back keeps the choice; starting again ticks everything.
    fireEvent.click(screen.getByRole("button", { name: "Back" }));
    expect(box(/Lasagne/).getAttribute("aria-checked")).toBe("false");
    fireEvent.click(box(/Chilli/));
    expect((screen.getByRole("button", { name: /^Next:/ }) as HTMLButtonElement).disabled).toBe(true);
    fireEvent.click(screen.getByRole("button", { name: "Close" }));
    fireEvent.click(screen.getByRole("button", { name: "Shop" }));
    expect(box(/Lasagne/).getAttribute("aria-checked")).toBe("true");
  });
});
