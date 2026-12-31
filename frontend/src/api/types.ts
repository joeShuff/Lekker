import type { OvenScale } from "../lib/temperatures";

export interface HouseholdSummary {
  id: number;
  name: string;
  role: string;
  unitSystem: UnitSystem;
  features?: Features;
  /** Missing when it's "celsius". */
  ovenScale?: OvenScale;
}

/** The parts of Lekker a household uses. Ones that are off are hidden, but keep their data. */
export type Feature = "plan" | "shopping" | "freezer";
export type Features = Record<Feature, boolean>;

export type UnitSystem = "metric" | "imperial" | "us";

export interface Me {
  id: number;
  email: string;
  displayName: string;
  currentHouseholdId: number | null;
  households: HouseholdSummary[];
}

export interface Member {
  userId: number;
  displayName: string;
  email: string;
  role: string;
}

export interface HouseholdDetail {
  id: number;
  name: string;
  unitSystem: UnitSystem;
  members: Member[];
  features: Features;
  ovenScale?: OvenScale;
}

export interface Invite {
  code: string;
  expiresAt: string;
  singleUse: boolean;
}

export interface Category {
  id: number;
  name: string;
  position: number;
}

export interface Ingredient {
  id: number;
  name: string;
  pluralName?: string | null;
  categoryId?: number | null;
  categoryName?: string | null;
  defaultUnit?: string | null;
  notes?: string | null;
  /** Kept in bulk at home: when a recipe adds it to a list, it's checked before it's bought. */
  bulkStored: boolean;
  usageCount: number;
}

export interface IngredientInput {
  name: string;
  pluralName?: string | null;
  categoryId?: number | null;
  defaultUnit?: string | null;
  notes?: string | null;
  bulkStored?: boolean;
}

export interface ParsedLine {
  amount: number | null;
  unit: string | null;
  name: string;
  note: string | null;
  ingredientId: number | null;
}

export interface RecipeSummary {
  id: number;
  name: string;
  description?: string | null;
  coverPhotoId?: number | null;
  servings: number;
  totalMinutes?: number | null;
  tags: string[];
  updatedAt: string;
}

/** The library ingredients a recipe uses, by id. */
export interface RecipeUses {
  recipeId: number;
  needed: number[];
  /** The recipe works without them: they're only on optional lines, or for making an ingredient that could be bought. */
  optional: number[];
  /** Those of `optional` that aren't in the recipe itself, only in one that an ingredient is made from. Missing from data saved before it was added. */
  forMaking?: number[];
}

export interface RecipeIngredient {
  id: number;
  ingredientId: number;
  name: string;
  pluralName?: string | null;
  categoryId?: number | null;
  amount?: number | null;
  unit?: string | null;
  note?: string | null;
  section?: string | null;
  optional: boolean;
  madeFrom?: MadeFrom | null;
}

/** The recipe an ingredient can be made from instead of bought, and how many servings of it are needed. */
export interface MadeFrom {
  recipeId: number;
  name: string;
  servings: number;
}

export interface RecipeStep {
  id: number;
  text: string;
  minutes?: number | null;
  photoId?: number | null;
}

export interface Recipe {
  id: number;
  name: string;
  description?: string | null;
  servings: number;
  prepMinutes?: number | null;
  cookMinutes?: number | null;
  totalMinutes?: number | null;
  sourceUrl?: string | null;
  notes?: string | null;
  tags: string[];
  photoIds: number[];
  ingredients: RecipeIngredient[];
  steps: RecipeStep[];
  createdBy?: string | null;
  createdAt: string;
  updatedAt: string;
}

/** What a public link shows. The server leaves out everything else about the recipe and the household. */
export type SharedRecipe = Pick<
  Recipe,
  "name" | "description" | "servings" | "prepMinutes" | "cookMinutes" | "totalMinutes" | "sourceUrl" | "notes" | "photoIds" | "ingredients" | "steps"
