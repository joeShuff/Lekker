import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "./client";
import { makeParam } from "./plan";
import type { Meal, Menu, MenuDays, MenuInput, PlannedIngredient, Slot } from "./types";

export function useMenus() {
  return useQuery({ queryKey: ["menus"], queryFn: () => api.get<Menu[]>("/api/menus") });
}

/** When each saved menu was last eaten and is next planned, by menu id. */
export function useMenuDays() {
  return useQuery({
    queryKey: ["plan", "menu-days"],
    queryFn: () => api.get<MenuDays[]>("/api/meal-plan/menu-days"),
    select: (rows) => new Map(rows.map((r) => [r.menuId, r])),
  });
}

/**
 * What a menu needs for its own number of people. Ingredients that come from the recipes in [making] are made rather
 * than bought. It's worked out from the recipes and what's in stock, so it's asked for afresh each time.
 */
export function useMenuIngredients(id: number, making: Set<number>, enabled: boolean) {
  const make = makeParam(making);
  return useQuery({
    queryKey: ["menus", id, "ingredients", make],
    queryFn: () => api.get<PlannedIngredient[]>(`/api/menus/${id}/ingredients?${make}`),
    enabled,
    staleTime: 0,
    // Switching between making and buying changes the list in place.
    placeholderData: (shown, query) => (query?.queryKey[1] === id ? shown : undefined),
  });
}

/** Refetches menus and the plan, as planned meals show which menu they're part of. */
function useRefresh() {
  const qc = useQueryClient();
  return () => {
    qc.invalidateQueries({ queryKey: ["menus"] });
    qc.invalidateQueries({ queryKey: ["plan"] });
  };
}

/** Creates a menu, or replaces the one with this id. */
export function useSaveMenu(id?: number) {
  const onSettled = useRefresh();
  return useMutation({
    mutationFn: (input: MenuInput) => (id ? api.put<Menu>(`/api/menus/${id}`, input) : api.post<Menu>("/api/menus", input)),
    onSettled,
  });
}

export function useDeleteMenu() {
  const onSettled = useRefresh();
  return useMutation({ mutationFn: (id: number) => api.delete<void>(`/api/menus/${id}`), onSettled });
}

export function usePlanMenu(id: number) {
  const onSettled = useRefresh();
  return useMutation({
    mutationFn: (input: { date: string; slot: Slot; people: number; skipRecipes: number[] }) => api.post<Meal[]>(`/api/menus/${id}/plan`, input),
    onSettled,
  });
}
