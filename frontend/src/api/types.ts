export interface HouseholdSummary {
  id: number;
  name: string;
  role: string;
  unitSystem: UnitSystem;
}

export type UnitSystem = "metric" | "imperial" | "us";

export interface Me {
  id: number;
  email: string;
  displayName: string;
  households: HouseholdSummary[];
}

/** What creating or joining a household returns. */
export interface JoinedHousehold {
  householdId: number;
  me: Me;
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
}

export interface Invite {
  code: string;
  expiresAt: string;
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
  usageCount: number;
}

export interface IngredientInput {
  name: string;
  pluralName?: string | null;
  categoryId?: number | null;
  defaultUnit?: string | null;
  notes?: string | null;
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

export interface RecipeIngredientInput {
  ingredientId?: number | null;
  name?: string | null;
  amount?: number | null;
  unit?: string | null;
  note?: string | null;
  section?: string | null;
  optional?: boolean;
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
