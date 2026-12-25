import type { Meal, Slot } from "../api/types";

/** A dish's servings when its menu goes from one number of people to another. The server works it out the same way. */
export function scaleServings(servings: number, from: number, to: number) {
  return Math.min(100, Math.max(1, Math.round((servings * to) / from)));
}

/** One thing on the plan: a meal, or a menu with all its dishes. */
export interface PlanEntry {
  key: string;
  title: string;
  date: string;
  slot: Slot;
  menu?: Meal["menu"];
  meals: Meal[];
}

/** Puts a menu's dishes together, where the first of them is. Other meals stand alone. */
export function planEntries(meals: Meal[]): PlanEntry[] {
  const entries = new Map<string, PlanEntry>();
  for (const m of meals) {
    const key = m.menu ? `menu-${m.menu.id}` : `meal-${m.id}`;
    const entry = entries.get(key);
    if (entry) entry.meals.push(m);
    else entries.set(key, { key, title: m.menu?.name ?? m.title, date: m.date, slot: m.slot, menu: m.menu, meals: [m] });
  }
  return [...entries.values()];
}

/** Recipes planned together that could be saved as a menu: two or more in one slot that aren't in one yet. */
export function menuCandidates(day: Meal[]): Meal[] {
  const loose = day.filter((m) => m.recipeId && !m.stockItemId && !m.menu);
  // The same recipe twice is only one dish.
  const once = loose.filter((m) => loose.find((o) => o.slot === m.slot && o.recipeId === m.recipeId) === m);
  return once.map((m) => once.filter((o) => o.slot === m.slot)).find((dishes) => dishes.length > 1) ?? [];
}
