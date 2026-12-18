import { describe, expect, it } from "vitest";
import { formatNumber, formatQuantity, toSystem } from "./units";

describe("units", () => {
  it("leaves metric amounts alone in a metric household", () => {
    expect(formatQuantity(500, "g")).toBe("500g");
    expect(formatQuantity(1500, "g")).toBe("1500g");
    expect(formatQuantity(1.5, "kg")).toBe("1.5kg");
  });

  it("converts imperial and US units to metric", () => {
    expect(formatQuantity(1, "lb", "metric")).toBe("454g");
    expect(formatQuantity(2, "cup", "metric")).toBe("480ml");
    expect(formatQuantity(5, "cup", "metric")).toBe("1.2l");
  });

  it("converts metric to imperial", () => {
    expect(toSystem(500, "g", "imperial").code).toBe("lb");
    expect(formatQuantity(100, "g", "imperial")).toBe("3.53 oz");
  });

  it("keeps spoons and counts and uses fractions", () => {
    expect(formatQuantity(0.5, "tsp", "imperial")).toBe("½ tsp");
    expect(formatQuantity(3, "clove")).toBe("3 cloves");
    expect(formatQuantity(1, "clove")).toBe("1 clove");
    expect(formatQuantity(1.5, "pc")).toBe("1½");
    expect(formatQuantity(2, null)).toBe("2");
  });

  it("scales", () => {
    expect(formatQuantity(200, "g", "metric", 1.5)).toBe("300g");
    expect(formatQuantity(1, "tbsp", "metric", 0.5)).toBe("½ tbsp");
  });

  it("formats numbers", () => {
    expect(formatNumber(0.333, true)).toBe("⅓");
    expect(formatNumber(2.25, true)).toBe("2¼");
    expect(formatNumber(12.345, false)).toBe("12.3");
    expect(formatNumber(0, true)).toBe("0");
  });
});
