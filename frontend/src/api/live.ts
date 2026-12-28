import { useEffect } from "react";
import { useQueryClient } from "@tanstack/react-query";
import { HISTORY_KEY, historyTopics } from "./history";

/** "Use soon" is worked out from what was bought, stored and planned. */
const useSoonTopics = ["shopping", "stock", "plan", "ingredients"];

/**
 * Listens for changes made by other people in the household and refetches what changed.
 * The server sends `{ topic, id }`; every query whose key starts with the topic is refreshed.
 */
export function useLiveUpdates(enabled: boolean, householdId: number | null | undefined) {
  const qc = useQueryClient();
  useEffect(() => {
    if (!enabled || !householdId) return;
    let source: EventSource | null = null;
    let retry: ReturnType<typeof setTimeout> | undefined;
    let closed = false;

    const connect = () => {
      source = new EventSource("/api/events");
      source.addEventListener("change", (e) => {
        try {
          const { topic } = JSON.parse((e as MessageEvent).data) as { topic: string };
          qc.invalidateQueries({ queryKey: [topic] });
          if (useSoonTopics.includes(topic)) qc.invalidateQueries({ queryKey: ["use-soon"] });
          if (historyTopics.includes(topic)) qc.invalidateQueries({ queryKey: HISTORY_KEY });
          if (topic === "household") qc.invalidateQueries({ queryKey: ["me"] });
        } catch {
          /* ignore malformed events */
        }
      });
      source.onopen = () => {
        // We may have missed changes while disconnected.
        qc.invalidateQueries({ predicate: (q) => q.queryKey[0] !== "me" });
      };
      source.onerror = () => {
        source?.close();
        if (!closed) retry = setTimeout(connect, 3000);
      };
    };
    connect();
    return () => {
      closed = true;
      clearTimeout(retry);
      source?.close();
    };
  }, [enabled, householdId, qc]);
}
