import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "./client";
import type { LastEaten, Meal, MealInput, PlannedIngredient, SuggestRequest, SuggestedMeal } from "./types";
import type { PlanEntry } from "../lib/menus";
import { todayIso } from "../lib/time";

export function useMeals(from: string, to: string) {
  return useQuery({ queryKey: ["plan", from, to], queryFn: () => api.get<Meal[]>(`/api/meal-plan?from=${from}&to=${to}`) });
}

/** The times a recipe was eaten, newest first. */
export function useRecipeHistory(recipeId: number) {
  return useQuery({ queryKey: ["plan", "history", recipeId], queryFn: () => api.get<Meal[]>(`/api/meal-plan/history?recipeId=${recipeId}`) });
}

/** The last day each recipe was eaten, by recipe id. */
export function useLastEaten() {
  return useQuery({
    queryKey: ["plan", "last-eaten"],
    queryFn: () => api.get<LastEaten[]>("/api/meal-plan/last-eaten"),
    select: (rows) => new Map(rows.map((r) => [r.recipeId, r.date])),
  });
}

/** A meal counts as eaten once it's marked done or its day has passed. */
export function isEaten(meal: Meal, today = todayIso()) {
  return meal.done || meal.date < today;
}

/**
 * What the planned meals with these ids need, added up per ingredient. Ingredients that come from the recipes in
 * [making] are made rather than bought.
 */
export function usePlannedIngredients(from: string, to: string, mealIds: number[], making: Set<number>, enabled: boolean) {
  const meals = mealIds.join(",");
  const make = makeParam(making);
  return useQuery({
    queryKey: ["plan", "ingredients", from, to, meals, make],
    queryFn: () => api.get<PlannedIngredient[]>(`/api/meal-plan/ingredients?from=${from}&to=${to}&meals=${meals}${make}`),
    enabled,
    // Switching between making and buying changes the list in place.
    placeholderData: (shown, query) => (query?.queryKey.slice(2, 5).join() === [from, to, meals].join() ? shown : undefined),
  });
}

/** What one recipe needs for some servings, whether or not it's planned. Refetched with the recipes. */
export function useRecipeIngredients(recipeId: number, servings: number, making: Set<number>, enabled: boolean) {
  const make = makeParam(making);
  return useQuery({
    queryKey: ["recipes", recipeId, "ingredients", servings, make],
    queryFn: () => api.get<PlannedIngredient[]>(`/api/meal-plan/recipe-ingredients?recipeId=${recipeId}&servings=${servings}${make}`),
    enabled,
    // It says what's in stock, which changes without the recipe changing.
    staleTime: 0,
    placeholderData: (shown, query) => (query?.queryKey[1] === recipeId && query.queryKey[3] === servings ? shown : undefined),
  });
}

/** [making] with a recipe added or taken out. */
export function withRecipe(making: Set<number>, recipeId: number, make: boolean) {
  const next = new Set(making);
  if (make) next.add(recipeId);
  else next.delete(recipeId);
  return next;
}

/** Goes after another query parameter. */
export const makeParam = (making: Set<number>) => (making.size ? `&make=${[...making].sort((a, b) => a - b).join(",")}` : "");

export function useAddMeal() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (input: MealInput) => api.post<Meal>("/api/meal-plan", input),
    onSettled: () => qc.invalidateQueries({ queryKey: ["plan"] }),
  });
}

/** Dinners that would suit some nights. Nothing is planned until they're added. */
export function useSuggestMeals() {
  return useMutation({ mutationFn: (request: SuggestRequest) => api.post<SuggestedMeal[]>("/api/meal-plan/suggest", request) });
}

/** Plans several meals at once: all of them, or none if a night has been planned since. */
export function useAddMeals() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (meals: MealInput[]) => api.post<Meal[]>("/api/meal-plan/bulk", { meals }),
    onSettled: () => qc.invalidateQueries({ queryKey: ["plan"] }),
  });
}

/**
 * Moves a meal, or a menu with all its dishes, to another day. With swap, the meals in the same
 * slot on that day go to the old day. The plan on screen changes straight away and is put right if it fails.
 */
export function useMoveMeal() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ entry, date, swap }: { entry: PlanEntry; date: string; swap: boolean }) =>
      api.post(`/api/meal-plan/${entry.menu ? `menus/${entry.menu.id}` : entry.meals[0].id}/move`, { date, swap }),
    onMutate: async ({ entry, date, swap }) => {
      await qc.cancelQueries({ queryKey: ["plan"] });
      const before = qc.getQueriesData<Meal[]>({ queryKey: ["plan"] });
      const moved = (m: Meal): Meal =>
        entry.meals.some((e) => e.id === m.id) ? { ...m, date } : swap && m.date === date && m.slot === entry.slot ? { ...m, date: entry.date } : m;
      for (const [key, data] of before) {
        // Only the day ranges, ["plan", from, to], not ingredients or history.
        if (/^\d/.test(String(key[1])) && Array.isArray(data)) qc.setQueryData(key, data.map(moved));
      }
      return { before };
    },
    onError: (_e, _v, context) => context?.before.forEach(([key, data]) => qc.setQueryData(key, data)),
    onSettled: () => qc.invalidateQueries({ queryKey: ["plan"] }),
  });
}
