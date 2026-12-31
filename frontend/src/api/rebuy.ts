import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { putBack } from "./cache";
import { api } from "./client";
import type { RebuyItem, RebuyList } from "./types";

/** Under "shopping", as every tick and every item added can change it. */
const KEY = ["shopping", "rebuy"];

/** What's probably due to be bought again, going by how often it has been. */
export function useRebuy() {
  return useQuery({ queryKey: KEY, queryFn: () => api.get<RebuyList>("/api/rebuy") });
}

/** "Not yet" or "never suggest this". It leaves the suggestions straight away. */
export function useDismissRebuy() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: ({ item, how }: { item: RebuyItem; how: "snooze" | "hide" }) =>
      how === "snooze"
        ? api.post("/api/rebuy/snooze", { name: item.name, days: item.snoozeDays })
        : api.put("/api/rebuy/hidden", { name: item.name, hidden: true }),
    onMutate: async ({ item }) => {
      await qc.cancelQueries({ queryKey: KEY });
      const before = qc.getQueryData<RebuyList>(KEY);
      if (before) qc.setQueryData<RebuyList>(KEY, { ...before, items: before.items.filter((i) => i.name !== item.name) });
      return { before };
    },
    onError: (_e, _v, context) => putBack(qc, KEY, context?.before),
    onSettled: () => qc.invalidateQueries({ queryKey: KEY }),
  });
}

/** Suggests something again that was hidden. */
export function useShowRebuy() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (name: string) => api.put("/api/rebuy/hidden", { name, hidden: false }),
    onSettled: () => qc.invalidateQueries({ queryKey: KEY }),
  });
}
