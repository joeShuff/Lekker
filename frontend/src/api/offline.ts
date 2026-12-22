import { roughParse, sameItemName } from "../lib/quickAdd";
import type { Ingredient, Meal, MealInput, MealPatch, ShoppingItem, ShoppingItemInput, ShoppingItemPatch, ShoppingListDetail, StockInput, StockItem, StockPatch, StorageLocation } from "./types";

/**
 * What a change made on this phone does to the data on screen, worked out without the server.
 * It's used to show a change straight away, and to put waiting changes back on top of fresh data.
 */
export interface Change {
  /** Also sent to the server, which applies each id only once. */
  id: string;
  method: string;
  path: string;
  body?: any;
  /** When it was made, by this phone's clock. */
  at: number;
  userId: number;
  householdId: number;
  /** For messages, such as "Add milk". */
  label: string;
  /** What it adds, with temporary ids until the server answers. */
  rows?: Row[];
  /** The item, batch or meal it changes, as it was. */
  before?: Row;
}

export type Row = ShoppingItem | StockItem | Meal;

/** Where to look up what the phone already knows, by query key. */
export type Lookup = <T>(key: readonly unknown[]) => T | undefined;

// Temporary ids are far above any the server gives out, so they can't clash with a real one.
const TEMP = 4e15;
export const isTempId = (id: number) => id >= TEMP;
const newTempId = () => TEMP + Date.now() * 1000 + Math.floor(Math.random() * 1000);

const ROUTES = {
  addItem: /^POST \/api\/shopping-lists\/(\d+)\/items$/,
  addItems: /^POST \/api\/shopping-lists\/(\d+)\/items\/bulk$/,
  clearChecked: /^POST \/api\/shopping-lists\/(\d+)\/clear-checked$/,
  check: /^POST \/api\/shopping-items\/(\d+)\/check$/,
  uncheck: /^POST \/api\/shopping-items\/(\d+)\/uncheck$/,
  editItem: /^PATCH \/api\/shopping-items\/(\d+)$/,
  deleteItem: /^DELETE \/api\/shopping-items\/(\d+)$/,
  addStock: /^POST \/api\/stock$/,
  useStock: /^POST \/api\/stock\/(\d+)\/use$/,
  editStock: /^PATCH \/api\/stock\/(\d+)$/,
  deleteStock: /^DELETE \/api\/stock\/(\d+)$/,
  addMeal: /^POST \/api\/meal-plan$/,
  moveMeal: /^POST \/api\/meal-plan\/(\d+)\/move$/,
  mealDone: /^POST \/api\/meal-plan\/(\d+)\/done$/,
  editMeal: /^PATCH \/api\/meal-plan\/(\d+)$/,
  deleteMeal: /^DELETE \/api\/meal-plan\/(\d+)$/,
};
type Kind = keyof typeof ROUTES;

/** Which kind of change a request is, and the id in its path. Null for requests that can't wait. */
export function kindOf(method: string, path: string): { kind: Kind; id: number } | null {
  for (const [kind, pattern] of Object.entries(ROUTES)) {
    const m = `${method} ${path}`.match(pattern);
    if (m) return { kind: kind as Kind, id: Number(m[1] ?? 0) };
  }
  return null;
}

/** Data that changes are shown in. */
export type View = { kind: "list"; id: number } | { kind: "stock" } | { kind: "meals"; from: string; to: string };

export function viewOfPath(path: string): View | null {
  const list = path.match(/^\/api\/shopping-lists\/(\d+)(\?|$)/);
  if (list) return { kind: "list", id: Number(list[1]) };
  if (path === "/api/stock") return { kind: "stock" };
  const meals = path.match(/^\/api\/meal-plan\?from=([\d-]+)&to=([\d-]+)$/);
  return meals ? { kind: "meals", from: meals[1], to: meals[2] } : null;
}

export function viewOfKey(key: readonly unknown[]): View | null {
  if (key[0] === "shopping" && key[1] === "list") return { kind: "list", id: Number(key[2]) };
  if (key[0] === "stock" && key[1] === "items") return { kind: "stock" };
  if (key[0] === "plan" && key.length === 3 && /^\d/.test(String(key[1]))) return { kind: "meals", from: String(key[1]), to: String(key[2]) };
  return null;
}

/** The fields a patch really sets. The server reads a missing field, or a null one, as "leave it". */
function setFields<T extends object>(patch: T): Partial<T> {
  return Object.fromEntries(Object.entries(patch).filter(([, v]) => v !== null && v !== undefined)) as Partial<T>;
}

const blankToNull = (s: string | null | undefined) => s?.trim() || null;
const cleanTags = (tags: string[] | undefined) => [...new Set((tags ?? []).map((t) => t.trim().toLowerCase()).filter(Boolean))].sort();

