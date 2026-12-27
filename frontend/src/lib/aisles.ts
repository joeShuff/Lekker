import type { Category, ShoppingItem } from "../api/types";

/** Sorts a list the way the server does without a learned order: by aisle, then name, with anything not filed under an aisle last. */
export function inAisleOrder(items: ShoppingItem[], aisles: Category[]): ShoppingItem[] {
  const positions = new Map(aisles.map((a) => [a.id, a.position]));
  const position = (i: ShoppingItem) => positions.get(i.categoryId ?? 0) ?? Number.MAX_SAFE_INTEGER;
  return [...items].sort((a, b) => position(a) - position(b) || a.name.toLowerCase().localeCompare(b.name.toLowerCase()));
}
