import { describe as group, expect, it } from "vitest";
import { applyChange, describe, isTempId, kindOf, realIds, renameRows, viewOfKey, viewOfPath, type Change, type Lookup, type View } from "./offline";
import type { Meal, ShoppingItem, ShoppingListDetail, StockItem } from "./types";

const item = (id: number, name: string, extra: Partial<ShoppingItem> = {}): ShoppingItem => ({ id, listId: 1, name, priority: "normal", tags: [], createdAt: "", ...extra });
const list = (items: ShoppingItem[], recent: ShoppingItem[] = [], id = 1): ShoppingListDetail => ({ id, name: "Shopping", learnedOrder: false, items, recent });
const meal = (id: number, date: string, extra: Partial<Meal> = {}): Meal => ({ id, date, slot: "dinner", title: `meal ${id}`, stockGone: false, done: false, photoIds: [], ...extra });
const batch = (id: number, quantity: number): StockItem => ({ id, locationId: 1, locationName: "Freezer", locationKind: "freezer", name: "Curry", quantity, addedAt: "" });

const nothing: Lookup = () => undefined;
const change = (request: string, body?: unknown, before?: Change["before"], look = nothing): Change => {
  const [method, path] = request.split(" ");
  const at = Date.UTC(2026, 11, 21, 12);
  return { id: "x", method, path, body, at, userId: 1, householdId: 1, ...describe(method, path, body, at, look, () => before) };
};
const names = (items: { name: string }[]) => items.map((i) => i.name);
const shopping: View = { kind: "list", id: 1 };

group("which requests can wait", () => {
  it("queues everyday changes but not the rest", () => {
    expect(kindOf("POST", "/api/shopping-items/5/check")).toEqual({ kind: "check", id: 5 });
    expect(kindOf("DELETE", "/api/meal-plan/7")).toEqual({ kind: "deleteMeal", id: 7 });
    for (const r of ["POST /api/recipes", "POST /api/auth/logout", "DELETE /api/shopping-lists/1", "PATCH /api/ingredients/1"]) {
      expect(kindOf(...(r.split(" ") as [string, string]))).toBeNull();
    }
  });

  it("finds the same view by path and by query key", () => {
    expect(viewOfPath("/api/shopping-lists/1?shopId=3")).toEqual(viewOfKey(["shopping", "list", 1, 3]));
    expect(viewOfPath("/api/meal-plan?from=2026-12-21&to=2026-12-27")).toEqual(viewOfKey(["plan", "2026-12-21", "2026-12-27"]));
    expect(viewOfPath("/api/meal-plan/ingredients?from=2026-12-21&to=2026-12-27")).toBeNull();
    expect(viewOfKey(["plan", "ingredients", "2026-12-21", "2026-12-27"])).toBeNull();
    expect(viewOfKey(["shopping", "lists"])).toBeNull();
  });
});

