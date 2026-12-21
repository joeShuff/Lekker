import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "./client";
import type { Shop, ShoppingItem, ShoppingItemInput, ShoppingListDetail, ShoppingListSummary, Suggestion } from "./types";

export const listKey = (id: number, shopId: number | null) => ["shopping", "list", id, shopId ?? "default"] as const;

export function useShoppingLists() {
  return useQuery({ queryKey: ["shopping", "lists"], queryFn: () => api.get<ShoppingListSummary[]>("/api/shopping-lists") });
}

export function useShoppingList(id: number | undefined, shopId: number | null) {
  return useQuery({
    queryKey: listKey(id ?? 0, shopId),
    queryFn: () => api.get<ShoppingListDetail>(`/api/shopping-lists/${id}${shopId ? `?shopId=${shopId}` : ""}`),
    enabled: !!id,
  });
}

export function useShops() {
  return useQuery({ queryKey: ["shopping", "shops"], queryFn: () => api.get<Shop[]>("/api/shops") });
}

export function useSuggestions() {
  return useQuery({ queryKey: ["shopping", "suggestions"], queryFn: () => api.get<Suggestion[]>("/api/shopping-suggestions"), staleTime: 5 * 60_000 });
}

export function useShoppingTags() {
  return useQuery({ queryKey: ["shopping", "tags"], queryFn: () => api.get<string[]>("/api/shopping-tags") });
}

/** Ticks items off straight away on screen, then tells the server. Works offline: the call waits for a connection. */
export function useToggleItem(listId: number, shopId: number | null) {
  const qc = useQueryClient();
  const key = listKey(listId, shopId);
  return useMutation({
    mutationFn: ({ item, checked }: { item: ShoppingItem; checked: boolean }) =>
      checked
        ? api.post<ShoppingItem>(`/api/shopping-items/${item.id}/check`, { shopId })
        : api.post<ShoppingItem>(`/api/shopping-items/${item.id}/uncheck`),
    onMutate: async ({ item, checked }) => {
      await qc.cancelQueries({ queryKey: key });
      const previous = qc.getQueryData<ShoppingListDetail>(key);
      if (previous) {
        const updated = { ...item, checkedAt: checked ? new Date().toISOString() : null };
        qc.setQueryData<ShoppingListDetail>(key, {
          ...previous,
          items: checked ? previous.items.filter((i) => i.id !== item.id) : [...previous.items, updated],
          recent: checked ? [updated, ...previous.recent] : previous.recent.filter((i) => i.id !== item.id),
        });
      }
      return { previous };
    },
    onError: (_e, _v, ctx) => ctx?.previous && qc.setQueryData(key, ctx.previous),
    onSettled: () => void qc.invalidateQueries({ queryKey: ["shopping"] }),
  });
}

/** The item is on the list straight away: see api/outbox.ts. The server may merge it with one that's already there. */
export function useAddItem(listId: number) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (input: ShoppingItemInput) => api.post<ShoppingItem>(`/api/shopping-lists/${listId}/items`, input),
    onSettled: () => void qc.invalidateQueries({ queryKey: ["shopping"] }),
  });
}

export function useAddItems() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ listId, items }: { listId: number; items: ShoppingItemInput[] }) =>
      api.post<{ items: ShoppingItem[] }>(`/api/shopping-lists/${listId}/items/bulk`, { items }),
    onSettled: () => void qc.invalidateQueries({ queryKey: ["shopping"] }),
  });
}
