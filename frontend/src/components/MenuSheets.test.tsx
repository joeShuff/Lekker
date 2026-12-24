import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter } from "react-router";
import { api } from "../api/client";
import { PlanPage } from "../pages/PlanPage";
import { todayIso } from "../lib/time";
import { PlanMenuSheet } from "./MenuSheets";

const recipes = [
  { id: 1, name: "Ham", servings: 8, tags: [], updatedAt: "" },
  { id: 2, name: "Sprouts", servings: 4, tags: [], updatedAt: "" },
  { id: 3, name: "Mince pies", servings: 12, tags: [], updatedAt: "" },
];
const meal = (id: number, title: string, extra = {}) =>
  ({ id, title, date: todayIso(), slot: "dinner", recipeId: null, stockGone: false, done: false, photoIds: [], ...extra });
let meals: unknown[] = [];

describe("menus", () => {
  beforeEach(() => {
    vi.spyOn(api, "get").mockImplementation(async (path: string) =>
      (path === "/api/recipes" ? recipes : path === "/api/me" ? { households: [] } : path.startsWith("/api/meal-plan?") ? meals : []) as never);
  });
  afterEach(() => {
    cleanup();
    vi.restoreAllMocks();
  });
  const show = (ui: React.ReactNode) =>
    render(<QueryClientProvider client={new QueryClient()}><MemoryRouter>{ui}</MemoryRouter></QueryClientProvider>);

  it("saves dishes on the plan as a menu, with one added and one left out", async () => {
    meals = [meal(10, "Christmas dinner"), meal(11, "Ham", { recipeId: 1, servings: 8 }), meal(12, "Sprouts", { recipeId: 2, servings: 4 })];
    const post = vi.spyOn(api, "post").mockResolvedValue({ id: 1 } as never);
    show(<PlanPage />);
    fireEvent.click(await screen.findByRole("button", { name: "Save as a menu" }));
    expect((screen.getByLabelText("Name") as HTMLInputElement).value).toBe("Christmas dinner");

    fireEvent.click(await screen.findByRole("button", { name: "Add a dish" }));
    // Dishes it already has aren't offered again.
    expect(within(screen.getByRole("dialog")).queryByRole("button", { name: /^Ham/ })).toBeNull();
    fireEvent.click(screen.getByRole("button", { name: /Mince pies/ }));
    fireEvent.click(screen.getByRole("button", { name: "Remove Sprouts" }));
    fireEvent.change(screen.getByLabelText("For how many"), { target: { value: "6" } });
    fireEvent.click(screen.getByRole("button", { name: "Save menu" }));
    await waitFor(() => expect(post).toHaveBeenCalled());
    expect(post.mock.calls[0]).toEqual(["/api/menus", {
      name: "Christmas dinner", people: 6, dishes: [{ recipeId: 1, servings: 8 }, { recipeId: 3, servings: 12 }], fromMeals: [11],
    }]);
  });

  it("plans a menu for more people, without one of its dishes", async () => {
    const post = vi.spyOn(api, "post").mockResolvedValue([] as never);
    show(<PlanMenuSheet open onClose={() => {}} menu={{ id: 7, name: "Roast", people: 4, dishes: [{ recipeId: 1, servings: 4 }, { recipeId: 2, servings: 2 }] }} />);
    fireEvent.change(screen.getByLabelText("People"), { target: { value: "6" } });
    await screen.findByText("6 servings, up from 4");
    fireEvent.click(await screen.findByRole("checkbox", { name: /Sprouts/ }));
    fireEvent.click(screen.getByRole("button", { name: "Add to plan" }));
    await waitFor(() => expect(post).toHaveBeenCalled());
    expect(post.mock.calls[0]).toEqual(["/api/menus/7/plan", { date: todayIso(), slot: "dinner", people: 6, skipRecipes: [2] }]);
  });

  it("shows a planned menu as one meal, to shop for and move together", async () => {
    const menu = { id: 5, menuId: 1, name: "Curry night", people: 6 };
    meals = [meal(1, "Korma", { recipeId: 1, menu }), meal(2, "Naan", { recipeId: 2, menu }), meal(3, "Soup", { recipeId: 3 })];
    const patch = vi.spyOn(api, "patch").mockResolvedValue([] as never);
    show(<PlanPage />);
    fireEvent.click(await screen.findByRole("button", { name: /Curry night/ }));
    fireEvent.change(screen.getByLabelText("People"), { target: { value: "9" } });
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));
    await waitFor(() => expect(patch).toHaveBeenCalledWith("/api/meal-plan/menus/5", { date: todayIso(), slot: "dinner", people: 9 }));

    fireEvent.click(screen.getByRole("button", { name: "Shop" }));
    expect(screen.getAllByRole("checkbox")).toHaveLength(2);
    fireEvent.click(screen.getByRole("checkbox", { name: /Curry night/ }));
    expect(screen.getByRole("button", { name: "Next: ingredients for 1 meal" })).toBeTruthy();
  });
});
