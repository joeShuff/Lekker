import { useMutation, useMutationState, useQuery, useQueryClient } from "@tanstack/react-query";
import { ApiError, api } from "./client";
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

interface Toggle {
  item: ShoppingItem;
  checked: boolean;
}

const TOGGLE = ["shopping-toggle"];

/** Ticks the server hasn't answered yet, by item id: true for ticked off, false for put back. */
export function usePendingToggles(): Map<number, boolean> {
  const pending = useMutationState({
    filters: { mutationKey: TOGGLE, status: "pending" },
    select: (m) => m.state.variables as Toggle | undefined,
  });
  return new Map(pending.flatMap((t) => (t ? [[t.item.id, t.checked] as const] : [])));
}

/** Ticks items off straight away on screen, then tells the server. Works offline: the call waits for a connection. */
export function useToggleItem(listId: number, shopId: number | null) {
  const qc = useQueryClient();
  const key = listKey(listId, shopId);
  return useMutation({
    mutationKey: TOGGLE,
    // One at a time, so a tick and its undo reach the server in that order.
    scope: { id: "shopping-toggle" },
    mutationFn: ({ item, checked }: Toggle) =>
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

/** Deletes an item without logging it as bought. */
export function useRemoveItem(listId: number) {
  const qc = useQueryClient();
  const lists = ["shopping", "list", listId] as const;
  return useMutation({
    mutationFn: (item: ShoppingItem) =>
      api.delete(`/api/shopping-items/${item.id}`).catch((e) => {
        // Someone else removed it first, which is just as good.
        if (!(e instanceof ApiError && e.status === 404)) throw e;
      }),
    onMutate: async (item) => {
      // Straight away, not after cancelling, so the row doesn't flash back.
      qc.setQueriesData<ShoppingListDetail>({ queryKey: lists }, (old) => old && { ...old, items: old.items.filter((i) => i.id !== item.id) });
      await qc.cancelQueries({ queryKey: lists });
    },
    // Refetching brings the row back if it couldn't be deleted.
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
