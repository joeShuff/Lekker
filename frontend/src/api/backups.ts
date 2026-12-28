import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "./client";
import { useSetMe } from "./hooks";
import type { Me } from "./types";

export interface BackupSettings {
  every: "off" | "daily" | "weekly";
  keep: number;
}

export interface Backup {
  id: number;
  madeAt: string;
  automatic: boolean;
  madeBy?: string;
  sizeBytes: number;
  recipes: number;
  meals: number;
  photos: number;
}

export interface Backups {
  settings: BackupSettings;
  /** When the last automatic backup went wrong, if there hasn't been a good one since. */
  failedAt?: string;
  backups: Backup[];
}

const key = ["backups"];

export function useBackups() {
  return useQuery({ queryKey: key, queryFn: () => api.get<Backups>("/api/household/backups") });
}

export function useBackUpNow() {
  const qc = useQueryClient();
  return useMutation({ mutationFn: () => api.post<Backups>("/api/household/backups"), onSuccess: (b) => qc.setQueryData(key, b) });
}

export function useSaveBackupSettings() {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (settings: BackupSettings) => api.put<Backups>("/api/household/backups/settings", settings),
    onSuccess: (b) => qc.setQueryData(key, b),
  });
}

/** Makes a new household from one of this one's backups, or from a backup file, and moves into it. */
export function useRestore() {
  const setMe = useSetMe();
  return useMutation({
    mutationFn: (from: number | File) => {
      if (typeof from === "number") return api.post<Me>(`/api/household/backups/${from}/restore`);
      const form = new FormData();
      form.append("file", from);
      return api.upload<Me>("/api/backups/restore", form);
    },
    onSuccess: setMe,
  });
}

export const backupFileUrl = (id: number) => `/api/household/backups/${id}/file`;
