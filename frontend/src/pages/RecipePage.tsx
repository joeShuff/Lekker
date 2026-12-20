import { useEffect, useState } from "react";
import { Link, useNavigate, useParams } from "react-router";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { CalendarPlus, ChefHat, Clock, ExternalLink, History, MessageSquare, Minus, Pencil, Plus, ShoppingCart, Snowflake, Trash2, Users } from "lucide-react";
import { AddToListSheet, type ListLine } from "../components/AddToListSheet";
import { AddMealSheet } from "../components/MealSheets";
import { useStock } from "../api/stock";
import { AddStockSheet } from "../components/AddStockSheet";
import { AfterEatingSheets, MealFeedbackSheet } from "../components/MealFeedback";
import { useMeals, useRecipeHistory } from "../api/plan";
import { quantityLabel } from "../lib/stock";
import { api } from "../api/client";
import { useRecipe, useUnitSystem } from "../api/hooks";
import type { Meal, Recipe, RecipeIngredient, UnitSystem } from "../api/types";
import { parseStep } from "../lib/stepLinks";
import { Photo, photoSrc } from "../components/Photo";
import { RichText } from "../components/RichText";
import { BackLink, Button, Card, ErrorText, IconButton, PageHeader, Spinner, cx } from "../components/ui";
import { ago, formatDate, formatMinutes, todayIso } from "../lib/time";
import { singularOf } from "../lib/plurals";
import { formatNumber, formatQuantity } from "../lib/units";

export function RecipePage() {
  const id = Number(useParams().id);
  const recipe = useRecipe(id);
  if (recipe.isPending) return <Spinner />;
  if (!recipe.data) return <div className="p-4"><ErrorText error={recipe.error} /></div>;
  return <RecipeView recipe={recipe.data} />;
}

/** Keeps the phone screen on while a recipe is open, where supported. */
function useWakeLock() {
  useEffect(() => {
    let lock: { release: () => Promise<void> } | null = null;
    const nav = navigator as Navigator & { wakeLock?: { request: (t: "screen") => Promise<{ release: () => Promise<void> }> } };
    const request = () => nav.wakeLock?.request("screen").then((l) => (lock = l)).catch(() => {});
    request();
    const onVisible = () => document.visibilityState === "visible" && request();
    document.addEventListener("visibilitychange", onVisible);
    return () => {
      document.removeEventListener("visibilitychange", onVisible);
      lock?.release().catch(() => {});
    };
  }, []);
}

export function ingredientName(i: Pick<RecipeIngredient, "name" | "pluralName">, amount: number | null | undefined, unitCode?: string | null) {
  // "2 onions" but "200g onion". One of something saved as "eggs" with no plural reads "1 egg".
  if (amount == null || (unitCode && unitCode !== "pc")) return i.name;
  if (amount > 1) return i.pluralName || i.name;
  return i.pluralName ? i.name : singularOf(i.name);
}

