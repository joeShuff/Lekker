import { useQuery } from "@tanstack/react-query";
import { api } from "./client";
import type { HistoryEntry } from "./types";

/** Refetched after a change to anything in it (see useLiveUpdates). */
export const HISTORY_KEY = ["household", "history"];

/** The topics of the changes that the household's history shows. Changes to the household itself refetch it anyway. */
export const historyTopics = ["plan", "shopping", "stock", "recipes"];

/** Everything that happened in the household lately, newest first. */
export function useHouseholdHistory() {
  return useQuery({ queryKey: HISTORY_KEY, queryFn: () => api.get<HistoryEntry[]>("/api/household/history") });
}
