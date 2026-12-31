import { plural, t } from "@lingui/core/macro";
import { Plural, Trans } from "@lingui/react/macro";
import { useMemo, useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { Link, useSearchParams } from "react-router";
import { Carrot, ChevronRight, PackageOpen, Plus, Search } from "lucide-react";
import { api } from "../api/client";
import { useCategories, useFeatures, useIngredients } from "../api/hooks";
import type { Ingredient, IngredientInput } from "../api/types";
import { Sheet } from "../components/Sheet";
import { UnitSelect } from "../components/UnitSelect";
import { BackLink, Button, Chip, Empty, ErrorText, Field, Input, PageHeader, Select, Spinner, Textarea } from "../components/ui";
import { unitLabel } from "../lib/units";

const recipeCount = (n: number) => plural(n, { one: "# recipe", other: "# recipes" });

export function IngredientsPage() {
  // Aisles are only for shopping.
  const { shopping } = useFeatures();
  const ingredients = useIngredients();
  const categories = useCategories();
  // Kept in the address, so coming back from an ingredient's recipes finds the same list.
  const [params, setParams] = useSearchParams();
  const query = params.get("q") ?? "";
  const picked = params.get("aisle");
  const aisle = picked === null || picked === "none" || picked === "bulk" ? picked : Number(picked);
  const setParam = (name: string, value: string) =>
    setParams((p) => { if (value) p.set(name, value); else p.delete(name); return p; }, { replace: true });
  const setQuery = (q: string) => setParam("q", q);
  const setAisle = (a: number | "none" | "bulk" | null) => setParam("aisle", String(a ?? ""));
  const [editing, setEditing] = useState<Ingredient | "new" | null>(null);

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    return (ingredients.data ?? []).filter(
      (i) =>
        (!q || i.name.toLowerCase().includes(q) || i.pluralName?.toLowerCase().includes(q)) &&
        (aisle === null || (aisle === "none" ? !i.categoryId : aisle === "bulk" ? i.bulkStored : i.categoryId === aisle)),
    );
  }, [ingredients.data, query, aisle]);

  return (
    <>
      <PageHeader
        title={t`Ingredients`}
        back={<BackLink to="/household" />}
        actions={
          <Button onClick={() => setEditing("new")}>
            <Plus className="size-4" /> <Trans>Add</Trans>
          </Button>
        }
      />
      <div className="space-y-3 px-4">
        <div className="relative">
          <Search className="pointer-events-none absolute top-3 left-3 size-5 text-stone-400" />
          <Input className="pl-10" placeholder={t`Search ingredients`} value={query} onChange={(e) => setQuery(e.target.value)} />
        </div>
        <div className="-mx-4 flex gap-2 overflow-x-auto px-4 pb-1">
          <Chip active={aisle === null} onClick={() => setAisle(null)}><Trans>All</Trans></Chip>
          <Chip active={aisle === "bulk"} onClick={() => setAisle("bulk")}><Trans>Bulk stored</Trans></Chip>
          {shopping && categories.data?.map((c) => (
            <Chip key={c.id} active={aisle === c.id} onClick={() => setAisle(c.id)}>{c.name}</Chip>
          ))}
          {shopping && <Chip active={aisle === "none"} onClick={() => setAisle("none")}><Trans>No aisle</Trans></Chip>}
        </div>
        {ingredients.isPending ? (
          <Spinner />
        ) : filtered.length === 0 ? (
          <Empty icon={<Carrot className="size-10" />} title={aisle === "bulk" && !query ? t`Nothing bulk stored yet` : query ? t`Nothing matches` : t`No ingredients yet`}>
            <p className="text-sm">{aisle === "bulk" ? t`Open an ingredient and tick Bulk stored.` : t`Ingredients are added here, or automatically when you save a recipe.`}</p>
          </Empty>
        ) : (
          <ul className="divide-y divide-stone-100 overflow-hidden rounded-2xl bg-surface ring-1 ring-stone-100">
            {filtered.map((i) => (
              <li key={i.id} className="flex">
                <button className="flex min-w-0 flex-1 items-center gap-3 px-4 py-3 text-left hover:bg-stone-50" onClick={() => setEditing(i)}>
                  <div className="flex-1">
                    <div className="font-medium">{i.name}</div>
                    <div className="text-xs text-stone-500">
                      {[shopping && i.categoryName, i.defaultUnit && unitLabel(i.defaultUnit)].filter(Boolean).join(" · ") || (shopping && t`No aisle`)}
                    </div>
                  </div>
                  {i.bulkStored && (
                    <span className="flex items-center gap-1 rounded-full bg-saffron/15 px-2 py-0.5 text-xs text-stone-700">
                      <PackageOpen className="size-3.5" /> <Trans>Bulk</Trans>
                    </span>
                  )}
                </button>
                {i.usageCount > 0 && (
                  <Link to={`/ingredients/${i.id}/recipes`} aria-label={plural(i.usageCount, { one: `# recipe with ${i.name}`, other: `# recipes with ${i.name}` })} className="flex shrink-0 items-center gap-0.5 pr-3 pl-2 text-xs font-medium text-brand-700 hover:bg-stone-50">
                    {recipeCount(i.usageCount)} <ChevronRight className="size-4" />
                  </Link>
                )}
              </li>
            ))}
          </ul>
        )}
      </div>
      <IngredientSheet ingredient={editing} onClose={() => setEditing(null)} />
    </>
  );
}