function RecipeView({ recipe }: { recipe: Recipe }) {
  useWakeLock();
  const history = useRecipeHistory(recipe.id);
  const lastEaten = history.data?.[0]?.date;
  const system = useUnitSystem();
  const navigate = useNavigate();
  const qc = useQueryClient();
  const [servings, setServings] = useState(recipe.servings);
  const [doneSteps, setDoneSteps] = useState<Set<number>>(new Set());
  const [haveIngredients, setHaveIngredients] = useState<Set<number>>(new Set());
  const scale = servings / recipe.servings;

  const remove = useMutation({
    mutationFn: () => api.delete(`/api/recipes/${recipe.id}`),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["recipes"] });
      navigate("/recipes", { replace: true });
    },
  });

  const sections = groupBySection(recipe.ingredients);
  const toggle = (set: Set<number>, id: number) => {
    const next = new Set(set);
    if (next.has(id)) next.delete(id);
    else next.add(id);
    return next;
  };

  return (
    <>
      <PageHeader
        title=""
        back={<BackLink to="/recipes" />}
        actions={
          <>
            <Link to={`/recipes/${recipe.id}/edit`} aria-label="Edit" className="inline-flex size-10 items-center justify-center rounded-full text-brand-700 hover:bg-brand-50">
              <Pencil className="size-5" />
            </Link>
            <IconButton
              aria-label="Delete"
              onClick={() => confirm(`Delete ${recipe.name}?`) && remove.mutate()}
            >
              <Trash2 className="size-5" />
            </IconButton>
          </>
        }
      />
      <div className="space-y-4 px-4 pb-6">
        <div className="space-y-4 lg:grid lg:grid-cols-2 lg:items-start lg:gap-8 lg:space-y-0">
        {recipe.photoIds.length > 0 && (
          <div className="-mx-4 flex snap-x snap-mandatory gap-2 overflow-x-auto px-4 lg:mx-0 lg:px-0">
            {recipe.photoIds.map((p) => (
              <Photo key={p} id={p} className="aspect-[4/3] w-full shrink-0 snap-center rounded-2xl" alt={recipe.name} />
            ))}
          </div>
        )}
        <div className="space-y-4">
        <div>
          <h1 className="text-2xl font-semibold lg:text-4xl">{recipe.name}</h1>
          {recipe.description && <p className="mt-1 text-stone-600">{recipe.description}</p>}
          <div className="mt-2 flex flex-wrap gap-x-4 gap-y-1 text-sm text-stone-600">
            {!!recipe.prepMinutes && <span>Prep {formatMinutes(recipe.prepMinutes)}</span>}
            {!!recipe.cookMinutes && <span>Cook {formatMinutes(recipe.cookMinutes)}</span>}
            {!!recipe.totalMinutes && (
              <span className="inline-flex items-center gap-1 font-medium"><Clock className="size-4" /> {formatMinutes(recipe.totalMinutes)}</span>
            )}
            {lastEaten && <span className="inline-flex items-center gap-1"><History className="size-4" /> Eaten {ago(lastEaten)}</span>}
          </div>
          {recipe.tags.length > 0 && (
            <div className="mt-2 flex flex-wrap gap-1">
              {recipe.tags.map((t) => <span key={t} className="rounded-full bg-brand-50 px-2 py-0.5 text-xs text-brand-700">{t}</span>)}
            </div>
          )}
        </div>

        <ErrorText error={remove.error} />
        <div id="recipe-actions" className="flex flex-wrap gap-2">
          <RecipeActions recipe={recipe} servings={servings} />
        </div>
        </div>
        </div>

        {/* On a computer, ingredients sit beside the method and stay in view while you scroll. */}
        <div className="space-y-4 lg:grid lg:grid-cols-[minmax(0,2fr)_minmax(0,3fr)] lg:items-start lg:gap-6 lg:space-y-0">
        <Card className="lg:sticky lg:top-20">
          <div className="mb-2 flex items-center">
            <h2 className="flex-1 text-lg font-semibold">Ingredients</h2>
            <div className="flex items-center gap-1 rounded-full bg-stone-100 p-1">
              <IconButton className="size-8" aria-label="Fewer servings" onClick={() => setServings(Math.max(1, servings - 1))}><Minus className="size-4" /></IconButton>
              <span className="inline-flex min-w-16 items-center justify-center gap-1 text-sm font-medium"><Users className="size-4" /> {servings}</span>
              <IconButton className="size-8" aria-label="More servings" onClick={() => setServings(servings + 1)}><Plus className="size-4" /></IconButton>
            </div>
          </div>
          {sections.map(([section, items]) => (
            <div key={section ?? ""} className="mt-2">
              {section && <h3 className="mt-3 mb-1 text-sm font-semibold text-stone-500">{section}</h3>}
              <ul>
                {items.map((i) => {
                  const qty = formatQuantity(i.amount, i.unit, system, scale);
                  const have = haveIngredients.has(i.id);
                  return (
                    <li key={i.id}>
                      <button className={cx("flex w-full gap-3 py-1.5 text-left", have && "text-stone-400 line-through")} onClick={() => setHaveIngredients(toggle(haveIngredients, i.id))}>
                        <span className="w-20 shrink-0 text-right font-medium tabular-nums">{qty}</span>
                        <span>
                          {ingredientName(i, i.amount == null ? null : i.amount * scale, i.unit)}
                          {i.note && <span className="text-stone-500">, {i.note}</span>}
                          {i.optional && <span className="text-stone-400"> (optional)</span>}
                        </span>
                      </button>
                    </li>
                  );
                })}
              </ul>
            </div>
          ))}
        </Card>

        <div className="space-y-4">
        {recipe.steps.length > 0 && (
          <Card>
            <h2 className="mb-2 text-lg font-semibold">Method</h2>
            <ol className="space-y-3">
              {recipe.steps.map((s, idx) => {
                const done = doneSteps.has(s.id);
                return (
                  <li key={s.id}>
                    <button className={cx("flex w-full gap-3 text-left", done && "opacity-40")} onClick={() => setDoneSteps(toggle(doneSteps, s.id))}>
                      <span className={cx("flex size-7 shrink-0 items-center justify-center rounded-full text-sm font-semibold", done ? "bg-stone-200" : "bg-brand-600 text-white")}>
                        {idx + 1}
                      </span>
                      <span className="flex-1">
                        <StepText text={s.text} ingredients={recipe.ingredients} system={system} scale={scale} />
                        {!!s.minutes && <span className="ml-2 text-xs text-stone-500">({formatMinutes(s.minutes)})</span>}
                      </span>
                    </button>
                    {s.photoId && <Photo id={s.photoId} className="mt-2 ml-10 aspect-video w-[calc(100%-2.5rem)] rounded-xl" />}
                  </li>
                );
              })}
            </ol>
          </Card>
        )}

        {recipe.notes && (
          <Card>
            <h2 className="mb-1 text-lg font-semibold">Notes</h2>
            <p className="text-stone-700"><RichText text={recipe.notes} /></p>
          </Card>
        )}
        {recipe.sourceUrl && (
          <a href={recipe.sourceUrl} target="_blank" rel="noreferrer" className="inline-flex items-center gap-1 text-sm text-brand-700 underline">
            <ExternalLink className="size-4" /> Original recipe
          </a>
        )}
        {!!history.data?.length && <RecipeHistory meals={history.data} />}
        {recipe.createdBy && <p className="text-xs text-stone-400">Added by {recipe.createdBy}</p>}
        </div>
        </div>
      </div>
    </>
  );
}

