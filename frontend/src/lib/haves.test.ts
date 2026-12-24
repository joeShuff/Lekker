import { describe, expect, it } from "vitest";
import type { Ingredient, RecipeSummary } from "../api/types";
import { coveredBy, hasWords, matchRecipes, readHaves, writeHaves } from "./haves";

const ingredients = ["Leek", "Chicken thighs", "Chicken breast", "Cream", "Plain flour", "Bacon", "Coconut milk"].map(
  (name, i): Ingredient => ({ id: i + 1, name, bulkStored: name === "Plain flour", usageCount: 1 }),
);
const recipe = (id: number, name: string): RecipeSummary => ({ id, name, servings: 4, tags: [], updatedAt: "" });
const recipes = [recipe(1, "Pie"), recipe(2, "Soup"), recipe(3, "Curry"), recipe(4, "Toast")];
const uses = [
  { recipeId: 1, needed: [1, 2, 4, 5], optional: [6] },
  { recipeId: 2, needed: [1], optional: [4] },
  { recipeId: 3, needed: [3, 7], optional: [] },
];
const find = (...haves: (number | string)[]) => matchRecipes(haves, recipes, uses, ingredients);

describe("recipes from what's at home", () => {
  it("matches whole words, singular or plural", () => {
    expect(hasWords("Chicken thighs", "chicken")).toBe(true);
    expect(hasWords("Chicken thighs", "thigh chicken")).toBe(true);
    expect(hasWords("Chicken thighs", "chick")).toBe(false);
    expect(hasWords("Leek", "leeks")).toBe(true);
    expect(hasWords("Black peppercorns", "corn")).toBe(false);
    expect(hasWords("Leek", " ")).toBe(false);
  });

  it("puts recipes that use the most first, then those needing the least", () => {
    expect(find(1, "chicken").map((m) => [m.recipe.name, m.uses])).toEqual([["Pie", 2], ["Soup", 1], ["Curry", 1]]);
  });

  it("says what else is needed, without optional or bulk stored ingredients", () => {
    expect(find(1, "chicken")[0]).toMatchObject({ used: ["Leek", "Chicken thighs"], missing: ["Cream"] });
    expect(find(1)[0]).toMatchObject({ recipe: { name: "Soup" }, missing: [] });
  });

  it("tells one kind from every kind", () => {
    expect(find(3).map((m) => m.recipe.name)).toEqual(["Curry"]);
    expect(find("chicken").map((m) => m.recipe.name)).toEqual(["Curry", "Pie"]);
  });

  it("doesn't take chicken stock for chicken, unless stock is what was typed", () => {
    const stock: Ingredient[] = ["Chicken stock", "Chicken stock cubes", "Chicken legs"].map((name, i) => ({ id: i, name, bulkStored: false, usageCount: 1 }));
    expect(coveredBy("chicken", stock).map((i) => i.name)).toEqual(["Chicken legs"]);
    expect(coveredBy("stock", stock).map((i) => i.name)).toEqual(["Chicken stock"]);
  });

  it("counts an optional ingredient as used", () => {
    expect(find(6)).toMatchObject([{ recipe: { name: "Pie" }, used: ["Bacon"] }]);
  });

  it("finds nothing without haves", () => expect(find()).toEqual([]));

  it("keeps haves in the address", () => {
    expect(readHaves(writeHaves([12, "sour cream", 12]))).toEqual([12, "sour cream"]);
  });
});
