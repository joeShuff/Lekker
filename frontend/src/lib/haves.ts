import type { Ingredient, RecipeSummary, RecipeUses } from "../api/types";
import { nameForms } from "./quickAdd";

/** Something at home: one library ingredient by id, or a word that covers every kind of it ("chicken"). */
export type Have = number | string;

/** Haves are kept in the page's address, so going back from a recipe finds them still there. */
export const readHaves = (params: URLSearchParams): Have[] =>
  [...new Set(params.getAll("have"))].map((v) => (/^\d+$/.test(v) ? Number(v) : v)).filter((v) => v !== "");

export const writeHaves = (haves: Have[]) => new URLSearchParams(haves.map((h) => ["have", String(h)]));

const words = (name: string) => name.toLowerCase().split(/[\s,()/-]+/).filter(Boolean);

/** Whether the name has every one of the words, whole: "chicken" fits "chicken thighs", "corn" doesn't fit "peppercorns". */
export function hasWords(name: string, text: string): boolean {
  const all = words(name);
  const wanted = words(text);
  return wanted.length > 0 && wanted.every((w) => nameForms(w).some((f) => all.includes(f)));
}

/** Things made from an ingredient that having it doesn't give you: chicken isn't chicken stock. */
const madeFrom = ["stock", "cube", "granules", "gravy", "powder", "sauce", "paste", "oil", "vinegar", "seasoning"];

const isKindOf = (name: string, text: string) => hasWords(name, text) && !madeFrom.some((m) => hasWords(name, m) && !hasWords(text, m));

/** The ingredients a have stands for. */
export const coveredBy = (have: Have, ingredients: Ingredient[]) =>
  ingredients.filter((i) => (typeof have === "number" ? i.id === have : isKindOf(i.name, have)));

export interface Match {
  recipe: RecipeSummary;
  /** How many of the haves it uses. */
  uses: number;
  /** The recipe's own ingredients that are at home. */
  used: string[];
  /** What else it needs, without optional ingredients and those stored in bulk. */
  missing: string[];
}

/** The recipes that use any of the haves: most haves used first, then fewest other things needed. */
export function matchRecipes(haves: Have[], recipes: RecipeSummary[], uses: RecipeUses[], ingredients: Ingredient[]): Match[] {
  const byId = new Map(ingredients.map((i) => [i.id, i]));
  const covers = haves.map((h) => new Set(coveredBy(h, ingredients).map((i) => i.id)));
  const usesOf = new Map(uses.map((u) => [u.recipeId, u]));
  const names = (ids: number[]) => ids.flatMap((id) => byId.get(id)?.name ?? []);
  return recipes
    .flatMap((recipe): Match[] => {
      const u = usesOf.get(recipe.id);
      if (!u) return [];
      const all = [...u.needed, ...u.optional];
      const count = covers.filter((c) => all.some((id) => c.has(id))).length;
      if (count === 0) return [];
      const have = (id: number) => covers.some((c) => c.has(id));
      return [{ recipe, uses: count, used: names(all.filter(have)), missing: names(u.needed.filter((id) => !have(id) && !byId.get(id)?.bulkStored)) }];
    })
    .sort((a, b) => b.uses - a.uses || a.missing.length - b.missing.length || a.recipe.name.localeCompare(b.recipe.name));
}
