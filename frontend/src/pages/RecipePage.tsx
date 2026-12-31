import { t } from "@lingui/core/macro";
import { Trans } from "@lingui/react/macro";
import { useEffect, useState, type ReactNode } from "react";
import { Link, useLocation, useNavigate, useParams, useSearchParams } from "react-router";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { CalendarPlus, ChefHat, Clock, ExternalLink, FileDown, History, MessageSquare, Minus, Pencil, Plus, Share2, ShoppingCart, Snowflake, Thermometer, Timer, Trash2, Users } from "lucide-react";
import { AddToListSheet, toListLine } from "../components/AddToListSheet";
import { AddMealSheet } from "../components/MealSheets";
import { useStock } from "../api/stock";
import { AddStockSheet } from "../components/AddStockSheet";
import { AfterEatingSheets, MealFeedbackSheet } from "../components/MealFeedback";
import { useMeals, useRecipeHistory, useRecipeIngredients, withRecipe } from "../api/plan";
import { quantityLabel } from "../lib/stock";
import { api } from "../api/client";
import { useFeatures, useOvenScale, useRecipe, useUnitSystem } from "../api/hooks";
import type { Meal, PlannedIngredient, Recipe, RecipeIngredient, UnitSystem } from "../api/types";
import { parseStep } from "../lib/stepLinks";
import { findDurations, type Duration } from "../lib/durations";
import { findTemperatures, formatTemperature, nextScale, scaleName, type OvenScale, type Temperature } from "../lib/temperatures";
import { startTimer } from "../lib/timers";
import { unlockAlarm } from "../lib/alarm";
import { Photo, photoSrc } from "../components/Photo";
import { RichText } from "../components/RichText";
import { ShareRecipeSheet } from "../components/ShareRecipeSheet";
import { TimerRangeSheet } from "../components/TimerRangeSheet";
import { BackLink, Button, Card, ErrorText, IconButton, PageHeader, Spinner, cx } from "../components/ui";
import { ago, formatDate, formatMinutes, todayIso } from "../lib/time";
import { formatNumber, formatQuantity } from "../lib/units";
import { midSentence } from "../lib/i18n";
import { useWakeLock } from "../lib/wakeLock";

export function RecipePage() {
  const id = Number(useParams().id);
  const recipe = useRecipe(id);
  if (recipe.isPending) return <Spinner />;
  if (!recipe.data) return <div className="p-4"><ErrorText error={recipe.error} /></div>;
  // The key resets servings and ticked steps when a timer links from one recipe to another.
  return <RecipeView key={id} recipe={recipe.data} />;
}

export function ingredientName(i: Pick<RecipeIngredient, "name" | "pluralName">, amount: number | null | undefined, unitCode?: string | null) {
  // "2 onions" but "200g onion".
  return i.pluralName && amount != null && amount > 1 && (!unitCode || unitCode === "pc") ? i.pluralName : i.name;
}

/**
 * Starts timers from the times in a recipe's steps, and scrolls to a step when a timer links to it (#step-3).
 * [page] is where the recipe is shown. Render [sheet] on it: it asks how long when a step says "10 to 15 minutes".
 */
export function useStepTimers(page: string, recipe: Pick<Recipe, "name" | "steps" | "ingredients">) {
  const [range, setRange] = useState<{ step: number; low: number; high: number } | null>(null);
  const start = (step: number, seconds: number) => {
    unlockAlarm();
    startTimer({ page, recipeName: recipe.name, step, text: stepSummary(recipe.steps[step - 1].text, recipe.ingredients), seconds });
  };
  const pickTime = (step: number, { low, high }: Pick<Duration, "low" | "high">) =>
    high == null ? start(step, low) : setRange({ step, low, high });

  const { hash, key: visit } = useLocation();
  useEffect(() => {
    if (hash) document.getElementById(hash.slice(1))?.scrollIntoView({ block: "center", behavior: "smooth" });
  }, [hash, visit]);

  const sheet = range && (
    <TimerRangeSheet
      low={range.low}
      high={range.high}
      onClose={() => setRange(null)}
      onStart={(seconds) => {
        start(range.step, seconds);
        setRange(null);
      }}
    />
  );
  return { start, pickTime, sheet };
}

