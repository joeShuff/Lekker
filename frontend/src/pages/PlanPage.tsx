import { useMemo, useState } from "react";
import { CalendarDays, Check, ChevronLeft, ChevronRight, Plus, ShoppingCart, Snowflake } from "lucide-react";
import { useMeals, usePlannedIngredients } from "../api/plan";
import type { Meal } from "../api/types";
import { AddToListSheet, type ListLine } from "../components/AddToListSheet";
import { AddMealSheet, MealSheet, slotLabels } from "../components/MealSheets";
import { Photo } from "../components/Photo";
import { Button, ErrorText, IconButton, PageHeader, Spinner, cx } from "../components/ui";
import { addDays, dayLabel, dayRange, shortDate } from "../lib/dates";
import { todayIso } from "../lib/time";

const DAYS_KEY = "lekker.planDays";
const DAY_OPTIONS = [3, 5, 7, 10, 14, 21, 28];

/** How many days the plan shows, remembered on this device. Default a week. */
function planDays(): number {
  const n = Number(localStorage.getItem(DAYS_KEY));
  return DAY_OPTIONS.includes(n) ? n : 7;
}

export function PlanPage() {
  const today = todayIso();
  const [start, setStart] = useState(today);
  const [days, setDays] = useState(planDays);
  const end = addDays(start, days - 1);
  const meals = useMeals(start, end);
  const [adding, setAdding] = useState<string | null>(null);
  const [editing, setEditing] = useState<Meal | null>(null);
  const [shopping, setShopping] = useState(false);
  // Shop for what's left of the range: from today if it's in it.
  const shopFrom = start <= today && today <= end ? today : start;
  const needed = usePlannedIngredients(shopFrom, end, shopping);

  const lines: ListLine[] = useMemo(
    () =>
      (needed.data ?? []).map((i) => ({
        key: `${i.ingredientId}-${i.unit ?? ""}`,
        label: i.name,
        detail: `for ${i.recipes.join(", ")}`,
        skip: i.inStock || i.optional,
        skipReason: i.inStock ? "You have some in stock" : i.optional ? "Optional" : undefined,
        input: { ingredientId: i.ingredientId, amount: i.amount, unit: i.unit, recipeId: i.recipeIds[0] },
      })),
    [needed.data],
  );

  const byDay = new Map<string, Meal[]>();
  for (const m of meals.data ?? []) {
    if (!byDay.has(m.date)) byDay.set(m.date, []);
    byDay.get(m.date)!.push(m);
  }

  return (
    <>
      <PageHeader
        title="Meal plan"
        actions={
          <Button variant="secondary" onClick={() => setShopping(true)}>
            <ShoppingCart className="size-4" /> Shop
          </Button>
        }
      />
      <div className="space-y-3 px-4 pb-6">
        <div className="flex items-center gap-2">
          <IconButton aria-label={`Previous ${days} days`} onClick={() => setStart(addDays(start, -days))}><ChevronLeft className="size-5" /></IconButton>
          <div className="flex-1 text-center font-medium">
            {shortDate(start)} – {shortDate(end)}
          </div>
          <IconButton aria-label={`Next ${days} days`} onClick={() => setStart(addDays(start, days))}><ChevronRight className="size-5" /></IconButton>
        </div>
        <div className="flex items-center justify-center gap-3 text-sm">
          <label className="flex items-center gap-2 text-stone-600">
            Show
            <select
              aria-label="Days to show"
              className="rounded-xl border border-stone-200 bg-surface px-2 py-1 text-base outline-none focus:border-brand-500 focus:ring-2 focus:ring-brand-100"
              value={days}
              onChange={(e) => {
                const n = Number(e.target.value);
                setDays(n);
                localStorage.setItem(DAYS_KEY, String(n));
              }}
            >
              {DAY_OPTIONS.map((n) => <option key={n} value={n}>{n} days</option>)}
            </select>
          </label>
          {start !== today && (
            <button className="flex items-center gap-1 text-brand-700 underline" onClick={() => setStart(today)}>
              <CalendarDays className="size-4" /> Back to today
            </button>
          )}
        </div>
        <ErrorText error={meals.error} />
        {meals.isPending ? <Spinner /> : (
        <div className="space-y-3 lg:grid lg:grid-cols-7 lg:gap-2 lg:space-y-0">
        {dayRange(start, days).map((day) => {
          const list = byDay.get(day) ?? [];
          const past = day < today;
          return (
            <section key={day} className={cx("rounded-2xl bg-surface p-3 ring-1 lg:min-h-64", day === today ? "ring-brand-500" : "ring-stone-100", past && "opacity-70")}>
              <div className="flex items-center">
                <h2 className="flex-1 font-semibold lg:text-sm">
                  {dayLabel(day, today)} <span className="font-normal text-stone-500">{shortDate(day)}</span>
                </h2>
                <IconButton aria-label={`Plan a meal for ${dayLabel(day, today)}`} className="size-8" onClick={() => setAdding(day)}><Plus className="size-4" /></IconButton>
              </div>
              {list.length > 0 && (
                <ul className="mt-2 space-y-2">
                  {list.map((m) => (
                    <li key={m.id}>
                      <button className="flex w-full items-center gap-3 text-left lg:flex-col lg:items-stretch lg:gap-1.5" onClick={() => setEditing(m)}>
                        {m.recipeId ? <Photo id={m.coverPhotoId} thumb className="size-12 shrink-0 rounded-xl lg:aspect-[4/3] lg:size-auto lg:w-full" /> : (
                          <div className="flex size-12 shrink-0 items-center justify-center rounded-xl bg-stone-100 text-stone-400 lg:aspect-[4/3] lg:size-auto lg:w-full"><CalendarDays className="size-5" /></div>
                        )}
                        <div className="min-w-0 flex-1">
                          <div className={cx("truncate font-medium lg:line-clamp-2 lg:text-sm lg:whitespace-normal", m.done && "text-stone-400 line-through")}>{m.title}</div>
                          <div className="flex flex-wrap items-center gap-1 text-xs text-stone-500">
                            {m.slot !== "dinner" && <span>{slotLabels[m.slot]} ·</span>}
                            {m.stockItemId && <span className="inline-flex items-center gap-0.5 text-sky-700"><Snowflake className="size-3" /> freezer ·</span>}
                            {m.servings && <span>{m.servings} {m.stockItemId ? "portions" : "servings"}</span>}
                            {m.note && <span className="truncate">· {m.note}</span>}
                          </div>
                        </div>
                        {m.done && <Check className="size-5 text-brand-600" />}
                      </button>
                    </li>
                  ))}
                </ul>
              )}
            </section>
          );
        })}
        </div>
        )}
      </div>
      <AddMealSheet open={!!adding} date={adding ?? undefined} onClose={() => setAdding(null)} />
      <MealSheet meal={editing} onClose={() => setEditing(null)} />
      <AddToListSheet
        open={shopping}
        onClose={() => setShopping(false)}
        title={`Shopping for ${shortDate(shopFrom)} – ${shortDate(end)}`}
        lines={lines}
        loading={needed.isPending}
      />
    </>
  );
}
