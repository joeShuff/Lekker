import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "./client";
import type { StockEvent, StockInput, StockItem, StorageLocation } from "./types";

export function useStorage() {
  return useQuery({ queryKey: ["stock", "locations"], queryFn: () => api.get<StorageLocation[]>("/api/storage") });
}

export function useStock() {
  return useQuery({ queryKey: ["stock", "items"], queryFn: () => api.get<StockItem[]>("/api/stock") });
}

export function useStockHistory(enabled: boolean) {
  return useQuery({ queryKey: ["stock", "history"], queryFn: () => api.get<StockEvent[]>("/api/stock/history"), enabled });
}

export function useAddStock() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (input: StockInput) => api.post<StockItem>("/api/stock", input),
    onSettled: (_i, _e, input) => {
      qc.invalidateQueries({ queryKey: ["stock"] });
      // Leftovers show in the meal's history.
      if (input.mealId) qc.invalidateQueries({ queryKey: ["plan"] });
    },
  });
}

export function useUseStock() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ id, quantity = 1 }: { id: number; quantity?: number }) => api.post(`/api/stock/${id}/use`, { quantity }),
    onSettled: () => void qc.invalidateQueries({ queryKey: ["stock"] }),
  });
}