// Fills in what the server would, from what the phone knows

function newItem(listId: number, input: ShoppingItemInput, at: string, look: Lookup): ShoppingItem {
  const typed = input.text && !input.name ? roughParse(input.text) : { name: input.name?.trim() ?? "", amount: null, unit: null };
  const known = look<{ name: string; ingredientId?: number | null; categoryId?: number | null }[]>(["shopping", "suggestions"]);
  const suggestion = known?.find((s) => (input.ingredientId && !typed.name ? s.ingredientId === input.ingredientId : sameItemName(typed.name, s.name)));
  const ingredientId = input.ingredientId ?? suggestion?.ingredientId;
  const ingredient = look<Ingredient[]>(["ingredients"])?.find((i) => (ingredientId ? i.id === ingredientId : sameItemName(typed.name, i.name)));
  const name = typed.name || suggestion?.name || ingredient?.name || "New item";
  const categoryId = input.categoryId ?? suggestion?.categoryId;
  return {
    id: newTempId(),
    listId,
    name,
    ingredientId: input.ingredientId,
    amount: input.amount ?? typed.amount,
    unit: input.unit ?? typed.unit,
    note: blankToNull(input.note),
    priority: input.priority ?? "normal",
    checkIfNeeded: !!input.recipeId && !!ingredient?.bulkStored,
    tags: cleanTags(input.tags),
    categoryId,
    categoryName: look<{ id: number; name: string }[]>(["categories"])?.find((c) => c.id === categoryId)?.name,
    recipeId: input.recipeId,
    recipeName: recipe(input.recipeId, look)?.name,
    createdAt: at,
  };
}

const recipe = (id: number | null | undefined, look: Lookup) =>
  id ? look<{ id: number; name: string; coverPhotoId?: number | null; servings: number }[]>(["recipes"])?.find((r) => r.id === id) : undefined;

function newStock(input: StockInput, at: string, look: Lookup): StockItem {
  const place = look<StorageLocation[]>(["stock", "locations"])?.find((l) => l.id === input.locationId);
  const from = recipe(input.recipeId, look);
  return {
    id: newTempId(),
    locationId: input.locationId,
    locationName: place?.name ?? "",
    locationKind: place?.kind ?? "other",
    name: blankToNull(input.name) ?? from?.name ?? "Something",
    recipeId: input.recipeId,
    recipeCoverPhotoId: from?.coverPhotoId,
    ingredientId: input.ingredientId,
    quantity: input.quantity,
    unit: input.unit,
    note: blankToNull(input.note),
    addedAt: input.addedAt ?? at,
  };
}

function newMeal(input: MealInput, look: Lookup): Meal {
  const batch = input.stockItemId ? look<StockItem[]>(["stock", "items"])?.find((s) => s.id === input.stockItemId) : undefined;
  const recipeId = input.recipeId ?? batch?.recipeId;
  const from = recipe(recipeId, look);
  return {
    id: newTempId(),
    date: input.date,
    slot: input.slot ?? "dinner",
    title: blankToNull(input.title) ?? batch?.name ?? from?.name ?? "Meal",
    recipeId,
    stockItemId: input.stockItemId,
    stockGone: false,
    coverPhotoId: from?.coverPhotoId,
    servings: input.servings ?? (batch ? null : from?.servings),
    note: blankToNull(input.note),
    done: input.done ?? false,
    photoIds: [],
  };
}

const nameOf = (row: Row | undefined) => (row && "title" in row ? row.title : row?.name) ?? "something";

/** Works out what a request adds or changes, while the phone still has the data to tell. */
export function describe(method: string, path: string, body: any, at: number, look: Lookup, find: (id: number, view: View["kind"]) => Row | undefined): Pick<Change, "label" | "rows" | "before"> {
  const { kind, id } = kindOf(method, path)!;
  const time = new Date(at).toISOString();
  const added = (verb: string, rows: Row[], end = "") => ({
    rows,
    label: `${verb} ${rows.length === 1 ? nameOf(rows[0]) : `${rows.length} items`}${end}`,
  });
  const changed = (view: View["kind"], label: (name: string) => string) => {
    const before = find(id, view);
    return { before, label: label(nameOf(before)) };
  };
  switch (kind) {
    case "addItem": return added("Add", [newItem(id, body, time, look)]);
    case "addItems": return added("Add", (body.items as ShoppingItemInput[]).map((i) => newItem(id, i, time, look)));
    case "clearChecked": return { label: "Clear recently bought" };
    case "check": return changed("list", (n) => `Tick off ${n}`);
    case "uncheck": return changed("list", (n) => `Put ${n} back`);
    case "editItem": return changed("list", (n) => `Change ${n}`);
    case "deleteItem": return changed("list", (n) => `Remove ${n}`);
    case "addStock": return added("Put", [newStock(body, time, look)], " away");
    case "useStock": return changed("stock", (n) => `Use ${n}`);
    case "editStock": return changed("stock", (n) => `Change ${n}`);
    case "deleteStock": return changed("stock", (n) => `Throw out ${n}`);
    case "addMeal": return added("Plan", [newMeal(body, look)]);
    case "moveMeal": return changed("meals", (n) => `Move ${n}`);
    case "mealDone": return changed("meals", (n) => `Mark ${n} as ${body.done ? "eaten" : "not eaten"}`);
    case "editMeal": return changed("meals", (n) => `Change ${n}`);
    case "deleteMeal": return changed("meals", (n) => `Remove ${n} from the plan`);
  }
}

