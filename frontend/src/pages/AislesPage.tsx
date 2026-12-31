import { t } from "@lingui/core/macro";
import { Trans } from "@lingui/react/macro";
import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { ArrowDown, ArrowUp, Trash2 } from "lucide-react";
import { api } from "../api/client";
import { useCategories } from "../api/hooks";
import type { Category } from "../api/types";
import { BackLink, Button, ErrorText, IconButton, Input, PageHeader, Spinner } from "../components/ui";

export function AislesPage() {
  const categories = useCategories();
  const qc = useQueryClient();
  const [name, setName] = useState("");
  const set = (list: Category[]) => qc.setQueryData(["categories"], list);

  const add = useMutation({
    mutationFn: () => api.post<Category[]>("/api/categories", { name }),
    onSuccess: (l) => { set(l); setName(""); },
  });
  const rename = useMutation({
    mutationFn: ({ id, name }: { id: number; name: string }) => api.patch<Category[]>(`/api/categories/${id}`, { name }),
    onSuccess: set,
  });
  const reorder = useMutation({
    mutationFn: (ids: number[]) => api.put<Category[]>("/api/categories/order", { ids }),
    onSuccess: set,
  });
  const remove = useMutation({
    mutationFn: (id: number) => api.delete(`/api/categories/${id}`),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["categories"] }),
  });

  const list = categories.data ?? [];
  const move = (index: number, delta: number) => {
    const ids = list.map((c) => c.id);
    const [id] = ids.splice(index, 1);
    ids.splice(index + delta, 0, id);
    set(ids.map((i, position) => ({ ...list.find((c) => c.id === i)!, position })));
    reorder.mutate(ids);
  };

  return (
    <>
      <PageHeader title={t`Aisles`} back={<BackLink to="/household" />} />
      <div className="space-y-3 px-4">
        <p className="text-sm text-stone-600">
          <Trans>Shopping lists are grouped by aisle until Lekker has learned the order you walk round a shop.</Trans>
        </p>
        {categories.isPending ? <Spinner /> : (
          <ul className="divide-y divide-stone-100 overflow-hidden rounded-2xl bg-surface ring-1 ring-stone-100">
            {list.map((c, i) => (
              <li key={c.id} className="flex items-center gap-1 px-2 py-1">
                <Input
                  className="flex-1 border-transparent bg-transparent"
                  defaultValue={c.name}
                  onBlur={(e) => e.target.value.trim() && e.target.value !== c.name && rename.mutate({ id: c.id, name: e.target.value })}
                  aria-label={t`Aisle name`}
                />
                <IconButton aria-label={t`Move up`} disabled={i === 0} onClick={() => move(i, -1)}><ArrowUp className="size-4" /></IconButton>
                <IconButton aria-label={t`Move down`} disabled={i === list.length - 1} onClick={() => move(i, 1)}><ArrowDown className="size-4" /></IconButton>
                <IconButton aria-label={t`Delete ${c.name}`} onClick={() => remove.mutate(c.id)}><Trash2 className="size-4" /></IconButton>
              </li>
            ))}
          </ul>
        )}
        <form className="flex gap-2" onSubmit={(e) => { e.preventDefault(); add.mutate(); }}>
          <Input placeholder={t`New aisle`} value={name} onChange={(e) => setName(e.target.value)} />
          <Button type="submit" disabled={!name.trim()} busy={add.isPending}><Trans>Add</Trans></Button>
        </form>
        <ErrorText error={add.error ?? rename.error ?? reorder.error ?? remove.error} />
      </div>
    </>
  );
}
