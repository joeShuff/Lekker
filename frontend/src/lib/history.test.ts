import { describe, expect, it } from "vitest";
import type { HouseholdEvent, ItemChange, MealEvent, StockItem } from "../api/types";
import { describeHousehold, describeMeal, describeStock } from "./history";

const at = "2026-12-24T10:33:00Z";
const meal = (kind: MealEvent["kind"], details: Partial<MealEvent["details"]> = {}) =>
  describeMeal({ id: 1, mealId: 2, kind, by: "Joe", at, title: "Pie", details: { changes: [], swappedWith: [], ...details } }, "metric");
const event = (kind: string, name: string, details: Partial<HouseholdEvent["details"]> = {}) =>
  describeHousehold({ id: 1, kind, name, by: "Joe", at, details: { changes: [], parts: [], imported: {}, ...details } });

describe("describeMeal", () => {
  it("says who planned it, for when and for how many", () => {
    expect(meal("added", { date: "2026-12-26", slot: "lunch", servings: 4, via: "Home Assistant" }))
      .toEqual({ heading: "Pie", title: "Planned by Joe through Home Assistant", lines: ["For Sat 26 Dec, lunch", "4 servings"] });
    // Planned before any of this was recorded.
    expect(meal("added").lines).toEqual([]);
    expect(meal("removed", { date: "2026-12-26", slot: "dinner" })).toMatchObject({ title: "Taken off the plan by Joe", lines: ["Was on Sat 26 Dec"] });
  });

  it("tells a move, a swap and an edit apart", () => {
    const date: ItemChange = { field: "date", from: "2026-12-26", to: "2026-12-28" };
    expect(meal("changed", { changes: [date] })).toMatchObject({ title: "Moved by Joe", lines: ["From Sat 26 Dec to Mon 28 Dec"] });
    expect(meal("changed", { changes: [date], swappedWith: ["Curry", "Soup"] }).title).toBe("Swapped with Curry and Soup by Joe");
    expect(meal("changed", { changes: [date, { field: "servings", from: "2", to: "4" }, { field: "photos", from: "1,2", to: "2,3,4" }, { field: "comment", to: "Lovely" }] })).toMatchObject({
      title: "Changed by Joe",
      lines: ["From Sat 26 Dec to Mon 28 Dec", "Servings changed from 2 to 4", "2 photos added, 1 photo removed", "Comment: Lovely"],
    });
  });

  it("says what came out of the freezer, and what went back", () => {
    const used = { batch: { locationName: "Freezer", unit: null } as StockItem, quantity: 2 };
    expect(meal("eaten", { used }).lines).toEqual(["2 portions taken out of the freezer"]);
    const back = meal("uneaten", { used, undoes: { id: 1, kind: "eaten", at } }).lines;
    expect(back[0]).toMatch(/^Undid “Marked as eaten”/);
    expect(back[1]).toBe("2 portions put back in the freezer");
  });
});

it("describeStock says where it went", () => {
  expect(describeStock({ id: 1, name: "Chilli", locationName: "Freezer", kind: "used", quantity: 1, at, by: "Joe" }, "metric"))
    .toEqual({ heading: "Chilli", title: "Used from the freezer by Joe", lines: ["1 portion"] });
});

it("describeHousehold covers recipes, lists, people, settings and imports", () => {
  expect(event("recipe_changed", "Soup", { parts: ["servings", "steps"] })).toEqual({ heading: "Soup", title: "Recipe edited by Joe", lines: ["Changed the servings and steps"] });
  expect(event("list_removed", "Party", { items: 1 }).lines).toEqual(["1 item still to buy"]);
  expect(event("member_joined", "Joe").title).toBe("Joined the household");
  expect(event("member_removed", "Vita").title).toBe("Removed from the household by Joe");
  expect(event("settings_changed", "Home", { changes: [{ field: "freezer", from: "true", to: "false" }, { field: "ovenScale", from: "celsius", to: "gas" }] }).lines)
    .toEqual(["Freezer turned off", "Oven temperatures changed from Celsius to gas mark"]);
  expect(event("settings_changed", "Home", { changes: [{ field: "backups", from: "daily", to: "off" }, { field: "backupsKept", from: "7", to: "3" }] }).lines)
    .toEqual(["Backups changed from every night to off", "Backups kept changed from 7 to 3"]);
  expect(event("imported", "Tandoor", { imported: { recipes: 12, meals: 1 } }).lines).toEqual(["12 recipes and 1 meal"]);
});
