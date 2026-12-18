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
