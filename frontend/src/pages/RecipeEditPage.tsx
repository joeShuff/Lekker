import { t } from "@lingui/core/macro";
import { Trans } from "@lingui/react/macro";
import { useEffect, useRef, useState } from "react";
import { useNavigate, useParams } from "react-router";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { ArrowDown, ArrowUp, Carrot, ChefHat, ClipboardPaste, ImagePlus, Plus, Trash2, X } from "lucide-react";
import { insertLink, toWritten } from "../lib/stepLinks";
import { api } from "../api/client";
import { useIngredients, useRecipe } from "../api/hooks";
import type { ParsedLine, Photo as PhotoT, Recipe, RecipeInput } from "../api/types";
import { RecipePicker } from "../components/MealSheets";
import { Photo } from "../components/Photo";
import { Sheet } from "../components/Sheet";
import { UnitSelect } from "../components/UnitSelect";
import { BackLink, Button, Card, ErrorText, Field, IconButton, Input, PageHeader, Spinner, Textarea } from "../components/ui";

interface IngredientRow {
  key: number;
  name: string;
  amount: string;
  unit: string | null;
  note: string;
  section: string;
  optional: boolean;
  /** The recipe it can be made from, and how many servings of it are needed. */
  madeFrom: { recipeId: number; name: string; servings: string } | null;
}

interface StepRow {
  key: number;
  text: string;
  minutes: string;
  photoId: number | null;
}

/** Braces mean something in translations, so the example is kept out of them. */
const linkExample = "{{Butter|50 g}}";

let nextKey = 1;
const key = () => nextKey++;

function emptyIngredient(section = ""): IngredientRow {
  return { key: key(), name: "", amount: "", unit: null, note: "", section, optional: false, madeFrom: null };
}

function toForm(r?: Recipe) {
  return {
    name: r?.name ?? "",
    description: r?.description ?? "",
    servings: String(r?.servings ?? 4),
    prepMinutes: r?.prepMinutes?.toString() ?? "",
    cookMinutes: r?.cookMinutes?.toString() ?? "",
    sourceUrl: r?.sourceUrl ?? "",
    notes: r?.notes ?? "",
    tags: r?.tags.join(", ") ?? "",
    photoIds: r?.photoIds ?? [],
    ingredients: r?.ingredients.length
      ? r.ingredients.map((i) => ({
          key: key(),
          name: i.name,
          amount: i.amount?.toString() ?? "",
          unit: i.unit ?? null,
          note: i.note ?? "",
          section: i.section ?? "",
          optional: i.optional,
          madeFrom: i.madeFrom ? { ...i.madeFrom, servings: String(i.madeFrom.servings) } : null,
        }))
      : [emptyIngredient()],
    steps: r?.steps.length
      ? r.steps.map((s) => ({ key: key(), text: toWritten(s.text, new Map(r.ingredients.map((i) => [i.ingredientId, i.name]))), minutes: s.minutes?.toString() ?? "", photoId: s.photoId ?? null }))
      : [{ key: key(), text: "", minutes: "", photoId: null }],
  };
}

type Form = ReturnType<typeof toForm>;

const num = (s: string) => {
  const n = parseFloat(s.replace(",", "."));
  return Number.isFinite(n) ? n : null;
};

function toInput(f: Form): RecipeInput {
  return {
    name: f.name,
    description: f.description || null,
    servings: Math.max(1, Math.round(num(f.servings) ?? 4)),
    prepMinutes: num(f.prepMinutes),
    cookMinutes: num(f.cookMinutes),
    sourceUrl: f.sourceUrl || null,
    notes: f.notes || null,
    tags: f.tags.split(",").map((t) => t.trim()).filter(Boolean),
    photoIds: f.photoIds,
    ingredients: f.ingredients
      .filter((i) => i.name.trim())
      .map((i) => ({
        name: i.name.trim(),
        amount: num(i.amount),
        unit: i.unit,
        note: i.note || null,
        section: i.section || null,
        optional: i.optional,
        madeFrom: i.madeFrom && { recipeId: i.madeFrom.recipeId, servings: num(i.madeFrom.servings) },
      })),
    steps: f.steps.filter((s) => s.text.trim() || s.photoId).map((s) => ({ text: s.text, minutes: num(s.minutes), photoId: s.photoId })),
  };
}

export async function uploadPhoto(file: File): Promise<PhotoT> {
  const form = new FormData();
  form.append("file", file);
  return api.upload<PhotoT>("/api/photos", form);
}

