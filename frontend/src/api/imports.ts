import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { api } from "./client";

/** A setting an import action asks for. One control per type. */
export type ImportField = {
  id: string;
  label: string;
  help?: string | null;
  required?: boolean;
  showWhen?: { field: string; equals: string } | null;
} & (
  | { type: "text"; kind?: "plain" | "url" | "password"; placeholder?: string | null }
  | { type: "checkbox"; default?: boolean }
  | { type: "dropdown"; options: FieldOption[]; default?: string | null }
  | { type: "radio"; options: FieldOption[]; default?: string }
  | { type: "file"; accept?: string[] }
  | { type: "date"; default?: string | null }
  | { type: "number"; default?: number | null; min?: number | null; max?: number | null }
);

export interface FieldOption {
  value: string;
  label: string;
}

export interface ImportAction {
  id: string;
  name: string;
  description: string;
  fields: ImportField[];
  /** The form has a Connect step that fetches more fields. */
  connect?: boolean;
}

export interface ImportProvider {
  id: string;
  name: string;
  description: string;
  icon: string;
  actions: ImportAction[];
  /** Hidden when the household has shopping turned off. */
  shoppingOnly?: boolean;
}

export type ImportKind = "recipes" | "meals" | "items" | "purchases";
export type Outcome = "create" | "update" | "link" | "skip" | "omit" | "fail";
export type RunStatus = "running" | "previewed" | "done" | "failed";

export interface ReportItem {
  name: string;
  outcome: Outcome;
  reason?: string | null;
  lekkerId?: number | null;
  date?: string | null;
  applied?: boolean;
  /** The source recipe the user can choose for on a preview. */
  sourceRecipe?: string | null;
  /** A Lekker recipe with a close name, offered for a new recipe. */
  suggestion?: { id: number; name: string } | null;
  /** The user chose what happens to it. */
  chosen?: boolean;
}

/** What happens to one source recipe: what the import works out, left out, or a Lekker recipe. */
export type ChoiceKind = { kind: "auto" | "omit" } | { kind: "link"; recipeId: number };
export type RecipeChoice = { sourceRecipe: string } & ChoiceKind;

export interface ReportSection {
  kind: ImportKind;
  applied?: boolean;
  items: ReportItem[];
}

export interface ImportRun {
  id: number;
  provider: string;
  providerName: string;
  action: string;
  actionName: string;
  status: RunStatus;
  preview: boolean;
  startedAt: string;
  finishedAt?: string | null;
  progress?: { label: string; done: number; total?: number | null } | null;
  report?: { sections: ReportSection[]; warnings: string[] } | null;
  error?: string | null;
}

export function useImportProviders() {
  return useQuery({
    queryKey: ["imports", "providers"],
    queryFn: () => api.get<ImportProvider[]>("/api/import/providers"),
    staleTime: Infinity,
  });
}

export function useImportRuns() {
  return useQuery({ queryKey: ["imports", "runs"], queryFn: () => api.get<ImportRun[]>("/api/import/runs") });
}

export function useImportRun(id: number) {
  return useQuery({
    queryKey: ["imports", "runs", id],
    queryFn: () => api.get<ImportRun>(`/api/import/runs/${id}`),
    // Live updates refresh it too; this covers a dropped connection while it runs.
    refetchInterval: (q) => (q.state.data?.status === "running" ? 2000 : false),
  });
}

export function useStartImport(provider: string, action: string) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (form: FormData) => api.upload<ImportRun>(`/api/import/${provider}/${action}`, form),
    onSuccess: (run) => {
      qc.setQueryData(["imports", "runs", run.id], run);
      qc.invalidateQueries({ queryKey: ["imports", "runs"], exact: true });
    },
  });
}

/** Checks the source can be reached and returns the fields that depend on it. */
export function useConnectImport(provider: string, action: string) {
  return useMutation({
    mutationFn: (form: FormData) => api.upload<ImportField[]>(`/api/import/${provider}/${action}/connect`, form),
  });
}

export function useApplyImport(id: number) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (kinds: ImportKind[]) => api.post<ImportRun>(`/api/import/runs/${id}/apply`, { kinds }),
    onSuccess: (run) => qc.setQueryData(["imports", "runs", id], run),
  });
}

/** Leaves a recipe of a preview out, or points it and its meals at a Lekker recipe. */
export function useChooseImportRecipe(id: number) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (choice: RecipeChoice) => api.put<ImportRun>(`/api/import/runs/${id}/choices`, choice),
    onSuccess: (run) => qc.setQueryData(["imports", "runs", id], run),
  });
}