> & {
  unitSystem: UnitSystem;
  ovenScale?: OvenScale;
  /** What the household thought of it, newest first. Missing when the share doesn't show them. */
  comments?: { date: string; text?: string | null; photoIds: number[] }[] | null;
  allowPdf: boolean;
};

/** A recipe's public link and what it shows. No token means it isn't shared. */
export interface RecipeShare {
  token?: string | null;
  hasPassword: boolean;
  showNotes: boolean;
  showComments: boolean;
  /** Whether visitors can download it as a PDF. */
  allowPdf: boolean;
}

/** What's left out stays as it is. An empty password removes it. */
export type RecipeShareInput = Partial<Pick<RecipeShare, "showNotes" | "showComments" | "allowPdf">> & { password?: string };

export interface RecipeIngredientInput {
  ingredientId?: number | null;
  name?: string | null;
  amount?: number | null;
  unit?: string | null;
  note?: string | null;
  section?: string | null;
  optional?: boolean;
  /** Without servings, it takes all that recipe makes. */
  madeFrom?: { recipeId: number; servings?: number | null } | null;
}

export interface RecipeInput {
  name: string;
  description?: string | null;
  servings: number;
  prepMinutes?: number | null;
  cookMinutes?: number | null;
  sourceUrl?: string | null;
  notes?: string | null;
  tags: string[];
  photoIds: number[];
  ingredients: RecipeIngredientInput[];
  steps: { text: string; minutes?: number | null; photoId?: number | null }[];
}

export interface TagCount {
  tag: string;
  count: number;
}

export interface Photo {
  id: number;
  url: string;
}

export type Priority = "normal" | "urgent" | "optional";

export interface Shop {
  id: number;
  name: string;
  trips: number;
}

export interface ShoppingListSummary {
  id: number;
  name: string;
  shopId?: number | null;
  uncheckedCount: number;
  urgentCount: number;
}

export interface ShoppingItem {
  id: number;
  listId: number;
  name: string;
  ingredientId?: number | null;
  amount?: number | null;
  unit?: string | null;
  note?: string | null;
  priority: Priority;
  /** Bulk stored and added by a recipe: see if there's enough at home before buying it. */
  checkIfNeeded?: boolean;
  tags: string[];
  categoryId?: number | null;
  categoryName?: string | null;
  recipeId?: number | null;
  recipeName?: string | null;
  addedBy?: string | null;
  createdAt: string;
  checkedAt?: string | null;
  checkedBy?: string | null;
}

export interface ShoppingListDetail {
  id: number;
  name: string;
  shopId?: number | null;
  orderShopId?: number | null;
  learnedOrder: boolean;
  items: ShoppingItem[];
  recent: ShoppingItem[];
}

export interface Suggestion {
  name: string;
  ingredientId?: number | null;
  categoryId?: number | null;
  unit?: string | null;
  uses: number;
  /** How much it's been bought lately: +1 per add, halving every 30 days. Suggestions are ranked by it. */
  score: number;
  /** Notes and tags this item has been added with before, most recent first. */
  variants?: SuggestionVariant[];
}

export interface SuggestionVariant {
  note?: string | null;
  tags: string[];
}

export interface ShoppingItemInput {
  text?: string;
  name?: string;
  ingredientId?: number | null;
  amount?: number | null;
  unit?: string | null;
  note?: string | null;
  priority?: Priority;
  tags?: string[];
  categoryId?: number | null;
  recipeId?: number | null;
  /** The planned meals it's for, when shopping for the meal plan. Shown in the item's history. */
  mealIds?: number[];
}

/** One line of a shopping item's history. */
export interface ItemEvent {
  id: number;
  kind: "added" | "added_more" | "changed" | "ticked" | "unticked" | "removed";
  by?: string | null;
  at: string;
  /** What the item was called at the time. */
  name?: string | null;
  /** Only in the history of all lists. */
  canUndo?: boolean;
  details: {
    /** The API key it came through, e.g. "Home Assistant". */
    via?: string | null;
    amount?: number | null;
    unit?: string | null;
    wantedFor: WantedFor[];
    changes: ItemChange[];
    shopName?: string | null;
    /** The list it was on, when known. */
    listName?: string | null;
    /** The earlier event this one was the undo of. */
    undoes?: { id: number; kind: ItemEvent["kind"]; at: string } | null;
  };
}