export function RecipeEditPage() {
  const id = useParams().id ? Number(useParams().id) : undefined;
  const recipe = useRecipe(id);
  if (id && recipe.isPending) return <Spinner />;
  if (id && !recipe.data) return <ErrorText error={recipe.error} />;
  return <RecipeEditor key={id ?? "new"} recipe={recipe.data} />;
}

function move<T>(list: T[], index: number, delta: number): T[] {
  const next = [...list];
  const [item] = next.splice(index, 1);
  next.splice(index + delta, 0, item);
  return next;
}

function RecipeEditor({ recipe }: { recipe?: Recipe }) {
  const [form, setForm] = useState<Form>(() => toForm(recipe));
  const [pasteOpen, setPasteOpen] = useState(false);
  const [uploading, setUploading] = useState(false);
  const [uploadError, setUploadError] = useState<unknown>(null);
  const navigate = useNavigate();
  const qc = useQueryClient();
  const library = useIngredients();
  const photoInput = useRef<HTMLInputElement>(null);
  const update = (patch: Partial<Form>) => setForm((f) => ({ ...f, ...patch }));
  const setIngredient = (k: number, patch: Partial<IngredientRow>) =>
    setForm((f) => ({ ...f, ingredients: f.ingredients.map((i) => (i.key === k ? { ...i, ...patch } : i)) }));
  // Which step is picking an ingredient to link, and each step's textarea so the link goes in at the cursor.
  const [linking, setLinking] = useState<number | null>(null);
  // Which ingredient is picking the recipe it's made from.
  const [makingFrom, setMakingFrom] = useState<number | null>(null);
  const stepBoxes = useRef(new Map<number, HTMLTextAreaElement>());
  const linkable = [...new Set(form.ingredients.map((i) => i.name.trim()).filter(Boolean))];
  const addLink = (name: string) => {
    const k = linking;
    setLinking(null);
    if (k == null) return;
    const box = stepBoxes.current.get(k);
    const step = form.steps.find((x) => x.key === k);
    if (!step) return;
    const { text, cursor } = insertLink(step.text, box?.selectionStart ?? step.text.length, name);
    setStep(k, { text });
    requestAnimationFrame(() => {
      box?.focus();
      box?.setSelectionRange(cursor, cursor);
    });
  };

  const setStep = (k: number, patch: Partial<StepRow>) =>
    setForm((f) => ({ ...f, steps: f.steps.map((s) => (s.key === k ? { ...s, ...patch } : s)) }));

  // Fill in the usual unit when an ingredient from the library is picked.
  const defaultUnits = new Map((library.data ?? []).map((i) => [i.name.toLowerCase(), i.defaultUnit]));

  const save = useMutation({
    mutationFn: () => {
      const input = toInput(form);
      return recipe ? api.put<Recipe>(`/api/recipes/${recipe.id}`, input) : api.post<Recipe>("/api/recipes", input);
    },
    onSuccess: (r) => {
      qc.invalidateQueries({ queryKey: ["recipes"] });
      qc.invalidateQueries({ queryKey: ["ingredients"] });
      qc.setQueryData(["recipes", r.id], r);
      navigate(`/recipes/${r.id}`, { replace: true });
    },
  });

  const addPhotos = async (files: FileList | null, onAdded: (p: PhotoT) => void) => {
    if (!files?.length) return;
    setUploading(true);
    setUploadError(null);
    try {
      for (const file of Array.from(files)) onAdded(await uploadPhoto(file));
    } catch (e) {
      setUploadError(e);
    } finally {
      setUploading(false);
    }
  };

  const sectionsUsed = [...new Set(form.ingredients.map((i) => i.section).filter(Boolean))];

  return (
    <>
      <PageHeader
        title={recipe ? t`Edit recipe` : t`New recipe`}
        back={<BackLink to={recipe ? `/recipes/${recipe.id}` : "/recipes"} />}
        actions={<Button onClick={() => save.mutate()} busy={save.isPending} disabled={!form.name.trim() || uploading}><Trans>Save</Trans></Button>}
      />
      <datalist id="ingredient-library">
        {library.data?.map((i) => <option key={i.id} value={i.name} />)}
      </datalist>
      <datalist id="ingredient-sections">
        {sectionsUsed.map((s) => <option key={s} value={s} />)}
      </datalist>
      <form className="space-y-4 px-4 pb-8" onSubmit={(e) => { e.preventDefault(); save.mutate(); }}>
        <ErrorText error={save.error} />
        <Card className="space-y-3">
          <Field label={t`Name`}>
            <Input value={form.name} onChange={(e) => update({ name: e.target.value })} required autoFocus={!recipe} />
          </Field>
          <Field label={t`Description`}>
            <Textarea rows={2} value={form.description} onChange={(e) => update({ description: e.target.value })} />
          </Field>
          <div className="grid grid-cols-3 gap-3">
            <Field label={t`Serves`}>
              <Input inputMode="numeric" value={form.servings} onChange={(e) => update({ servings: e.target.value })} />
            </Field>
            <Field label={t`Prep (min)`}>
              <Input inputMode="numeric" value={form.prepMinutes} onChange={(e) => update({ prepMinutes: e.target.value })} />
            </Field>
            <Field label={t`Cook (min)`}>
              <Input inputMode="numeric" value={form.cookMinutes} onChange={(e) => update({ cookMinutes: e.target.value })} />
            </Field>
          </div>
          <Field label={t`Tags`} hint={t`Comma separated, e.g. pasta, freezable, quick`}>
            <Input value={form.tags} onChange={(e) => update({ tags: e.target.value })} />
          </Field>
        </Card>

        <Card className="space-y-3">
          <h2 className="font-semibold"><Trans>Photos</Trans></h2>
          <div className="flex flex-wrap gap-2">
            {form.photoIds.map((p, i) => (
              <div key={p} className="relative">
                <Photo id={p} thumb className="size-24 rounded-xl" />
                {i === 0 && <span className="absolute bottom-1 left-1 rounded bg-black/50 px-1 text-[10px] text-white"><Trans>Cover</Trans></span>}
                <button type="button" aria-label={t`Remove photo`} className="absolute -top-2 -right-2 rounded-full bg-surface p-1 shadow" onClick={() => update({ photoIds: form.photoIds.filter((x) => x !== p) })}>
                  <X className="size-3" />
                </button>
                {i > 0 && (
                  <button type="button" className="absolute top-1 left-1 rounded bg-surface/80 px-1 text-[10px]" onClick={() => update({ photoIds: move(form.photoIds, i, -i) })}>
                    <Trans>Make cover</Trans>
                  </button>
                )}
              </div>
            ))}
            <button type="button" className="flex size-24 flex-col items-center justify-center gap-1 rounded-xl border-2 border-dashed border-stone-300 text-xs text-stone-500" onClick={() => photoInput.current?.click()} disabled={uploading}>
              <ImagePlus className="size-6" />
              {uploading ? t`Uploading…` : t`Add photo`}
            </button>
            <input
              ref={photoInput}
              type="file"
              accept="image/*"
              multiple
              hidden
              onChange={(e) => {
                addPhotos(e.target.files, (p) => setForm((f) => ({ ...f, photoIds: [...f.photoIds, p.id] })));
                e.target.value = "";
              }}
            />
          </div>
          <ErrorText error={uploadError} />
        </Card>

        <Card className="space-y-3">
          <div className="flex items-center">
            <h2 className="flex-1 font-semibold"><Trans>Ingredients</Trans></h2>
            <Button type="button" variant="ghost" onClick={() => setPasteOpen(true)}>
              <ClipboardPaste className="size-4" /> <Trans>Paste list</Trans>
            </Button>
          </div>
          <div className="space-y-3">
            {form.ingredients.map((i, idx) => (
              <div key={i.key} className="space-y-1.5 rounded-xl bg-stone-50 p-2">
                <div className="flex items-center gap-1.5">
                  <Input
                    className="min-w-0 flex-1 px-2"
                    list="ingredient-library"
                    placeholder={t`Ingredient`}
                    aria-label={t`Ingredient`}
                    value={i.name}
                    onChange={(e) => {
                      const unit = i.unit ?? defaultUnits.get(e.target.value.toLowerCase()) ?? null;
                      setIngredient(i.key, { name: e.target.value, unit });
                    }}
                  />
                  {!i.madeFrom && (
                    <IconButton type="button" className="size-8" aria-label={t`Make it from a recipe`} title={t`Make it from a recipe`} onClick={() => setMakingFrom(i.key)}>
                      <ChefHat className="size-5" />
                    </IconButton>
                  )}
                </div>
                {i.madeFrom && (
                  <div className="flex items-center gap-1.5 rounded-lg bg-brand-50 py-1 pr-1 pl-2 text-sm text-brand-700">
                    <ChefHat aria-hidden className="size-4 shrink-0" />
                    <span className="min-w-0 flex-1 truncate">{i.madeFrom.name}</span>
                    <Input
                      className="w-14 shrink-0 px-2 py-1 text-sm"
                      inputMode="decimal"
                      aria-label={t`Servings of ${i.madeFrom.name}`}
                      value={i.madeFrom.servings}
                      onChange={(e) => setIngredient(i.key, { madeFrom: { ...i.madeFrom!, servings: e.target.value } })}
                    />
                    <span><Trans>servings</Trans></span>
                    <IconButton type="button" className="size-7" aria-label={t`Unlink the recipe`} onClick={() => setIngredient(i.key, { madeFrom: null })}><X className="size-4" /></IconButton>
                  </div>
                )}
                <div className="flex gap-1.5">
                  <Input className="w-16 shrink-0 px-2 py-1.5 text-sm" inputMode="decimal" placeholder={t`Qty`} aria-label={t`Amount`} value={i.amount} onChange={(e) => setIngredient(i.key, { amount: e.target.value })} />
                  <UnitSelect className="min-h-0 w-24 shrink-0 px-2 py-1.5 text-sm" value={i.unit} onChange={(unit) => setIngredient(i.key, { unit })} emptyLabel="–" />
                  <Input className="min-w-0 flex-1 px-2 py-1.5 text-sm" placeholder={t`Note`} aria-label={t`Note`} value={i.note} onChange={(e) => setIngredient(i.key, { note: e.target.value })} />
                </div>
                <div className="flex items-center gap-1.5">
                  <Input className="min-w-0 flex-1 px-2 py-1.5 text-sm" list="ingredient-sections" placeholder={t`Section`} aria-label={t`Section`} value={i.section} onChange={(e) => setIngredient(i.key, { section: e.target.value })} />
                  <label className="flex items-center gap-1 text-xs text-stone-600" title={t`Optional`}>
                    <input type="checkbox" checked={i.optional} onChange={(e) => setIngredient(i.key, { optional: e.target.checked })} aria-label={t`Optional`} /> <Trans>Opt</Trans>
                  </label>
                  <IconButton type="button" className="size-7" aria-label={t`Move ingredient up`} disabled={idx === 0} onClick={() => update({ ingredients: move(form.ingredients, idx, -1) })}><ArrowUp className="size-4" /></IconButton>
                  <IconButton type="button" className="size-7" aria-label={t`Move ingredient down`} disabled={idx === form.ingredients.length - 1} onClick={() => update({ ingredients: move(form.ingredients, idx, 1) })}><ArrowDown className="size-4" /></IconButton>
                  <IconButton type="button" className="size-7" aria-label={t`Remove ingredient`} onClick={() => update({ ingredients: form.ingredients.filter((x) => x.key !== i.key) })}>
                    <Trash2 className="size-4" />
                  </IconButton>
                </div>
              </div>
            ))}
          </div>
          <Button type="button" variant="secondary" className="w-full" onClick={() => update({ ingredients: [...form.ingredients, emptyIngredient(form.ingredients.at(-1)?.section)] })}>
            <Plus className="size-4" /> <Trans>Add ingredient</Trans>
          </Button>
        </Card>

        <Card className="space-y-3">
          <div>
            <h2 className="font-semibold"><Trans>Method</Trans></h2>
            <p className="text-xs text-stone-500">
              <Trans>Tap the carrot to put an ingredient in a step. Its amount then scales with the servings. For part of it, write the amount after a bar: {linkExample}.</Trans>
            </p>
          </div>
          {form.steps.map((s, idx) => (
            <div key={s.key} className="space-y-2">
              <div className="flex items-start gap-2">
                <span className="mt-2 flex size-7 shrink-0 items-center justify-center rounded-full bg-brand-600 text-sm font-semibold text-white">{idx + 1}</span>
                <Textarea
                  rows={3}
                  value={s.text}
                  aria-label={t`Step ${idx + 1}`}
                  ref={(el) => { if (el) stepBoxes.current.set(s.key, el); else stepBoxes.current.delete(s.key); }}
                  onChange={(e) => setStep(s.key, { text: e.target.value })}
                />
              </div>
              <div className="flex items-center gap-2 pl-9">
                <Input className="w-28" inputMode="numeric" placeholder={t`Minutes`} aria-label={t`Minutes`} value={s.minutes} onChange={(e) => setStep(s.key, { minutes: e.target.value })} />
                {s.photoId ? (
                  <div className="relative">
                    <Photo id={s.photoId} thumb className="size-10 rounded-lg" />
                    <button type="button" aria-label={t`Remove step photo`} className="absolute -top-2 -right-2 rounded-full bg-surface p-0.5 shadow" onClick={() => setStep(s.key, { photoId: null })}><X className="size-3" /></button>
                  </div>
                ) : (
                  <label className="cursor-pointer text-brand-700" aria-label={t`Add step photo`}>
                    <ImagePlus className="size-5" />
                    <input type="file" accept="image/*" hidden onChange={(e) => addPhotos(e.target.files, (p) => setStep(s.key, { photoId: p.id }))} />
                  </label>
                )}
                <IconButton type="button" className="size-8" aria-label={t`Link an ingredient`} title={t`Link an ingredient`} disabled={!linkable.length} onClick={() => setLinking(s.key)}>
                  <Carrot className="size-5" />
                </IconButton>
                <span className="flex-1" />
                <IconButton type="button" className="size-8" aria-label={t`Move step up`} disabled={idx === 0} onClick={() => update({ steps: move(form.steps, idx, -1) })}><ArrowUp className="size-4" /></IconButton>
                <IconButton type="button" className="size-8" aria-label={t`Move step down`} disabled={idx === form.steps.length - 1} onClick={() => update({ steps: move(form.steps, idx, 1) })}><ArrowDown className="size-4" /></IconButton>
                <IconButton type="button" className="size-8" aria-label={t`Remove step`} onClick={() => update({ steps: form.steps.filter((x) => x.key !== s.key) })}><Trash2 className="size-4" /></IconButton>
              </div>
            </div>
          ))}
          <Button type="button" variant="secondary" className="w-full" onClick={() => update({ steps: [...form.steps, { key: key(), text: "", minutes: "", photoId: null }] })}>
            <Plus className="size-4" /> <Trans>Add step</Trans>
          </Button>
        </Card>

        <Card className="space-y-3">
          <Field label={t`Notes`}>
            <Textarea rows={3} value={form.notes} onChange={(e) => update({ notes: e.target.value })} />
          </Field>
          <Field label={t`Source link`}>
            <Input type="url" value={form.sourceUrl} onChange={(e) => update({ sourceUrl: e.target.value })} />
          </Field>
        </Card>
        <Button type="submit" className="w-full" busy={save.isPending} disabled={!form.name.trim() || uploading}><Trans>Save recipe</Trans></Button>
      </form>
      <Sheet open={linking != null} onClose={() => setLinking(null)} title={t`Link an ingredient`}>
        <ul className="divide-y divide-stone-100 overflow-hidden rounded-2xl bg-surface ring-1 ring-stone-100">
          {linkable.map((name) => (
            <li key={name}>
              <button type="button" className="w-full px-4 py-3 text-left hover:bg-stone-50" onClick={() => addLink(name)}>{name}</button>
            </li>
          ))}
        </ul>
      </Sheet>
      <Sheet open={makingFrom != null} onClose={() => setMakingFrom(null)} tall title={t`Make it from a recipe`}>
        <RecipePicker
          exclude={recipe?.id}
          onPick={(r) => {
            const row = form.ingredients.find((x) => x.key === makingFrom);
            if (row) setIngredient(row.key, { name: row.name.trim() ? row.name : r.name, madeFrom: { recipeId: r.id, name: r.name, servings: String(r.servings) } });
            setMakingFrom(null);
          }}
        />
      </Sheet>
      <PasteSheet
        open={pasteOpen}
        onClose={() => setPasteOpen(false)}
        onParsed={(lines) =>
          setForm((f) => ({
            ...f,
            ingredients: [
              ...f.ingredients.filter((i) => i.name.trim()),
              ...lines.map((l) => ({
                key: key(),
                name: l.name,
                amount: l.amount?.toString() ?? "",
                unit: l.unit,
                note: l.note ?? "",
                section: "",
                optional: false,
                madeFrom: null,
              })),
            ],
          }))
        }
      />
    </>
  );
}

function PasteSheet({ open, onClose, onParsed }: { open: boolean; onClose: () => void; onParsed: (l: ParsedLine[]) => void }) {
  const [text, setText] = useState("");
  useEffect(() => { if (!open) setText(""); }, [open]);
  const parse = useMutation({
    mutationFn: () => api.post<ParsedLine[]>("/api/parse-ingredients", { lines: text.split("\n") }),
    onSuccess: (lines) => {
      onParsed(lines);
      onClose();
    },
  });
  return (
    <Sheet open={open} onClose={onClose} title={t`Paste ingredients`}>
      <div className="space-y-3">
        <p className="text-sm text-stone-600"><Trans>One per line, like "2 tbsp olive oil" or "500g beef mince".</Trans></p>
        <Textarea rows={8} value={text} onChange={(e) => setText(e.target.value)} autoFocus />
        <ErrorText error={parse.error} />
        <Button className="w-full" onClick={() => parse.mutate()} busy={parse.isPending} disabled={!text.trim()}><Trans>Add ingredients</Trans></Button>
      </div>
    </Sheet>
  );
}
