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
}

export interface Invite {
  code: string;
  expiresAt: string;
}