/** What the server would probably answer, for a change that's still waiting. */
export function likelyAnswer(change: Change): unknown {
  const { kind } = kindOf(change.method, change.path)!;
  if (kind === "addItems") return { items: change.rows };
  if (change.rows) return change.rows[0];
  if (kind === "mealDone" || kind === "editMeal" || kind === "moveMeal") return { ...change.before, ...setFields(change.body) };
  return change.before;
}

/** [data] with [change] made to it. Data the change has nothing to do with comes back as it was. */
export function applyChange<T>(view: View, data: T, change: Change): T {
  if (!data) return data;
  const { kind, id } = kindOf(change.method, change.path) ?? {};
  if (!kind) return data;
  switch (view.kind) {
    case "list": return applyToList(view.id, data as unknown as ShoppingListDetail, kind, id!, change) as unknown as T;
    case "stock": return applyToStock(data as unknown as StockItem[], kind, id!, change) as unknown as T;
    case "meals": return applyToMeals(view, data as unknown as Meal[], kind, id!, change) as unknown as T;
  }
}

/** The row already on the list with the same note and tags: the server adds the amounts together, so there's no new row. */
function sameOnList(items: ShoppingItem[], row: ShoppingItem) {
  const ownNote = (note: string | null | undefined) => (note ?? "").toLowerCase().split("; ").filter((p) => !p.startsWith("+ ")).join("; ");
  return items.find((i) => sameItemName(row.name, i.name) && ownNote(i.note) === (row.note ?? "").toLowerCase() && [...i.tags].sort().join() === row.tags.join());
}

function applyToList(listId: number, list: ShoppingListDetail, kind: Kind, id: number, change: Change): ShoppingListDetail {
  const categoryName = (categoryId: number | null | undefined) =>
    [...list.items, ...list.recent].find((i) => categoryId != null && i.categoryId === categoryId)?.categoryName;
  const without = (items: ShoppingItem[]) => items.filter((i) => i.id !== id);
  switch (kind) {
    case "addItem":
    case "addItems": {
      if (id !== listId) return list;
      const items = [...list.items];
      for (const row of change.rows as ShoppingItem[]) {
        const same = sameOnList(items, row);
        if (!same) items.push({ ...row, categoryName: row.categoryName ?? categoryName(row.categoryId) });
        // Added by hand, it's needed, so there's nothing left to check.
        else if (same.checkIfNeeded && !row.checkIfNeeded) items[items.indexOf(same)] = { ...same, checkIfNeeded: false };
      }
      return { ...list, items };
    }
    case "clearChecked":
      return id === listId ? { ...list, recent: [] } : list;
    case "check": {
      const item = list.items.find((i) => i.id === id);
      if (!item) return list;
      return { ...list, items: without(list.items), recent: [{ ...item, checkIfNeeded: false, checkedAt: new Date(change.at).toISOString() }, ...without(list.recent)] };
    }
    case "uncheck": {
      const item = list.recent.find((i) => i.id === id);
      if (!item) return list;
      return { ...list, items: [...without(list.items), { ...item, checkedAt: null, checkedBy: null }], recent: without(list.recent) };
    }
    case "deleteItem":
      return { ...list, items: without(list.items), recent: without(list.recent) };
    case "editItem": {
      const patch = change.body as ShoppingItemPatch;
      const edit = (item: ShoppingItem): ShoppingItem => {
        const { clearAmount, clearCategory, ...fields } = setFields(patch);
        const next = { ...item, ...fields } as ShoppingItem;
        if (fields.note !== undefined) next.note = blankToNull(fields.note);
        if (fields.tags) next.tags = cleanTags(fields.tags);
        if (clearAmount) next.amount = next.unit = null;
        if (clearCategory) next.categoryId = next.categoryName = null;
        if (fields.categoryId) next.categoryName = categoryName(fields.categoryId);
        return next;
      };
      if (patch.listId && patch.listId !== listId) return { ...list, items: without(list.items), recent: without(list.recent) };
      const here = [...list.items, ...list.recent].some((i) => i.id === id);
      if (!here) return patch.listId === listId && change.before ? { ...list, items: [...list.items, edit(change.before as ShoppingItem)] } : list;
      return { ...list, items: list.items.map((i) => (i.id === id ? edit(i) : i)), recent: list.recent.map((i) => (i.id === id ? edit(i) : i)) };
    }
    default:
      return list;
  }
}

