import { describe, expect, it } from "vitest";
import type { Meal } from "../api/types";
import { menuCandidates, planEntries, scaleServings } from "./menus";

const meal = (id: number, extra: Partial<Meal> = {}): Meal =>
  ({ id, title: `Dish ${id}`, date: "2027-01-02", slot: "dinner", recipeId: id, stockGone: false, done: false, photoIds: [], ...extra });
const curry = { id: 5, menuId: 1, name: "Curry night", people: 6 };

describe("menus", () => {
  it("scales a dish, never to nothing", () => {
    expect([scaleServings(4, 6, 9), scaleServings(6, 6, 9), scaleServings(1, 6, 1), scaleServings(90, 2, 4)]).toEqual([6, 9, 1, 100]);
  });

  it("puts a menu's dishes together", () => {
    const entries = planEntries([meal(1, { menu: curry }), meal(2), meal(3, { menu: curry })]);
    expect(entries.map((e) => [e.title, e.meals.map((m) => m.id)])).toEqual([["Curry night", [1, 3]], ["Dish 2", [2]]]);
  });

  it("offers to save recipes planned for the same meal", () => {
    const ids = (day: Meal[]) => menuCandidates(day).map((m) => m.id);
    expect(ids([meal(1), meal(2), meal(3, { slot: "lunch" }), meal(4, { recipeId: null }), meal(5, { stockItemId: 9 })])).toEqual([1, 2]);
    expect(ids([meal(1), meal(2, { slot: "lunch" })])).toEqual([]);
    expect(ids([meal(1, { menu: curry }), meal(2, { menu: curry })])).toEqual([]);
    expect(ids([meal(1), meal(2, { recipeId: 1 })])).toEqual([]);
  });
});
