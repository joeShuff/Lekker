import { describe, expect, it } from "vitest";
import type { ShoppingItem, Suggestion } from "../api/types";
import { alreadyOnList, matchSuggestions, nameForms, roughParse, sameItemName } from "./quickAdd";

describe("quick add", () => {
  it("reads an amount and unit", () => {
    expect(roughParse("2 l semi-skimmed milk")).toEqual({ name: "semi-skimmed milk", amount: 2, unit: "l" });
    expect(roughParse("2 courgettes")).toEqual({ name: "courgettes", amount: 2, unit: null });
    expect(roughParse("bananas")).toEqual({ name: "bananas", amount: null, unit: null });
  });

  it("matches simple plurals", () => {
    expect(nameForms("Courgettes")).toEqual(["courgettes", "courgette"]);
    expect(sameItemName("cherry tomato", "Cherry tomatoes")).toBe(true);
    expect(sameItemName("berries", "berry")).toBe(true);
    expect(sameItemName("milk", "oat milk")).toBe(false);
  });

  it("finds suggestions as you type", () => {
    const all = [
      { name: "Elastic bands", score: 9 },
      { name: "Bandages", score: 1 },
      { name: "Bananas", score: 5 },
      { name: "Milk", score: 3 },
      { name: "Oat milk", score: 4 },
      { name: "Turban", score: 0 },
    ];
    expect(matchSuggestions(all, "ban").matches.map((s) => s.name)).toEqual(["Bananas", "Bandages", "Elastic bands", "Turban"]);
    expect(matchSuggestions(all, "2 l mil")).toEqual({ prefix: "2 l", matches: [all[3], all[4]] });
    expect(matchSuggestions(all, "  ").matches).toEqual([]);
    expect(matchSuggestions(all, "ban", 2).matches).toHaveLength(2);
  });

  it("finds what's already on the list for each suggestion", () => {
    const item = (id: number, name: string, extra: Partial<ShoppingItem> = {}): ShoppingItem => ({ id, listId: 1, name, priority: "normal", tags: [], createdAt: "", ...extra });
    const christmas = { note: "Posh one", tags: ["christmas"] };
    const custard: Suggestion = { name: "Custard", uses: 1, score: 1, variants: [christmas] };
    const posh = item(1, "custard", { note: "posh one; + 400 g", tags: ["christmas"] });
    const plain = item(2, "Custards");
    const other = item(3, "Custard", { note: "for the trifle" });
    const all = [posh, plain, other, item(4, "Custard creams")];
    expect(alreadyOnList(all, custard, christmas)).toEqual([posh]);
    expect(alreadyOnList(all, custard)).toEqual([plain, other]);
    // Linked to an ingredient, so it's the same thing whatever it's called.
    const linked = item(5, "Tinned toms", { ingredientId: 7 });
    expect(alreadyOnList([linked], { name: "Chopped tomatoes", ingredientId: 7, uses: 1, score: 1 })).toEqual([linked]);
    expect(alreadyOnList([linked], { name: "Tinned toms", ingredientId: 8, uses: 1, score: 1 })).toEqual([]);
  });
});
