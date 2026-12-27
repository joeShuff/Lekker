import type { Category, ShoppingItem } from "../api/types";

/** Smart is the order you usually shop in, once Lekker has learned it for the shop. */
export type ListOrder = "smart" | "aisle" | "name";

const byName = (a: ShoppingItem, b: ShoppingItem) => a.name.toLowerCase().localeCompare(b.name.toLowerCase());

export const inNameOrder = (items: ShoppingItem[]) => [...items].sort(byName);

/** Sorts a list the way the server does without a learned order: by aisle, then name, with anything not filed under an aisle last. */
export function inAisleOrder(items: ShoppingItem[], aisles: Category[]): ShoppingItem[] {
  const positions = new Map(aisles.map((a) => [a.id, a.position]));
  const position = (i: ShoppingItem) => positions.get(i.categoryId ?? 0) ?? Number.MAX_SAFE_INTEGER;
  return [...items].sort((a, b) => position(a) - position(b) || byName(a, b));
}
