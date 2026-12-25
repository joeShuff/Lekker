import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api, ApiError } from "./client";
import type { Category, Features, HouseholdDetail, Ingredient, Me, Recipe, RecipeSummary, RecipeUses, TagCount, UnitSystem } from "./types";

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

/** The version of the server. It can be newer than VERSION until the web app updates itself. */
export function useServerVersion() {
  return useQuery({ queryKey: ["version"], queryFn: () => api.get<{ version: string }>("/api/health") }).data?.version;
}

export function useHousehold() {
  return useQuery({ queryKey: ["household"], queryFn: () => api.get<HouseholdDetail>("/api/household") });
}

/** Sets the signed-in user after login, sign-up or a household change, and drops data from the old household. */
export function useSetMe() {
  const qc = useQueryClient();
  return (me: Me | null) => {
    const previous = qc.getQueryData<Me | null>(["me"]);
    if (previous?.currentHouseholdId !== me?.currentHouseholdId || previous?.id !== me?.id) {
      qc.removeQueries({ predicate: (q) => q.queryKey[0] !== "me" });
    }
    qc.setQueryData(["me"], me);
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
  return me?.households.find((h) => h.id === me.currentHouseholdId)?.unitSystem ?? "metric";
}

const allFeatures: Features = { plan: true, shopping: true, freezer: true };

/** What the household has turned on. Everything is, until we know otherwise. */
export function useFeatures(): Features {
  const me = useMe().data;
  return me?.households.find((h) => h.id === me.currentHouseholdId)?.features ?? allFeatures;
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

/** Which ingredients each recipe uses. */
export function useRecipeUses() {
  return useQuery({ queryKey: ["recipes", "ingredients"], queryFn: () => api.get<RecipeUses[]>("/api/recipe-ingredients") });
}

export function useRecipeTags() {
  return useQuery({ queryKey: ["recipes", "tags"], queryFn: () => api.get<TagCount[]>("/api/recipe-tags") });
}