function RecipeView({ recipe }: { recipe: Recipe }) {
  useWakeLock();
  const history = useRecipeHistory(recipe.id);
  const lastEaten = history.data?.[0]?.date;
  const system = useUnitSystem();
  const navigate = useNavigate();
  const qc = useQueryClient();
  // The meal plan, and a recipe that uses this one, link to it with the servings they need.
  const asked = Number(useSearchParams()[0].get("servings"));
  const [servings, setServings] = useState(Number.isInteger(asked) && asked > 0 ? asked : recipe.servings);
  const [sharing, setSharing] = useState(false);
  const [doneSteps, setDoneSteps] = useState<Set<number>>(new Set());
  const [haveIngredients, setHaveIngredients] = useState<Set<number>>(new Set());
  const scale = servings / recipe.servings;
  const household = useOvenScale();
  // Tapping one temperature switches them all, until the recipe is closed.
  const [ovenScale, setOvenScale] = useState<OvenScale | null>(null);

  const remove = useMutation({
    mutationFn: () => api.delete(`/api/recipes/${recipe.id}`),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ["recipes"] });
      navigate("/recipes", { replace: true });
    },
  });

  const timers = useStepTimers(`/recipes/${recipe.id}`, recipe);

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
            <IconButton aria-label={t`Share`} onClick={() => setSharing(true)}><Share2 className="size-5" /></IconButton>
            <Link to={`/recipes/${recipe.id}/edit`} aria-label={t`Edit`} className="inline-flex size-10 items-center justify-center rounded-full text-brand-700 hover:bg-brand-50">
              <Pencil className="size-5" />
            </Link>
            <IconButton
              aria-label={t`Delete`}
              onClick={() => confirm(t`Delete ${recipe.name}?`) && remove.mutate()}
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
            {!!recipe.prepMinutes && <span><Trans>Prep {formatMinutes(recipe.prepMinutes)}</Trans></span>}
            {!!recipe.cookMinutes && <span><Trans>Cook {formatMinutes(recipe.cookMinutes)}</Trans></span>}
            {!!recipe.totalMinutes && (
              <span className="inline-flex items-center gap-1 font-medium"><Clock className="size-4" /> {formatMinutes(recipe.totalMinutes)}</span>
            )}
            {lastEaten && <span className="inline-flex items-center gap-1"><History className="size-4" /> <Trans>Eaten {ago(lastEaten)}</Trans></span>}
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
            <h2 className="flex-1 text-lg font-semibold"><Trans>Ingredients</Trans></h2>
            <div className="flex items-center gap-1 rounded-full bg-stone-100 p-1">
              <IconButton className="size-8" aria-label={t`Fewer servings`} onClick={() => setServings(Math.max(1, servings - 1))}><Minus className="size-4" /></IconButton>
              <span className="inline-flex min-w-16 items-center justify-center gap-1 text-sm font-medium"><Users className="size-4" /> {servings}</span>
              <IconButton className="size-8" aria-label={t`More servings`} onClick={() => setServings(servings + 1)}><Plus className="size-4" /></IconButton>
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
                          {i.optional && <span className="text-stone-400"> <Trans>(optional)</Trans></span>}
                        </span>
                      </button>
                      {i.madeFrom && (
                        <Link
                          to={`/recipes/${i.madeFrom.recipeId}?servings=${wholeServings(i.madeFrom.servings * scale)}`}
                          className="mb-1.5 ml-23 inline-flex items-center gap-1 rounded-full bg-brand-50 px-2.5 py-1 text-xs font-medium text-brand-700 hover:bg-brand-100"
                        >
                          <ChefHat aria-hidden className="size-3.5 shrink-0" /> <Trans>Make your own: {i.madeFrom.name}</Trans>
                        </Link>
                      )}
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
            <h2 className="mb-2 text-lg font-semibold"><Trans>Method</Trans></h2>
            <ol className="space-y-3">
              {recipe.steps.map((s, idx) => {
                const done = doneSteps.has(s.id);
                return (
                  <li key={s.id} id={`step-${idx + 1}`}>
                    {/* Tapping anywhere on the step ticks it off, except on a time, a temperature or a link inside it. */}
                    <div
                      className={cx("flex w-full cursor-pointer gap-3 text-left", done && "opacity-40")}
                      onClick={(e) => !(e.target as Element).closest("a, button") && setDoneSteps(toggle(doneSteps, s.id))}
                    >
                      <button
                        aria-label={t`Step ${idx + 1} done`}
                        aria-pressed={done}
                        onClick={() => setDoneSteps(toggle(doneSteps, s.id))}
                        className={cx("flex size-7 shrink-0 items-center justify-center rounded-full text-sm font-semibold", done ? "bg-stone-200" : "bg-brand-600 text-white")}
                      >
                        {idx + 1}
                      </button>
                      <span className="flex-1">
                        <StepText text={s.text} ingredients={recipe.ingredients} system={system} scale={scale} ovenScale={ovenScale ?? household} onOvenScale={setOvenScale} onTime={(d) => timers.pickTime(idx + 1, d)} />
                        {!!s.minutes && (
                          <span className="ml-2 text-xs">
                            <TimeChip onClick={() => timers.start(idx + 1, s.minutes! * 60)}>{formatMinutes(s.minutes)}</TimeChip>
                          </span>
                        )}
                      </span>
                    </div>
                    {s.photoId && <Photo id={s.photoId} className="mt-2 ml-10 aspect-video w-[calc(100%-2.5rem)] rounded-xl" />}
                  </li>
                );
              })}
            </ol>
          </Card>
        )}

        {recipe.notes && (
          <Card>
            <h2 className="mb-1 text-lg font-semibold"><Trans>Notes</Trans></h2>
            <p className="text-stone-700"><RichText text={recipe.notes} /></p>
          </Card>
        )}
        {recipe.sourceUrl && /^https?:\/\//i.test(recipe.sourceUrl) && (
          <a href={recipe.sourceUrl} target="_blank" rel="noreferrer" className="inline-flex items-center gap-1 text-sm text-brand-700 underline">
            <ExternalLink className="size-4" /> <Trans>Original recipe</Trans>
          </a>
        )}
        {!!history.data?.length && <RecipeHistory meals={history.data} />}
        {recipe.createdBy && <p className="text-xs text-stone-400"><Trans>Added by {recipe.createdBy}</Trans></p>}
        </div>
        </div>
      </div>
      {sharing && <ShareRecipeSheet recipe={recipe} onClose={() => setSharing(false)} />}
      {timers.sheet}
    </>
  );
}

