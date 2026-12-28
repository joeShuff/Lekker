import { describe, expect, it } from "vitest";
import type { ItemChange, MealEvent, StockItem } from "../api/types";
import { describeMeal } from "./history";

const at = "2026-12-24T10:33:00Z";
const meal = (kind: MealEvent["kind"], details: Partial<MealEvent["details"]> = {}) =>
  describeMeal({ id: 1, mealId: 2, kind, by: "Joe", at, title: "Pie", details: { changes: [], swappedWith: [], ...details } }, "metric");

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