group("shopping list", () => {
  it("adds what was typed, with its aisle", () => {
    const look: Lookup = <T,>(key: readonly unknown[]) =>
      (key[1] === "suggestions" ? [{ name: "Milk", categoryId: 4 }] : key[0] === "categories" ? [{ id: 4, name: "Dairy" }] : undefined) as T;
    const c = change("POST /api/shopping-lists/1/items", { text: "2 l milk", priority: "urgent" }, undefined, look);
    const added = applyChange(shopping, list([item(1, "Eggs")]), c).items[1];
    expect(added).toMatchObject({ name: "milk", amount: 2, unit: "l", priority: "urgent", categoryName: "Dairy" });
    expect(isTempId(added.id)).toBe(true);
    expect(Number.isSafeInteger(added.id)).toBe(true);
    expect(c.label).toBe("Add milk");
  });

  it("adds no second row for something already on the list, unless its note differs", () => {
    const before = list([item(1, "Tomatoes", { note: "ripe" })]);
    expect(applyChange(shopping, before, change("POST /api/shopping-lists/1/items", { name: "tomato", note: "Ripe" })).items).toHaveLength(1);
    expect(applyChange(shopping, before, change("POST /api/shopping-lists/1/items", { name: "tomato" })).items).toHaveLength(2);
  });

  it("puts bulk stored ingredients from a recipe under check if needed, until they're known to be needed", () => {
    const look: Lookup = <T,>(key: readonly unknown[]) => (key[0] === "ingredients" ? [{ id: 7, name: "Rice", bulkStored: true }, { id: 8, name: "Leek", bulkStored: false }] : undefined) as T;
    const recipe = change("POST /api/shopping-lists/1/items/bulk", { items: [{ name: "Rice", ingredientId: 7, recipeId: 3 }, { name: "Leek", ingredientId: 8, recipeId: 3 }] }, undefined, look);
    const added = applyChange(shopping, list([]), recipe);
    expect(added.items.map((i) => i.checkIfNeeded)).toEqual([true, false]);
    // By name too, when the recipe's line isn't linked.
    expect(change("POST /api/shopping-lists/1/items", { name: "rice", recipeId: 3 }, undefined, look).rows).toMatchObject([{ checkIfNeeded: true }]);

    const byHand = applyChange(shopping, added, change("POST /api/shopping-lists/1/items", { text: "rice" }, undefined, look));
    expect(byHand.items.map((i) => i.checkIfNeeded)).toEqual([false, false]);
    expect(applyChange(shopping, byHand, recipe).items.map((i) => i.checkIfNeeded)).toEqual([false, false]);

    const answered = applyChange(shopping, added, change(`PATCH /api/shopping-items/${added.items[0].id}`, { checkIfNeeded: false }));
    expect(answered.items[0].checkIfNeeded).toBe(false);
  });

  it("ticks and unticks, and doing either twice changes nothing", () => {
    const tick = change("POST /api/shopping-items/1/check", {}, item(1, "Milk"));
    const ticked = applyChange(shopping, list([item(1, "Milk"), item(2, "Eggs")]), tick);
    expect([names(ticked.items), names(ticked.recent)]).toEqual([["Eggs"], ["Milk"]]);
    expect(ticked.recent[0].checkedAt).toBe("2026-12-21T12:00:00.000Z");
    expect(applyChange(shopping, ticked, tick)).toEqual(ticked);
    const back = applyChange(shopping, ticked, change("POST /api/shopping-items/1/uncheck"));
    expect([names(back.items), names(back.recent)]).toEqual([["Eggs", "Milk"], []]);
  });

  it("changes only the fields that were edited", () => {
    const c = change("PATCH /api/shopping-items/1", { note: "", clearAmount: true, clearCategory: false });
    expect(applyChange(shopping, list([item(1, "Milk", { note: "old", amount: 2, unit: "l", tags: ["party"], categoryId: 4 })]), c).items[0]).toMatchObject({
      name: "Milk", note: null, amount: null, unit: null, tags: ["party"], categoryId: 4,
    });
  });

  it("moves an item to another list", () => {
    const milk = item(1, "Milk");
    const c = change("PATCH /api/shopping-items/1", { listId: 2 }, milk);
    expect(applyChange(shopping, list([milk]), c).items).toEqual([]);
    expect(names(applyChange({ kind: "list", id: 2 }, list([], [], 2), c).items)).toEqual(["Milk"]);
  });

  it("leaves a list alone when someone else has deleted the item", () => {
    const before = list([item(2, "Eggs")]);
    expect(applyChange(shopping, before, change("POST /api/shopping-items/1/check", {}))).toBe(before);
    expect(applyChange(shopping, before, change("PATCH /api/shopping-items/1", { name: "Oat milk" }, item(1, "Milk")))).toBe(before);
  });
});

group("freezer and meal plan", () => {
  const week: View = { kind: "meals", from: "2026-12-21", to: "2026-12-27" };

  it("takes portions out, and the batch goes when it's empty", () => {
    const use = change("POST /api/stock/1/use", { quantity: 1 });
    expect(applyChange({ kind: "stock" }, [batch(1, 2)], use)[0].quantity).toBe(1);
    expect(applyChange({ kind: "stock" }, [batch(1, 1)], use)).toEqual([]);
  });

  it("takes a freezer meal's portions out when it's eaten", () => {
    const c = change("POST /api/meal-plan/9/done", { done: true }, meal(9, "2026-12-21", { stockItemId: 1, servings: 2 }));
    expect(applyChange({ kind: "stock" }, [batch(1, 3)], c)[0].quantity).toBe(1);
    expect(applyChange(week, [meal(9, "2026-12-21")], c)[0].done).toBe(true);
  });

  it("swaps two days' meals", () => {
    const meals = [meal(1, "2026-12-21"), meal(2, "2026-12-23"), meal(3, "2026-12-23", { slot: "lunch" })];
    const after = applyChange(week, meals, change("POST /api/meal-plan/1/move", { date: "2026-12-23", swap: true }, meals[0]));
    expect(after.map((m) => m.date)).toEqual(["2026-12-23", "2026-12-21", "2026-12-23"]);
  });

  it("moves meals into and out of the days shown", () => {
    const c = change("PATCH /api/meal-plan/1", { date: "2026-12-29" }, meal(1, "2026-12-21"));
    expect(applyChange(week, [meal(1, "2026-12-21")], c)).toEqual([]);
    expect(applyChange({ kind: "meals", from: "2026-12-28", to: "2027-01-03" }, [], c)).toMatchObject([{ id: 1, date: "2026-12-29" }]);
  });
});

group("real ids", () => {
  it("matches items added together by what they are, even when some were merged", () => {
    const c = change("POST /api/shopping-lists/1/items/bulk", { items: [{ name: "Onions" }, { name: "Garlic" }] });
    const ids = realIds(c, { items: [item(8, "Garlic"), item(3, "onion")] });
    expect(c.rows!.map((r) => ids[r.id])).toEqual([3, 8]);
    const shown = applyChange(shopping, list([]), c);
    // Onion was already there for real, so its temporary row goes.
    expect(renameRows(shopping, { ...shown, items: [item(3, "onion"), ...shown.items] }, ids).items.map((i) => i.id)).toEqual([3, 8]);
  });
});
