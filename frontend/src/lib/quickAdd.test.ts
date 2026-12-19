import { describe, expect, it } from "vitest";
import { nameForms, roughParse, sameItemName } from "./quickAdd";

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
});
