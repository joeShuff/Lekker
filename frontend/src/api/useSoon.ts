import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { putBack } from "./cache";
import { api } from "./client";
import { useFeatures } from "./hooks";
import type { UseSoonItem, UseSoonList } from "./types";

const KEY = ["use-soon"];

/** What needs eating, less what's in the fridge when the household has storage turned off. */
export function useUseSoon() {
  const { freezer } = useFeatures();
  return useQuery({
    queryKey: KEY,
    queryFn: () => api.get<UseSoonList>("/api/use-soon"),
    select: (soon) => (freezer ? soon : { ...soon, items: soon.items.filter((i) => i.source !== "stock") }),
  });
}

/** Deals with an item: it's used up, still fine for a couple of days, or going in the freezer. It leaves the list straight away. */
export function useDealWith() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ item, how }: { item: UseSoonItem; how: "used" | "snooze" | "freeze" }) => api.post(`/api/use-soon/${item.source}/${item.id}/${how}`),
    onMutate: async ({ item }) => {
      await qc.cancelQueries({ queryKey: KEY });
      const before = qc.getQueryData<UseSoonList>(KEY);
      if (before) qc.setQueryData<UseSoonList>(KEY, { ...before, items: before.items.filter((i) => !(i.source === item.source && i.id === item.id)) });
      return { before };
    },
    onError: (_e, _v, context) => putBack(qc, KEY, context?.before),
    onSettled: () => {
      qc.invalidateQueries({ queryKey: KEY });
      qc.invalidateQueries({ queryKey: ["stock"] });
    },
  });
}

/** Changes how long something keeps, or whether it's shown at all. */
export function useSetKeepTime() {
  const qc = useQueryClient();
  return useMutation({
    // One at a time and in order, as the days are changed with quick taps.
    scope: { id: "keep-times" },
    mutationFn: (input: { name: string; days?: number; hidden?: boolean }) => api.put("/api/use-soon/keep-times", input),
    onSettled: () => qc.invalidateQueries({ queryKey: KEY }),
  });
}