/** A recipe an item was added for, with the day it's planned when it came from the meal plan. */
export interface WantedFor {
  name: string;
  date?: string | null;
}

export interface ItemChange {
  field: string;
  from?: string | null;
  to?: string | null;
  fromUnit?: string | null;
  toUnit?: string | null;
}

export type LocationKind = "freezer" | "fridge" | "cupboard" | "other";

export interface StorageLocation {
  id: number;
  name: string;
  kind: LocationKind;
  itemCount: number;
  portions: number;
}

export interface StockItem {
  id: number;
  locationId: number;
  locationName: string;
  locationKind: LocationKind;
  name: string;
  recipeId?: number | null;
  recipeCoverPhotoId?: number | null;
  ingredientId?: number | null;
  quantity: number;
  unit?: string | null;
  note?: string | null;
  addedAt: string;
  addedBy?: string | null;
}

export interface StockInput {
  locationId: number;
  name?: string | null;
  recipeId?: number | null;
  ingredientId?: number | null;
  quantity: number;
  unit?: string | null;
  note?: string | null;
  addedAt?: string | null;
  /** The planned meal these are leftovers of. */
  mealId?: number | null;
}

export interface StockEvent {
  id: number;
  stockItemId?: number | null;
  name: string;
  locationName: string;
  kind: "added" | "used" | "moved" | "discarded";
  quantity: number;
  unit?: string | null;
  at: string;
  by?: string | null;
}

/** Something at home that probably needs eating, guessed from when it was bought or put in the fridge. */
export interface UseSoonItem {
  /** What the id is of: something bought, or a batch in the fridge. */
  source: "shopping" | "stock";
  id: number;
  name: string;
  ingredientId?: number | null;
  /** Leftovers of this recipe. */
  recipeId?: number | null;
  since: string;
  shopName?: string | null;
  keepDays: number;
  /** What keepDays is remembered under: its own name, or "Leftovers". */
  keepName: string;
  bestBy: string;
  /** The next planned meal that uses it, and whether that's in time. */
  meal?: { id: number; title: string; date: string } | null;
  covered: boolean;
  quantity?: number | null;
  unit?: string | null;
}

export interface UseSoonList {
  items: UseSoonItem[];
  hidden: string[];
}

/** Something bought regularly that's about due again. */
export interface RebuyItem {
  name: string;
  ingredientId?: number | null;
  /** Only when it's the same each time. */
  amount?: number | null;
  unit?: string | null;
  everyDays: number;
  lastBought: string;
  daysSince: number;
  /** How long "not yet" puts it off for. */
  snoozeDays: number;
}

export interface RebuyList {
  items: RebuyItem[];
  hidden: string[];
}

export type Slot = "breakfast" | "lunch" | "dinner" | "snack";

export interface Meal {
  id: number;
  date: string;
  slot: Slot;
  title: string;
  recipeId?: number | null;
  stockItemId?: number | null;
  stockGone: boolean;
  coverPhotoId?: number | null;
  servings?: number | null;
  note?: string | null;
  done: boolean;
  /** How it went, once eaten. */
  comment?: string | null;
  photoIds: number[];
  /** What was put away after cooking it: portions, or an amount in leftoversUnit. */
  leftovers?: number | null;
  leftoversUnit?: string | null;
}