/** Servings to open a recipe at, enough to cover what's needed. */
const wholeServings = (n: number) => Math.max(1, Math.ceil(n - 0.01));

/** A recipe's ingredients as something to shop for, without knowing what's in stock. */
function asPlanned(recipe: Recipe, scale: number): PlannedIngredient[] {
  const lines = new Map<string, PlannedIngredient>();
  for (const i of recipe.ingredients) {
    const key = `${i.ingredientId}-${i.unit ?? ""}-${i.madeFrom?.recipeId ?? ""}`;
    const amount = i.amount == null ? null : i.amount * scale;
    const line = lines.get(key);
    if (line) {
      if (amount != null) line.amount = (line.amount ?? 0) + amount;
      line.optional &&= i.optional;
    } else {
      lines.set(key, { ingredientId: i.ingredientId, name: i.name, amount, unit: i.unit, recipes: [recipe.name], recipeIds: [recipe.id], inStock: false, optional: i.optional, madeFrom: i.madeFrom });
    }
  }
  return [...lines.values()];
}

/** Buttons under the recipe title. Later features add theirs here. */
function RecipeActions({ recipe, servings }: { recipe: Recipe; servings: number }) {
  const features = useFeatures();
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
  const [making, setMaking] = useState<Set<number>>(new Set());
  const needed = useRecipeIngredients(recipe.id, servings, making, shopping);
  // The recipe's own lines do until the server answers, or when there's no signal.
  const toBuy = needed.data ?? (making.size ? undefined : asPlanned(recipe, scale));
  const lines = (toBuy ?? []).map((i) => {
    const notes = recipe.ingredients.filter((x) => x.ingredientId === i.ingredientId && x.note).map((x) => x.note);
    const alsoFor = i.recipes.some((name) => name !== recipe.name) && t`for ${i.recipes.join(", ")}`;
    return toListLine(features.freezer ? i : { ...i, inStock: false }, [...notes, alsoFor].filter(Boolean).join(" · ") || undefined);
  });
  return (
    <>
      {features.shopping && (
        <Button variant="secondary" onClick={() => { setMaking(new Set()); setShopping(true); }}>
          <ShoppingCart className="size-4" /> <Trans>Add to list</Trans>
        </Button>
      )}
      {features.plan && (
        <Button variant="secondary" onClick={() => setPlanning(true)}>
          <CalendarPlus className="size-4" /> <Trans context="button">Plan</Trans>
        </Button>
      )}
      <Button variant="secondary" busy={madeIt.isPending} onClick={() => madeIt.mutate()}>
        <ChefHat className="size-4" /> <Trans>Made it today</Trans>
      </Button>
      {features.freezer && (
        <Button variant="secondary" onClick={() => setFreezing(true)}>
          <Snowflake className="size-4" /> <Trans>Put away</Trans>
        </Button>
      )}
      <a
        href={`/api/recipes/${recipe.id}/pdf?servings=${servings}`}
        download
        className="inline-flex items-center justify-center gap-2 rounded-xl border border-brand-100 bg-surface px-4 py-2.5 text-sm font-medium text-brand-700 transition-colors hover:bg-brand-50"
      >
        <FileDown className="size-4" /> <Trans>Download PDF</Trans>
      </a>
      <AddToListSheet open={shopping} onClose={() => setShopping(false)} title={t`${recipe.name} for ${servings}`}
        lines={lines}
        loading={!toBuy}
        error={!toBuy && needed.error}
        updating={needed.isPlaceholderData}
        onMake={(recipeId, make) => setMaking(withRecipe(making, recipeId, make))}
      />
      <AddMealSheet open={planning} onClose={() => setPlanning(false)} recipe={{ id: recipe.id, name: recipe.name, servings }} />
      {features.freezer && inStock.length > 0 && (
        <Link to="/stock" className="inline-flex items-center gap-1 rounded-xl bg-sky-50 px-3 py-2.5 text-sm text-sky-800">
          <Snowflake className="size-4" /> <Trans>{formatNumber(portions, true)} in the {midSentence(inStock[0].locationName)}</Trans>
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
      <h2 className="mb-2 text-lg font-semibold"><Trans>History</Trans></h2>
      <ul className="divide-y divide-stone-100">
        {shown.map((m) => (
          <li key={m.id} className="py-2">
            <div className="flex items-center gap-2 text-sm">
              <span className="font-medium">
                {formatDate(m.date, { weekday: "short", day: "numeric", month: "short", year: m.date.startsWith(thisYear) ? undefined : "numeric" })}
              </span>
              {m.stockItemId && <span className="inline-flex items-center gap-0.5 text-xs text-sky-700"><Snowflake className="size-3" /> <Trans>from the freezer</Trans></span>}
              {m.leftovers != null && (
                <span className="text-xs text-stone-500"><Trans>· {quantityLabel({ quantity: m.leftovers, unit: m.leftoversUnit }, system)} put away</Trans></span>
              )}
              <button className="ml-auto inline-flex items-center gap-1 text-xs text-brand-700" onClick={() => setEditing(m.id)}>
                <MessageSquare className="size-3" /> {m.comment || m.photoIds.length ? t`Edit` : t`Add comment`}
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
        <button className="mt-1 text-sm text-brand-700 underline" onClick={() => setAll(true)}><Trans>Show all {meals.length}</Trans></button>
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

/** The start of a step as plain text, to say what a timer is for. */
function stepSummary(text: string, ingredients: RecipeIngredient[]) {
  return parseStep(text)
    .map((p) => (p.kind === "text" ? p.text : (ingredients.find((i) => i.ingredientId === p.ingredientId)?.name ?? "")))
    .join("")
    .slice(0, 1000)
    .replace(/\[([^[\]]+)\]\([^)]*\)/g, "$1")
    .replace(/\*|__/g, "")
    .replace(/\s+/g, " ")
    .trim()
    .slice(0, 120);
}

/** A time that starts a timer when tapped. */
export function TimeChip({ onClick, children }: { onClick: () => void; children: ReactNode }) {
  return (
    <button type="button" title={t`Start a timer`} onClick={onClick} className="rounded bg-saffron/25 px-1 font-medium hover:bg-saffron/40">
      <Timer aria-hidden className="mr-0.5 inline size-[1em] align-[-0.125em]" />
      {children}
    </button>
  );
}

/** A temperature that switches to the next scale when tapped. */
function TemperatureChip({ temperature, scale, onScale }: { temperature: Temperature; scale: OvenScale; onScale: (s: OvenScale) => void }) {
  const next = nextScale(temperature, scale);
  return (
    <button
      type="button"
      title={t`Recipe says ${temperature.text}. Tap for ${scaleName(next)}`}
      onClick={() => onScale(next)}
      className="rounded bg-saffron/25 px-1 font-medium hover:bg-saffron/40"
    >
      <Thermometer aria-hidden className="mr-0.5 inline size-[1em] align-[-0.125em]" />
      {formatTemperature(temperature, scale)}
    </button>
  );
}

/** Step text with its times and temperatures as chips. */
function withChips(text: string, before: string, scale: OvenScale, onScale: (s: OvenScale) => void, onTime: (d: Duration) => void): ReactNode {
  const chips = [
    ...findDurations(text).map((d) => ({ ...d, chip: <TimeChip onClick={() => onTime(d)}>{d.text}</TimeChip> })),
    ...findTemperatures(text, before).map((t) => ({ ...t, chip: <TemperatureChip temperature={t} scale={scale} onScale={onScale} /> })),
  ].sort((a, b) => a.index - b.index);
  const out: ReactNode[] = [];
  let last = 0;
  for (const c of chips) {
    if (c.index < last) continue;
    const end = c.index + c.text.length;
    // Keeps a comma or full stop on the same line as the chip before it.
    const punctuation = text.slice(end).match(/^[.,;:!?)]+/)?.[0] ?? "";
    out.push(text.slice(last, c.index), <span key={c.index} className="whitespace-nowrap">{c.chip}{punctuation}</span>);
    last = end + punctuation.length;
  }
  out.push(text.slice(last));
  return out;
}

/**
 * A step with its times and temperatures tappable and its ingredient links filled in, scaled to the servings chosen
 * above. Times don't scale.
 */
export function StepText({ text, ingredients, system, scale, ovenScale, onOvenScale, onTime }: {
  text: string;
  ingredients: RecipeIngredient[];
  system: UnitSystem;
  scale: number;
  ovenScale: OvenScale;
  onOvenScale: (s: OvenScale) => void;
  onTime: (d: Duration) => void;
}) {
  const parts = parseStep(text);
  /** The step up to a part of it, with ingredients by name, so "Heat the {{oil}} to 180C" isn't read as an oven. */
  const upTo = (i: number) =>
    parts.slice(0, i).map((p) => (p.kind === "text" ? p.text : (ingredients.find((x) => x.ingredientId === p.ingredientId)?.name ?? ""))).join("");
  return (
    <>
      {parts.map((part, i) => {
        if (part.kind === "text") {
          return <RichText key={i} text={part.text} renderText={(t, before) => withChips(t, upTo(i) + before, ovenScale, onOvenScale, onTime)} />;
        }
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
