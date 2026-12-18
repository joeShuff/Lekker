import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "./client";
import type { Meal, MealInput, PlannedIngredient } from "./types";

export function useMeals(from: string, to: string) {
  return useQuery({ queryKey: ["plan", from, to], queryFn: () => api.get<Meal[]>(`/api/meal-plan?from=${from}&to=${to}`) });
}

export function usePlannedIngredients(from: string, to: string, enabled: boolean) {
  return useQuery({
    queryKey: ["plan", "ingredients", from, to],
    queryFn: () => api.get<PlannedIngredient[]>(`/api/meal-plan/ingredients?from=${from}&to=${to}`),
    enabled,
  });
}

export function useAddMeal() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (input: MealInput) => api.post<Meal>("/api/meal-plan", input),
    onSettled: () => qc.invalidateQueries({ queryKey: ["plan"] }),
  });
}
