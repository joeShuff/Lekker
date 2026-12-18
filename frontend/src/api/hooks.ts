import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useRef, useSyncExternalStore } from "react";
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
const householdListeners = new Set<() => void>();

function savedHousehold(): number {
  return Number(localStorage.getItem(HOUSEHOLD_KEY));
}

function saveHousehold(id: number) {
  localStorage.setItem(HOUSEHOLD_KEY, String(id));
  householdListeners.forEach((l) => l());
}

function subscribeHousehold(listener: () => void) {
  householdListeners.add(listener);
  return () => householdListeners.delete(listener);
}

/** The household this device is looking at: the one picked here last, else the first one the user is in. */
export function activeHouseholdId(me: Me | null | undefined, saved = savedHousehold()): number | null {
  if (!me || me.households.length === 0) return null;
  return me.households.some((h) => h.id === saved) ? saved : me.households[0].id;
}

/**
 * Points every request at the active household and refetches everything when it changes,
 * so nothing from the old household is shown in the new one.
 */
export function useActiveHousehold(me: Me | null | undefined): number | null {
  const qc = useQueryClient();
  const saved = useSyncExternalStore(subscribeHousehold, savedHousehold);
  const id = activeHouseholdId(me, saved);
  setRequestHousehold(id);
  const shown = useRef(id);
  useEffect(() => {
    if (shown.current === id) return;
    shown.current = id;
    qc.resetQueries({ predicate: (q) => q.queryKey[0] !== "me" });
  }, [id, qc]);
  return id;
}

/** Switches this device to another household the user is in. Other devices keep their own. */
export function useSwitchHousehold() {
  return saveHousehold;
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
    saveHousehold(joined.householdId);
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