/** Something that happened to a planned meal. */
export interface MealEvent {
  id: number;
  mealId: number;
  kind: "added" | "changed" | "eaten" | "uneaten" | "removed";
  by?: string | null;
  at: string;
  /** What the meal was called at the time. */
  title: string;
  /** Only in the history of the whole plan. */
  canUndo?: boolean;
  details: {
    via?: string | null;
    /** The day it was planned for or taken off. Not known for meals planned before this was recorded. */
    date?: string | null;
    slot?: Slot | null;
    servings?: number | null;
    /** It was already eaten when it was added. */
    done?: boolean;
    /** Photos are ids, separated by commas. */
    changes: ItemChange[];
    /** The meals that went the other way when it was moved. */
    swappedWith: string[];
    /** What eating it took out of the freezer. */
    used?: { batch: StockItem; quantity: number } | null;
    undoes?: { id: number; kind: MealEvent["kind"]; at: string } | null;
  };
}

/** Something that happened to a recipe, a whole list, the people or the settings. */
export interface HouseholdEvent {
  id: number;
  kind: string;
  /** What it happened to, called what it was then. */
  name: string;
  by?: string | null;
  at: string;
  details: {
    via?: string | null;
    changes: ItemChange[];
    /** The parts of a recipe that were edited. */
    parts: string[];
    items?: number | null;
    /** How many of each kind an import saved. */
    imported: Record<string, number>;
  };
}

export type HistoryArea = "plan" | "shopping" | "freezer" | "recipes" | "household";

/** One line of the household's history. Exactly one of meal, item, stock and event is there. */
export interface HistoryEntry {
  area: HistoryArea;
  at: string;
  meal?: MealEvent | null;
  item?: ItemEvent | null;
  stock?: StockEvent | null;
  event?: HouseholdEvent | null;
}

export interface LastEaten {
  recipeId: number;
  date: string;
}

export interface MealInput {
  date: string;
  slot?: Slot;
  title?: string | null;
  recipeId?: number | null;
  stockItemId?: number | null;
  servings?: number | null;
  note?: string | null;
  /** Already eaten, e.g. cooked without planning it. */
  done?: boolean;
}

/** How much cooking a night has room for. */
export type NightKind = "normal" | "quick" | "free" | "visitors" | "out";

export interface SuggestRequest {
  nights: { date: string; kind: NightKind }[];
  /** Suggestions that are staying, so the others go with them. */
  keep: { date: string; recipeId?: number | null; stockItemId?: number | null }[];
  avoidRecipes: number[];
  avoidStock: number[];
  favourites: number;
  portions: number;
  /** Whether dinners can come from the freezer. */
  freezer: boolean;
  /** Another number gives other suggestions. */
  seed: number;
}

export interface SuggestedMeal {
  date: string;
  title: string;
  reason: "regular" | "favourite" | "freezer" | "new";
  recipeId?: number | null;
  stockItemId?: number | null;
  coverPhotoId?: number | null;
  /** The recipe's servings, or the portions to take out of the freezer. */
  servings: number;
  totalMinutes?: number | null;
  slowCooked: boolean;
  lastEaten?: string | null;
  timesEaten: number;
  frozenOn?: string | null;
}

export interface PlannedIngredient {
  ingredientId: number;
  name: string;
  amount?: number | null;
  unit?: string | null;
  categoryName?: string | null;
  recipes: string[];
  recipeIds: number[];
  inStock: boolean;
  optional: boolean;
  /** The household's own recipe for it. */
  madeFrom?: MadeFrom | null;
  /** It's being made: what madeFrom needs is in the list too, and this isn't something to buy. */
  making?: boolean;
  /** The planned meals it's for, also when it's for something made for them. */
  mealIds?: number[];
}

export interface LoyaltyCard {
  id: number;
  name: string;
  /** Exactly what the barcode says. */
  number: string;
  /** One of cardFormats, or null for a card with only a number. */
  format?: string | null;
  /** Like #00539F. */
  colour: string;
  shopId?: number | null;
  note?: string | null;
  /** The barcode to draw: rows of squares, "1" for black. A striped barcode is a single row. Empty without a format. */
  bars: string[];
}

export type LoyaltyCardInput = Omit<LoyaltyCard, "id" | "bars">;

/** What a photo of a card says. */
export interface ScannedCard {
  number: string;
  format: string;
}
