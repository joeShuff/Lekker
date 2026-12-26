import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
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
      if (path.endsWith("&meals=1,2") || path.endsWith("&make=30")) {
        const making = path.endsWith("&make=30");
        const line = (ingredientId: number, name: string, extra = {}) => ({ ingredientId, name, amount: 1, recipes: ["Chilli"], recipeIds: [2], inStock: false, optional: false, ...extra });
        const roux = line(8, "Roux block", { madeFrom: { recipeId: 30, name: "Curry roux", servings: 4 }, making });
        return [line(9, "Rice"), roux, ...(making ? [line(10, "Butter"), line(11, "Flour", { inStock: true })] : [])] as never;
      }
      if (path.startsWith("/api/meal-plan/ingredients")) {
        return [{ ingredientId: 7, name: "Beef mince", amount: 500, unit: "g", recipes: ["Chilli"], recipeIds: [2], mealIds: [2], inStock: false, optional: false }] as never;
      }
      if (path === "/api/use-soon") return { items: [], hidden: [] } as never;
      if (path.startsWith("/api/meal-plan?")) return meals as never;
      if (path === "/api/shopping-lists") return [{ id: 1, name: "Shopping", uncheckedCount: 0, urgentCount: 0 }] as never;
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

    // The item is told which meals it's for, for its history.
    const post = vi.spyOn(api, "post").mockResolvedValue({ items: [] } as never);
    fireEvent.click(screen.getByRole("button", { name: "Add 1 to list" }));
    await waitFor(() => expect(post).toHaveBeenCalled());
    expect(post.mock.calls[0][1]).toEqual({ items: [{ ingredientId: 7, amount: 500, unit: "g", recipeId: 2, mealIds: [2] }] });
    fireEvent.click(await screen.findByRole("button", { name: "Done" }));
    fireEvent.click(screen.getByRole("button", { name: "Shop" }));
    fireEvent.click(box(/Lasagne/));
    fireEvent.click(screen.getByRole("button", { name: "Next: ingredients for 1 meal" }));

    // Going back keeps the choice; starting again ticks everything.
    fireEvent.click(screen.getByRole("button", { name: "Back" }));
    expect(box(/Lasagne/).getAttribute("aria-checked")).toBe("false");
    fireEvent.click(box(/Chilli/));
    expect((screen.getByRole("button", { name: /^Next:/ }) as HTMLButtonElement).disabled).toBe(true);
    fireEvent.click(screen.getByRole("button", { name: "Close" }));
    fireEvent.click(screen.getByRole("button", { name: "Shop" }));
    expect(box(/Lasagne/).getAttribute("aria-checked")).toBe("true");
  });

  it("makes an ingredient from its recipe instead of buying it", async () => {
    const post = vi.spyOn(api, "post").mockResolvedValue({ items: [] } as never);
    get.mockImplementation(((base) => async (path: string) =>
      path === "/api/shopping-lists" ? [{ id: 1, name: "Food" }] : base(path))(get.getMockImplementation()!) as never);
    render(
      <QueryClientProvider client={new QueryClient()}>
        <MemoryRouter><PlanPage /></MemoryRouter>
      </QueryClientProvider>,
    );
    await screen.findByText("Lasagne");
    fireEvent.click(screen.getByRole("button", { name: "Shop" }));
    fireEvent.click(screen.getByRole("button", { name: "Next: ingredients for 2 meals" }));
    // Leave the rice out: that choice survives switching to making the roux.
    fireEvent.click(await screen.findByRole("button", { name: /^Rice/ }));
    expect(screen.getByRole("button", { name: "Add 1 to list" })).toBeTruthy();
    fireEvent.click(screen.getByRole("button", { name: "Make it instead" }));
    await screen.findByText("Butter");
    await screen.findByRole("button", { name: "Buy it instead" });

    // The butter only: not the roux, the rice, or the flour that's in stock.
    fireEvent.click(screen.getByRole("button", { name: "Add 1 to list" }));
    await screen.findByText(/^Added 1 item/);
    expect(post.mock.calls[0][1]).toEqual({ items: [expect.objectContaining({ ingredientId: 10 })] });
  });
});
