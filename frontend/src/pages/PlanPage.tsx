import { plural, t } from "@lingui/core/macro";
import { Trans } from "@lingui/react/macro";
import { useMemo, useState } from "react";
import { CalendarDays, Check, ChevronLeft, ChevronRight, History, Leaf, MessageSquare, Plus, ShoppingCart, Snowflake, Sparkles } from "lucide-react";
import { Link } from "react-router";
import { useFeatures } from "../api/hooks";
import { useMeals, useMoveMeal, usePlannedIngredients, withRecipe } from "../api/plan";
import { useUseSoon } from "../api/useSoon";
import type { Meal } from "../api/types";
import { AddToListSheet, toListLine, type ListLine } from "../components/AddToListSheet";
import { FillWeekSheet } from "../components/FillWeekSheet";
import { AddMealSheet, MealSheet } from "../components/MealSheets";
import { UseSoon } from "../components/UseSoon";
import { PickMealsSheet } from "../components/PickMealsSheet";
import { Photo } from "../components/Photo";
import { Sheet } from "../components/Sheet";
import { Button, ErrorText, IconButton, PageHeader, Spinner, cx } from "../components/ui";
import { addDays, dayInSentence, dayLabel, dayRange, shortDate } from "../lib/dates";
import { joinNames, lowerFirst } from "../lib/useSoon";
import { midSentence } from "../lib/i18n";
import { slotLabel } from "../lib/slots";
import { useDragToDay } from "../lib/dragToDay";
import { todayIso } from "../lib/time";

const DAYS_KEY = "lekker.planDays";
const DAY_OPTIONS = [3, 5, 7, 10, 14, 21, 28];

/** How many days the plan shows, remembered on this device. Default a week. */
function planDays(): number {
  const n = Number(localStorage.getItem(DAYS_KEY));
  return DAY_OPTIONS.includes(n) ? n : 7;
}