/** Buttons under the recipe title. Later features add theirs here. */
function RecipeActions({ recipe, servings }: { recipe: Recipe; servings: number }) {
  const qc = useQueryClient();
  const today = todayIso();
  const todays = useMeals(today, today);
  const [eaten, setEaten] = useState<Meal | null>(null);
  const [freezing, setFreezing] = useState(false);
  // Ticks off today's plan if it's on there, otherwise adds it to today as already eaten.
  const madeIt = useMutation({
    mutationFn: () => {
      const planned = todays.data?.find((m) => m.recipeId === recipe.id && !m.stockItemId && !m.done);
      return planned
        ? api.post<Meal>(`/api/meal-plan/${planned.id}/done`, { done: true })
        : api.post<Meal>("/api/meal-plan", { date: today, slot: "dinner", recipeId: recipe.id, servings, done: true });
    },
    onSuccess: (m) => {
      qc.invalidateQueries({ queryKey: ["plan"] });
      setEaten(m);
    },
  });
  const stock = useStock();
  const inStock = (stock.data ?? []).filter((s) => s.recipeId === recipe.id);
  const portions = inStock.reduce((n, s) => n + (s.unit ? 0 : s.quantity), 0);
  const [planning, setPlanning] = useState(false);
  const [shopping, setShopping] = useState(false);
  const scale = servings / recipe.servings;
  const lines: ListLine[] = recipe.ingredients.map((i) => ({
    key: String(i.id),
    label: i.name,
    detail: i.note ?? undefined,
    skip: i.optional,
    skipReason: i.optional ? "Optional" : undefined,
    input: { ingredientId: i.ingredientId, amount: i.amount == null ? null : i.amount * scale, unit: i.unit, recipeId: recipe.id },
  }));
  return (
    <>
      <Button variant="secondary" onClick={() => setShopping(true)}>
        <ShoppingCart className="size-4" /> Add to list
      </Button>
      <Button variant="secondary" onClick={() => setPlanning(true)}>
        <CalendarPlus className="size-4" /> Plan
      </Button>
      <Button variant="secondary" busy={madeIt.isPending} onClick={() => madeIt.mutate()}>
        <ChefHat className="size-4" /> Made it today
      </Button>
      <Button variant="secondary" onClick={() => setFreezing(true)}>
        <Snowflake className="size-4" /> Put away
      </Button>
      <AddToListSheet open={shopping} onClose={() => setShopping(false)} title={`${recipe.name} for ${servings}`} lines={lines} />
      <AddMealSheet open={planning} onClose={() => setPlanning(false)} recipe={{ id: recipe.id, name: recipe.name, servings }} />
      {inStock.length > 0 && (
        <Link to="/stock" className="inline-flex items-center gap-1 rounded-xl bg-sky-50 px-3 py-2.5 text-sm text-sky-800">
          <Snowflake className="size-4" /> {formatNumber(portions, true)} in the {inStock[0].locationName.toLowerCase()}
        </Link>
      )}
      <AfterEatingSheets meal={eaten} onClose={() => setEaten(null)} />
      <AddStockSheet open={freezing} onClose={() => setFreezing(false)} recipe={recipe} defaultQuantity={Math.max(1, servings - 2)} />
      <ErrorText error={madeIt.error} />
    </>
  );
}

