import { useMutation, useMutationState, useQuery, useQueryClient } from "@tanstack/react-query";
import { putBack } from "./cache";
import { ApiError, api } from "./client";
import { HISTORY_KEY } from "./history";
import { roughParse, sameExtras, sameItemName } from "../lib/quickAdd";
import type { ItemEvent, Shop, ShoppingItem, ShoppingItemInput, ShoppingListDetail, ShoppingListSummary, Suggestion } from "./types";

export const listKey = (id: number, shopId: number | null) => ["shopping", "list", id, shopId ?? "default"] as const;

export function useShoppingLists() {
  return useQuery({ queryKey: ["shopping", "lists"], queryFn: () => api.get<ShoppingListSummary[]>("/api/shopping-lists") });
}

/** Makes a list. It's done once the lists have been fetched again, so the new one can be opened straight away. */
export function useCreateList() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (input: { name: string; shopId?: number | null }) => api.post<ShoppingListDetail>("/api/shopping-lists", input),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["shopping"] }),
  });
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

export function useItemHistory(id: number) {
  return useQuery({ queryKey: ["shopping", "history", id], queryFn: () => api.get<ItemEvent[]>(`/api/shopping-items/${id}/history`) });
}

/** What happened on all the household's lists lately, newest first. */
export function useShoppingHistory() {
  return useQuery({ queryKey: ["shopping", "history"], queryFn: () => api.get<ItemEvent[]>("/api/shopping-history") });
}

/** Does the opposite of something in the history. */
export function useUndoEvent() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (event: ItemEvent) => api.post(`/api/shopping-history/${event.id}/undo`),
    // Waits for the new history, so the line's button is gone before it can be tapped again.
    onSettled: () => Promise.all([qc.invalidateQueries({ queryKey: ["shopping"] }), qc.invalidateQueries({ queryKey: HISTORY_KEY })]),
  });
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
    onError: (_e, _v, ctx) => putBack(qc, key, ctx?.previous),
    onSettled: () => qc.invalidateQueries({ queryKey: ["shopping"] }),
  });
}

const deleteItem = (item: ShoppingItem) =>
  api.delete(`/api/shopping-items/${item.id}`).catch((e) => {
    // Someone else removed it first, which is just as good.
    if (!(e instanceof ApiError && e.status === 404)) throw e;
  });

/** Deletes an item without logging it as bought. */
export function useRemoveItem(listId: number) {
  const qc = useQueryClient();
  const lists = ["shopping", "list", listId] as const;
  return useMutation({
    mutationFn: deleteItem,
    onMutate: async (item) => {
      // Straight away, not after cancelling, so the row doesn't flash back.
      qc.setQueriesData<ShoppingListDetail>({ queryKey: lists }, (old) => old && { ...old, items: old.items.filter((i) => i.id !== item.id) });
      await qc.cancelQueries({ queryKey: lists });
    },
    // Refetching brings the row back if it couldn't be deleted.
    onSettled: () => qc.invalidateQueries({ queryKey: ["shopping"] }),
  });
}

let tempId = -1;