function applyToStock(stock: StockItem[], kind: Kind, id: number, change: Change): StockItem[] {
  const take = (batch: number, quantity: number) =>
    stock.flatMap((i) => (i.id !== batch ? [i] : i.quantity - quantity > 1e-9 ? [{ ...i, quantity: i.quantity - quantity }] : []));
  switch (kind) {
    case "addStock": return [...stock, ...(change.rows as StockItem[])];
    case "useStock": return take(id, change.body.quantity ?? 1);
    case "deleteStock": return stock.filter((i) => i.id !== id);
    case "editStock": {
      const { note, ...fields } = setFields(change.body as StockPatch);
      const place = fields.locationId ? stock.find((i) => i.locationId === fields.locationId) : undefined;
      return stock.map((i) =>
        i.id !== id ? i : { ...i, ...fields, ...(note !== undefined && { note: blankToNull(note) }), ...(place && { locationName: place.locationName, locationKind: place.locationKind }) },
      );
    }
    case "mealDone": {
      // Eating a meal planned from the freezer takes its portions out.
      const meal = change.before as Meal | undefined;
      return change.body.done && meal && !meal.done && meal.stockItemId ? take(meal.stockItemId, meal.servings ?? 1) : stock;
    }
    default: return stock;
  }
}

function applyToMeals({ from, to }: { from: string; to: string }, meals: Meal[], kind: Kind, id: number, change: Change): Meal[] {
  const inRange = (m: Meal) => m.date >= from && m.date <= to;
  /** Changes the meal, which can bring it into the days shown or take it out of them. */
  const edit = (patch: Partial<Meal>) => {
    const here = meals.some((m) => m.id === id);
    const all = here || !change.before || !patch.date ? meals : [...meals, change.before as Meal];
    return all.map((m) => (m.id === id ? { ...m, ...patch } : m)).filter((m) => m.id !== id || inRange(m));
  };
  switch (kind) {
    case "addMeal": return [...meals, ...(change.rows as Meal[]).filter(inRange)];
    case "deleteMeal": return meals.filter((m) => m.id !== id);
    case "mealDone": return edit({ done: change.body.done });
    case "editMeal": {
      const { note, comment, ...fields } = setFields(change.body as MealPatch);
      return edit({ ...fields, ...(note !== undefined && { note: blankToNull(note) }), ...(comment !== undefined && { comment: blankToNull(comment) }) });
    }
    case "moveMeal": {
      const meal = (meals.find((m) => m.id === id) ?? change.before) as Meal | undefined;
      const { date, swap } = change.body as { date: string; swap: boolean };
      if (!meal || meal.date === date) return meals;
      const moved = edit({ date });
      return swap ? moved.map((m) => (m.id !== id && m.date === date && m.slot === meal.slot ? { ...m, date: meal.date } : m)).filter(inRange) : moved;
    }
    default: return meals;
  }
}

/** The server's ids for the rows a change added, by their temporary ids. */
export function realIds(change: Change, answer: unknown): Record<number, number> {
  const rows = change.rows ?? [];
  const items = (answer as { items?: ShoppingItem[] } | undefined)?.items;
  // Several at once can come back merged, so they're matched by what they are.
  const find = (row: Row) =>
    items
      ? items.find((i) => ((row as ShoppingItem).ingredientId != null && i.ingredientId === (row as ShoppingItem).ingredientId) || sameItemName(nameOf(row), i.name))
      : (answer as Row | undefined);
  return Object.fromEntries(rows.flatMap((row) => { const id = find(row)?.id; return id ? [[row.id, id]] : []; }));
}

/** Gives rows in [data] their real ids. If the server merged one into a row that's already there, only that one stays. */
export function renameRows<T>(view: View, data: T, ids: Record<number, number>): T {
  const rename = <R extends { id: number }>(rows: R[]): R[] => {
    if (!rows.some((r) => ids[r.id])) return rows;
    const taken = new Set(rows.map((r) => r.id));
    return rows.flatMap((r) => (!ids[r.id] ? [r] : taken.has(ids[r.id]) ? [] : [{ ...r, id: ids[r.id] }]));
  };
  if (!data) return data;
  if (view.kind !== "list") return rename(data as unknown as Row[]) as unknown as T;
  const list = data as unknown as ShoppingListDetail;
  return { ...list, items: rename(list.items), recent: rename(list.recent) } as unknown as T;
}