/** Each time the recipe was eaten, newest first, with how it went. */
function RecipeHistory({ meals }: { meals: Meal[] }) {
  const system = useUnitSystem();
  const [all, setAll] = useState(false);
  const [editing, setEditing] = useState<number | null>(null);
  const shown = all ? meals : meals.slice(0, 5);
  const editingMeal = meals.find((m) => m.id === editing);
  const thisYear = new Date().getFullYear().toString();
  return (
    <Card>
      <h2 className="mb-2 text-lg font-semibold">History</h2>
      <ul className="divide-y divide-stone-100">
        {shown.map((m) => (
          <li key={m.id} className="py-2">
            <div className="flex items-center gap-2 text-sm">
              <span className="font-medium">
                {formatDate(m.date, { weekday: "short", day: "numeric", month: "short", year: m.date.startsWith(thisYear) ? undefined : "numeric" })}
              </span>
              {m.stockItemId && <span className="inline-flex items-center gap-0.5 text-xs text-sky-700"><Snowflake className="size-3" /> from the freezer</span>}
              {m.leftovers != null && (
                <span className="text-xs text-stone-500">· {quantityLabel({ quantity: m.leftovers, unit: m.leftoversUnit }, system)} put away</span>
              )}
              <button className="ml-auto inline-flex items-center gap-1 text-xs text-brand-700" onClick={() => setEditing(m.id)}>
                <MessageSquare className="size-3" /> {m.comment || m.photoIds.length ? "Edit" : "Add comment"}
              </button>
            </div>
            {m.comment && <p className="mt-1 text-sm whitespace-pre-line text-stone-700">{m.comment}</p>}
            {m.photoIds.length > 0 && (
              <div className="mt-2 flex gap-2 overflow-x-auto">
                {m.photoIds.map((p) => (
                  <a key={p} href={photoSrc(p)} target="_blank" rel="noreferrer"><Photo id={p} thumb className="size-20 shrink-0 rounded-xl" /></a>
                ))}
              </div>
            )}
          </li>
        ))}
      </ul>
      {meals.length > shown.length && (
        <button className="mt-1 text-sm text-brand-700 underline" onClick={() => setAll(true)}>Show all {meals.length}</button>
      )}
      {editingMeal && <MealFeedbackSheet meal={editingMeal} open onClose={() => setEditing(null)} />}
    </Card>
  );
}

export function groupBySection<T extends { section?: string | null }>(items: T[]): [string | null, T[]][] {
  const groups = new Map<string | null, T[]>();
  for (const i of items) {
    const key = i.section ?? null;
    if (!groups.has(key)) groups.set(key, []);
    groups.get(key)!.push(i);
  }
  return [...groups.entries()];
}

/** A step with its ingredient links filled in, scaled to the servings chosen above. */
function StepText({ text, ingredients, system, scale }: { text: string; ingredients: RecipeIngredient[]; system: UnitSystem; scale: number }) {
  return (
    <>
      {parseStep(text).map((part, i) => {
        if (part.kind === "text") return <RichText key={i} text={part.text} />;
        const line = ingredients.find((x) => x.ingredientId === part.ingredientId);
        const amount = part.amount ?? line?.amount ?? null;
        const unit = part.amount != null ? part.unit : (line?.unit ?? null);
        const qty = formatQuantity(amount, unit, system, scale);
        const name = line ? ingredientName(line, amount == null ? null : amount * scale, unit) : "";
        return (
          <span key={i} className="rounded bg-brand-50 px-1 font-medium text-brand-700">
            {[qty, name].filter(Boolean).join(" ")}
          </span>
        );
      })}
    </>
  );
}