/** Shows a new item on the list straight away, then swaps in the server's copy (which may have merged it with another). */
export function useAddItem(listId: number) {
  const qc = useQueryClient();
  const lists = ["shopping", "list", listId] as const;
  return useMutation({
    mutationFn: (input: ShoppingItemInput) => api.post<ShoppingItem>(`/api/shopping-lists/${listId}/items`, input),
    onMutate: async (input) => {
      await qc.cancelQueries({ queryKey: lists });
      const previous = qc.getQueriesData<ShoppingListDetail>({ queryKey: lists });
      const typed = input.name ? { name: input.name.trim(), amount: input.amount ?? null, unit: input.unit ?? null } : roughParse(input.text ?? "");
      const name = typed.name;
      const suggestion = qc.getQueryData<Suggestion[]>(["shopping", "suggestions"])?.find((s) => sameItemName(name, s.name));
      const id = tempId--;
      const placeholder: ShoppingItem = {
        id,
        listId,
        name,
        ingredientId: input.ingredientId,
        amount: typed.amount,
        unit: typed.unit,
        note: input.note ?? undefined,
        priority: input.priority ?? "normal",
        tags: input.tags ?? [],
        categoryId: input.categoryId ?? suggestion?.categoryId,
        createdAt: new Date().toISOString(),
      };
      qc.setQueriesData<ShoppingListDetail>({ queryKey: lists }, (old) => {
        if (!old) return old;
        // Already on the list with the same note and tags: the server adds the amounts together, so leave the row where it is.
        if (old.items.some((i) => sameItemName(name, i.name) && sameExtras(i, input))) return old;
        // File it under its aisle straight away if another item already shows that aisle's name.
        const categoryName = [...old.items, ...old.recent].find((i) => i.categoryId != null && i.categoryId === placeholder.categoryId)?.categoryName;
        return { ...old, items: [...old.items, { ...placeholder, categoryName }] };
      });
      return { previous, id };
    },
    onSuccess: (item, _input, ctx) => {
      qc.setQueriesData<ShoppingListDetail>({ queryKey: lists }, (old) => {
        if (!old) return old;
        const others = old.items.filter((i) => i.id !== ctx?.id && i.id !== item.id);
        return { ...old, items: [...others, item], recent: old.recent.filter((i) => i.id !== item.id) };
      });
    },
    onError: (_e, _input, ctx) => ctx?.previous.forEach(([key, data]) => putBack(qc, key, data)),
    onSettled: () => qc.invalidateQueries({ queryKey: ["shopping"] }),
  });
}

interface CheckAnswer {
  item: ShoppingItem;
  needed: boolean;
}

/** Answers "Check if needed" for a bulk stored item: needed puts it with the things to buy, otherwise it comes off the list. */
export function useCheckAnswer(listId: number) {
  const qc = useQueryClient();
  const lists = ["shopping", "list", listId] as const;
  // One at a time, so an answer and its undo reach the server in that order.
  const scope = { id: "shopping-check-answer" };
  const onSettled = () => {
    qc.invalidateQueries({ queryKey: ["shopping"] });
  };
  const answer = useMutation({
    scope,
    mutationFn: async ({ item, needed }: CheckAnswer) => {
      if (needed) await api.patch<ShoppingItem>(`/api/shopping-items/${item.id}`, { checkIfNeeded: false });
      else await deleteItem(item);
    },
    onMutate: async ({ item, needed }) => {
      await qc.cancelQueries({ queryKey: lists });
      qc.setQueriesData<ShoppingListDetail>({ queryKey: lists }, (old) => old && {
        ...old,
        items: needed ? old.items.map((i) => (i.id === item.id ? { ...i, checkIfNeeded: false } : i)) : old.items.filter((i) => i.id !== item.id),
      });
    },
    // Refetching brings the row back if it couldn't be changed.
    onSettled,
  });
  const undo = useMutation({
    scope,
    mutationFn: async ({ item, needed }: CheckAnswer) => {
      if (needed) await api.patch<ShoppingItem>(`/api/shopping-items/${item.id}`, { checkIfNeeded: true });
      else {
        const { name, ingredientId, amount, unit, note, priority, tags, recipeId } = item;
        await api.post<ShoppingItem>(`/api/shopping-lists/${listId}/items`, { name, ingredientId, amount, unit, note, priority, tags, recipeId });
      }
    },
    onSettled,
  });
  return { answer, undo };
}

export function useAddItems() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ listId, items }: { listId: number; items: ShoppingItemInput[] }) =>
      api.post<{ items: ShoppingItem[] }>(`/api/shopping-lists/${listId}/items/bulk`, { items }),
    onSettled: () => qc.invalidateQueries({ queryKey: ["shopping"] }),
  });
}
