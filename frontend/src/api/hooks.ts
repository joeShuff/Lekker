import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useRef } from "react";
import { ApiError, api, setRequestHousehold } from "./client";
import type { Category, HouseholdDetail, Ingredient, JoinedHousehold, Me, Recipe, RecipeSummary, TagCount, UnitSystem } from "./types";

export function useMe() {
  return useQuery<Me | null>({
    queryKey: ["me"],
    queryFn: async () => {
      try {
        return await api.get<Me>("/api/me");
      } catch (e) {
        if (e instanceof ApiError && e.status === 401) return null;
        throw e;
      }
    },
    staleTime: 60_000,
  });
}

export function useHousehold() {
  return useQuery({ queryKey: ["household"], queryFn: () => api.get<HouseholdDetail>("/api/household") });
}

const HOUSEHOLD_KEY = "lekker.household";

/** The household this device is looking at: the one picked here last, else the first one the user is in. */
export function activeHouseholdId(me: Me | null | undefined): number | null {
  if (!me || me.households.length === 0) return null;
  const saved = Number(localStorage.getItem(HOUSEHOLD_KEY));
  return me.households.some((h) => h.id === saved) ? saved : me.households[0].id;
}

/**
 * Points every request at the active household and drops cached data when it changes,
 * so nothing from the old household is shown in the new one.
 */
export function useActiveHousehold(me: Me | null | undefined): number | null {
  const qc = useQueryClient();
  const id = activeHouseholdId(me);
  const shown = useRef<number | null | undefined>(undefined);
  if (shown.current !== undefined && shown.current !== id) qc.removeQueries({ predicate: (q) => q.queryKey[0] !== "me" });
  shown.current = id;
  setRequestHousehold(id);
  return id;
}

/** Switches this device to another household the user is in. */
export function useSwitchHousehold() {
  const qc = useQueryClient();
  return (id: number) => {
    localStorage.setItem(HOUSEHOLD_KEY, String(id));
    const me = qc.getQueryData<Me>(["me"]);
    if (me) qc.setQueryData(["me"], { ...me });
  };
}

/** Sets the signed-in user after login or sign-up. */
export function useSetMe() {
  const qc = useQueryClient();
  return (me: Me | null) => {
    const previous = qc.getQueryData<Me | null>(["me"]);
    if (previous?.id !== me?.id) qc.removeQueries({ predicate: (q) => q.queryKey[0] !== "me" });
    qc.setQueryData(["me"], me);
  };
}

/** After creating or joining a household: show the new one. */
export function useJoinedHousehold() {
  const setMe = useSetMe();
  return (joined: JoinedHousehold) => {
    localStorage.setItem(HOUSEHOLD_KEY, String(joined.householdId));
    setMe(joined.me);
  };
}

export function useLogout() {
  const setMe = useSetMe();
  return useMutation({
    mutationFn: () => api.post<void>("/api/auth/logout"),
    onSuccess: () => setMe(null),
  });
}

export function useIngredients() {
  return useQuery({ queryKey: ["ingredients"], queryFn: () => api.get<Ingredient[]>("/api/ingredients"), staleTime: 60_000 });
}

export function useCategories() {
  return useQuery({ queryKey: ["categories"], queryFn: () => api.get<Category[]>("/api/categories"), staleTime: 60_000 });
}

/** The household's unit system, for formatting amounts. */
export function useUnitSystem(): UnitSystem {
  const me = useMe().data;
  return me?.households.find((h) => h.id === activeHouseholdId(me))?.unitSystem ?? "metric";
}

export function useRecipes() {
  return useQuery({ queryKey: ["recipes"], queryFn: () => api.get<RecipeSummary[]>("/api/recipes") });
}

export function useRecipe(id: number | undefined) {
  return useQuery({
    queryKey: ["recipes", id],
    queryFn: () => api.get<Recipe>(`/api/recipes/${id}`),
    enabled: !!id,
  });
}

export function useRecipeTags() {
  return useQuery({ queryKey: ["recipes", "tags"], queryFn: () => api.get<TagCount[]>("/api/recipe-tags") });
}