export function PlanPage() {
  const features = useFeatures();
  const today = todayIso();
  const [start, setStart] = useState(today);
  const [days, setDays] = useState(planDays);
  const end = addDays(start, days - 1);
  const meals = useMeals(start, end);
  const [adding, setAdding] = useState<string | null>(null);
  const [editing, setEditing] = useState<Meal | null>(null);
  const [filling, setFilling] = useState(false);
  // Shopping for the plan: pick the meals, then the ingredients they need.
  const [shopping, setShopping] = useState<"meals" | "ingredients" | null>(null);
  const [skipped, setSkipped] = useState<Set<number>>(new Set());
  // Recipes to make an ingredient from, rather than buy it.
  const [making, setMaking] = useState<Set<number>>(new Set());
  // Shop for what's left of the range: from today if it's in it.
  const shopFrom = start <= today && today <= end ? today : start;
  // Only meals to cook from a recipe need shopping for: not eaten ones or ones from the freezer.
  const toShopFor = (meals.data ?? []).filter((m) => m.date >= shopFrom && m.recipeId && !m.stockItemId && !m.done);
  const pickedIds = toShopFor.filter((m) => !skipped.has(m.id)).map((m) => m.id);
  const needed = usePlannedIngredients(shopFrom, end, pickedIds, making, shopping === "ingredients");
  const shoppingTitle = t`Shopping for ${shortDate(shopFrom)} – ${shortDate(end)}`;

  const lines: ListLine[] = useMemo(
    () =>
      (needed.data ?? []).map((i) => toListLine(features.freezer ? i : { ...i, inStock: false }, t`for ${i.recipes.join(", ")}`)),
    [needed.data, features.freezer],
  );

  // What each meal uses that would otherwise be getting old.
  const useSoon = useUseSoon();
  const usesUp = (m: Meal) => (useSoon.data?.items ?? []).filter((i) => i.meal?.id === m.id).map((i) => lowerFirst(i.name));

  const byDay = new Map<string, Meal[]>();
  for (const m of meals.data ?? []) {
    if (!byDay.has(m.date)) byDay.set(m.date, []);
    byDay.get(m.date)!.push(m);
  }

  // Dragging a meal onto another day moves it. If that day already has a meal in the same
  // slot, ask whether to swap the two days' meals or have both on the new day.
  const move = useMoveMeal();
  const [clash, setClash] = useState<{ meal: Meal; date: string; others: Meal[] } | null>(null);
  const { drag, bind } = useDragToDay<Meal>((meal, date) => {
    if (date === meal.date) return;
    const others = (byDay.get(date) ?? []).filter((m) => m.slot === meal.slot);
    if (others.length) setClash({ meal, date, others });
    else move.mutate({ meal, date, swap: false });
  });
  // "Today" mid-sentence reads "today"; weekdays keep their capital.
  const moveClash = (swap: boolean) => {
    if (clash) move.mutate({ meal: clash.meal, date: clash.date, swap });
    setClash(null);
  };

  return (
    <>
      <PageHeader
        title={t`Meal plan`}
        actions={
          <>
            <Link to="/plan/history" aria-label={t`History`} className="inline-flex size-10 items-center justify-center rounded-full text-brand-700 hover:bg-brand-50">
              <History className="size-5" />
            </Link>
            {features.shopping && (
              <Button variant="secondary" onClick={() => { setSkipped(new Set()); setMaking(new Set()); setShopping("meals"); }}>
                <ShoppingCart className="size-4" /> <Trans context="button">Shop</Trans>
              </Button>
            )}
          </>
        }
      />
      <div className="space-y-3 px-4 pb-6">
        <div className="flex items-center gap-2">
          <IconButton aria-label={plural(days, { one: "Previous # day", other: "Previous # days" })} onClick={() => setStart(addDays(start, -days))}><ChevronLeft className="size-5" /></IconButton>
          <div className="flex-1 text-center font-medium">
            {shortDate(start)} – {shortDate(end)}
          </div>
          <IconButton aria-label={plural(days, { one: "Next # day", other: "Next # days" })} onClick={() => setStart(addDays(start, days))}><ChevronRight className="size-5" /></IconButton>
        </div>
        <div className="flex items-center justify-center gap-3 text-sm">
          <label className="flex items-center gap-2 text-stone-600">
            <Trans>Show</Trans>
            <select
              aria-label={t`Days to show`}
              className="rounded-xl border border-stone-200 bg-surface px-2 py-1 text-base outline-none focus:border-brand-500 focus:ring-2 focus:ring-brand-100"
              value={days}
              onChange={(e) => {
                const n = Number(e.target.value);
                setDays(n);
                localStorage.setItem(DAYS_KEY, String(n));
              }}
            >
              {DAY_OPTIONS.map((n) => <option key={n} value={n}>{plural(n, { one: "# day", other: "# days" })}</option>)}
            </select>
          </label>
          {start !== today && (
            <button className="flex items-center gap-1 text-brand-700 underline" onClick={() => setStart(today)}>
              <CalendarDays className="size-4" /> <Trans>Back to today</Trans>
            </button>
          )}
        </div>
        {(meals.data?.length ?? 0) > 0 && (
          <p className="text-center text-xs text-stone-500"><Trans>Drag a meal to another day to move it. On a phone, press and hold it first.</Trans></p>
        )}
        <UseSoon />
        {end >= today && meals.data && (
          <Button variant="secondary" className="w-full" onClick={() => setFilling(true)}>
            <Sparkles className="size-4" /> <Trans>Fill my week</Trans>
          </Button>
        )}
        <ErrorText error={meals.error} />
        <ErrorText error={move.error} />
        {meals.isPending ? <Spinner /> : (
        <div className="space-y-3 lg:grid lg:grid-cols-7 lg:gap-2 lg:space-y-0">
        {dayRange(start, days).map((day) => {
          const list = byDay.get(day) ?? [];
          const past = day < today;
          return (
            <section
              key={day}
              data-day={day}
              className={cx(
                "rounded-2xl bg-surface p-3 ring-1 transition-shadow lg:min-h-64",
                day === today ? "ring-brand-500" : "ring-stone-100",
                past && "opacity-70",
                drag?.over === day && drag.item.date !== day && "bg-brand-50 opacity-100 ring-2 ring-brand-500",
              )}
            >
              <div className="flex items-center">
                <h2 className="flex-1 font-semibold lg:text-sm">
                  {dayLabel(day, today)} <span className="font-normal text-stone-500">{shortDate(day)}</span>
                </h2>
                <IconButton aria-label={t`Plan a meal for ${dayLabel(day, today)}`} className="size-8" onClick={() => setAdding(day)}><Plus className="size-4" /></IconButton>
              </div>
              {list.length > 0 && (
                <ul className="mt-2 space-y-2">
                  {list.map((m) => (
                    <li key={m.id} className={cx(drag?.item.id === m.id && "opacity-30")}>
                      <button
                        className="flex w-full select-none items-center gap-3 text-left [-webkit-touch-callout:none] [&_img]:pointer-events-none lg:flex-col lg:items-stretch lg:gap-1.5"
                        onClick={() => setEditing(m)}
                        {...bind(m)}
                      >
                        <MealCard meal={m} usesUp={usesUp(m)} />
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
      {drag && (
        <div
          className="pointer-events-none fixed z-50 flex rotate-2 items-center gap-3 rounded-2xl bg-surface p-2 shadow-2xl ring-2 ring-brand-500 lg:flex-col lg:items-stretch lg:gap-1.5"
          style={{ left: drag.x - drag.offsetX, top: drag.y - drag.offsetY, width: drag.width }}
        >
          <MealCard meal={drag.item} usesUp={usesUp(drag.item)} />
        </div>
      )}
      <Sheet open={!!clash} onClose={() => setClash(null)} title={t`Swap or combine?`}>
        {clash && (
          <div className="space-y-3">
            <p>
              <Trans>{dayLabel(clash.date, today)} already has {joinNames(clash.others.map((m) => m.title))} for {midSentence(slotLabel(clash.meal.slot))}.</Trans>
            </p>
            <div className="grid gap-2">
              <Button onClick={() => moveClash(true)}>
                {clash.others.length > 1 ? t`Swap: they move to ${dayInSentence(clash.meal.date, today)}` : t`Swap: ${clash.others[0].title} moves to ${dayInSentence(clash.meal.date, today)}`}
              </Button>
              <Button variant="secondary" onClick={() => moveClash(false)}><Trans>Combine: have both on {dayInSentence(clash.date, today)}</Trans></Button>
              <Button variant="ghost" onClick={() => setClash(null)}><Trans>Cancel</Trans></Button>
            </div>
          </div>
        )}
      </Sheet>
      <AddMealSheet open={!!adding} date={adding ?? undefined} onClose={() => setAdding(null)} />
      <FillWeekSheet open={filling} onClose={() => setFilling(false)} start={start} days={days} meals={meals.data ?? []} />
      {/* The latest copy, so a comment or photo added from the sheet shows straight away. */}
      <MealSheet meal={editing && (meals.data?.find((m) => m.id === editing.id) ?? editing)} onClose={() => setEditing(null)} />
      <PickMealsSheet
        open={shopping === "meals"}
        onClose={() => setShopping(null)}
        title={shoppingTitle}
        meals={toShopFor}
        loading={meals.isPending}
        error={meals.error}
        skipped={skipped}
        onSkippedChange={setSkipped}
        onNext={() => setShopping("ingredients")}
      />
      <AddToListSheet
        open={shopping === "ingredients"}
        onClose={() => setShopping(null)}
        onBack={() => setShopping("meals")}
        title={shoppingTitle}
        error={needed.error}
        lines={lines}
        loading={needed.isPending}
        updating={needed.isPlaceholderData}
        onMake={(recipeId, make) => setMaking(withRecipe(making, recipeId, make))}
      />
    </>
  );
}

/** A planned meal's picture and details, in the plan and while it's being dragged. */
function MealCard({ meal: m, usesUp }: { meal: Meal; usesUp: string[] }) {
  return (
    <>
      {m.recipeId ? <Photo id={m.coverPhotoId} thumb className="size-12 shrink-0 rounded-xl lg:aspect-[4/3] lg:size-auto lg:w-full" /> : (
        <div className="flex size-12 shrink-0 items-center justify-center rounded-xl bg-stone-100 text-stone-400 lg:aspect-[4/3] lg:size-auto lg:w-full"><CalendarDays className="size-5" /></div>
      )}
      <div className="min-w-0 flex-1">
        <div className={cx("truncate font-medium lg:line-clamp-2 lg:text-sm lg:whitespace-normal", m.done && "text-stone-400 line-through")}>{m.title}</div>
        <div className="flex flex-wrap items-center gap-1 text-xs text-stone-500">
          {m.slot !== "dinner" && <span>{slotLabel(m.slot)} ·</span>}
          {m.stockItemId && <span className="inline-flex items-center gap-0.5 text-sky-700"><Snowflake className="size-3" /> <Trans>freezer ·</Trans></span>}
          {m.servings && <span>{m.stockItemId ? plural(m.servings, { one: "# portion", other: "# portions" }) : plural(m.servings, { one: "# serving", other: "# servings" })}</span>}
          {m.note && <span className="truncate">· {m.note}</span>}
          {(m.comment || m.photoIds.length > 0) && <MessageSquare aria-label={t`Has a comment or photo`} className="size-3 text-brand-600" />}
        </div>
        {usesUp.length > 0 && (
          <div className="flex items-center gap-1 text-xs text-herb dark:text-leaf"><Leaf className="size-3 shrink-0" /> <span className="truncate"><Trans>Uses the {joinNames(usesUp, 3)}</Trans></span></div>
        )}
      </div>
      {m.done && <Check className="size-5 text-brand-600" />}
    </>
  );
}
