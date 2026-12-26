import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "./client";
import type { LoyaltyCard, LoyaltyCardInput, ScannedCard } from "./types";

export function useCards() {
  return useQuery({ queryKey: ["cards"], queryFn: () => api.get<LoyaltyCard[]>("/api/loyalty-cards") });
}

/** Adds a card, or changes the one with this id. */
export function useSaveCard(id: number | undefined) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (input: LoyaltyCardInput) => (id ? api.put<LoyaltyCard>(`/api/loyalty-cards/${id}`, input) : api.post<LoyaltyCard>("/api/loyalty-cards", input)),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["cards"] }),
  });
}

export function useDeleteCard() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (id: number) => api.delete(`/api/loyalty-cards/${id}`),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["cards"] }),
  });
}

/** Reads the barcode in a photo. The server doesn't keep the photo. */
export function scanCard(photo: Blob) {
  const form = new FormData();
  form.append("file", photo);
  return api.upload<ScannedCard>("/api/loyalty-cards/scan", form);
}

export function useScanCard() {
  return useMutation({ mutationFn: scanCard });
}