export function IngredientSheet({ ingredient, onClose, onSaved }: {
  ingredient: Ingredient | "new" | null;
  onClose: () => void;
  onSaved?: (i: Ingredient) => void;
}) {
  const open = ingredient !== null;
  const existing = ingredient && ingredient !== "new" ? ingredient : null;
  return (
    <Sheet open={open} onClose={onClose} title={existing ? existing.name : t`New ingredient`}>
      {open && <IngredientForm key={existing?.id ?? "new"} existing={existing} onDone={(i) => { onSaved?.(i); onClose(); }} onDeleted={onClose} />}
    </Sheet>
  );
}

function IngredientForm({ existing, onDone, onDeleted }: { existing: Ingredient | null; onDone: (i: Ingredient) => void; onDeleted: () => void }) {
  const { shopping } = useFeatures();
  const categories = useCategories();
  const qc = useQueryClient();
  const [form, setForm] = useState<IngredientInput>({
    name: existing?.name ?? "",
    pluralName: existing?.pluralName ?? "",
    categoryId: existing?.categoryId ?? null,
    defaultUnit: existing?.defaultUnit ?? null,
    notes: existing?.notes ?? "",
    bulkStored: existing?.bulkStored ?? false,
  });
  const save = useMutation({
    mutationFn: () => (existing ? api.put<Ingredient>(`/api/ingredients/${existing.id}`, form) : api.post<Ingredient>("/api/ingredients", form)),
    onSuccess: (i) => {
      qc.invalidateQueries({ queryKey: ["ingredients"] });
      onDone(i);
    },
  });
  const library = useIngredients();
  const [mergeInto, setMergeInto] = useState<number | null>(null);
  const merge = useMutation({
    mutationFn: () => api.post<Ingredient>(`/api/ingredients/${existing!.id}/merge`, { intoId: mergeInto }),
    onSuccess: (i) => {
      qc.invalidateQueries({ queryKey: ["ingredients"] });
      qc.invalidateQueries({ queryKey: ["recipes"] });
      onDone(i);
    },
  });
  const remove = useMutation({
    mutationFn: () => api.delete(`/api/ingredients/${existing!.id}`),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["ingredients"] });
      onDeleted();
    },
  });

  return (
    <form className="space-y-3" onSubmit={(e) => { e.preventDefault(); save.mutate(); }}>
      <Field label={t`Name`}>
        <Input value={form.name} onChange={(e) => setForm({ ...form, name: e.target.value })} autoFocus required />
      </Field>
      <Field label={t`Plural`} hint={t`Optional, e.g. tomatoes`}>
        <Input value={form.pluralName ?? ""} onChange={(e) => setForm({ ...form, pluralName: e.target.value })} />
      </Field>
      <div className="grid auto-cols-fr grid-flow-col gap-3">
        {shopping && (
          <Field label={t`Aisle`}>
            <Select value={form.categoryId ?? ""} onChange={(e) => setForm({ ...form, categoryId: e.target.value ? Number(e.target.value) : null })}>
              <option value=""><Trans>None</Trans></option>
              {categories.data?.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
            </Select>
          </Field>
        )}
        <Field label={t`Usual unit`}>
          <UnitSelect value={form.defaultUnit} onChange={(defaultUnit) => setForm({ ...form, defaultUnit })} emptyLabel={t`Any`} />
        </Field>
      </div>
      <label className="flex items-start gap-3 rounded-xl bg-stone-50 px-3 py-2.5 ring-1 ring-stone-200">
        <input
          type="checkbox"
          className="mt-0.5 size-5 shrink-0 accent-brand-600"
          checked={form.bulkStored ?? false}
          onChange={(e) => setForm({ ...form, bulkStored: e.target.checked })}
        />
        <span>
          <span className="block text-sm font-medium text-stone-700"><Trans>Bulk stored</Trans></span>
          <span className="block text-xs text-stone-500">{shopping
            ? <Trans>You usually have plenty in. When a recipe adds it to a shopping list, it goes under “Check if needed”.</Trans>
            : <Trans>You usually have plenty in. “What can I make?” doesn't list it as needed.</Trans>}</span>
        </span>
      </label>
      <Field label={t`Notes`}>
        <Textarea rows={2} value={form.notes ?? ""} onChange={(e) => setForm({ ...form, notes: e.target.value })} />
      </Field>
      <ErrorText error={save.error ?? remove.error ?? merge.error} />
      <div className="flex gap-2">
        {existing && (
          <Button type="button" variant="danger" busy={remove.isPending} onClick={() => remove.mutate()}>
            <Trans>Delete</Trans>
          </Button>
        )}
        <Button type="submit" className="flex-1" busy={save.isPending}><Trans>Save</Trans></Button>
      </div>
      {existing && existing.usageCount > 0 && (
        <p className="text-xs text-stone-500"><Plural value={existing.usageCount} one="Used in # recipe. Renaming updates it." other="Used in # recipes. Renaming updates them all." /></p>
      )}
      {existing && (
        <div className="space-y-2 border-t border-stone-200 pt-3">
          <span className="text-sm font-medium text-stone-700"><Trans>Duplicate? Merge it into another ingredient</Trans></span>
          <div className="flex gap-2">
            <Select value={mergeInto ?? ""} onChange={(e) => setMergeInto(e.target.value ? Number(e.target.value) : null)} aria-label={t`Merge into`}>
              <option value=""><Trans>Choose…</Trans></option>
              {library.data?.filter((i) => i.id !== existing.id).map((i) => <option key={i.id} value={i.id}>{i.name}</option>)}
            </Select>
            <Button type="button" variant="secondary" disabled={!mergeInto} busy={merge.isPending} onClick={() => merge.mutate()}><Trans>Merge</Trans></Button>
          </div>
        </div>
      )}
    </form>
  );
}
