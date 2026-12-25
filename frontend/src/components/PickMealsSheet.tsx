import { useFeatures } from "../api/hooks";
import type { Meal } from "../api/types";
import { planEntries, type PlanEntry } from "../lib/menus";
import { dayLabel, shortDate } from "../lib/dates";
import { todayIso } from "../lib/time";
import { slotLabels } from "./MealSheets";
import { Sheet } from "./Sheet";
import { Button, ErrorText, Spinner, TickBox, cx } from "./ui";

/** The first step of shopping for the plan: leave out meals you've already bought for. */
export function PickMealsSheet({ open, onClose, title, meals, loading, error, skipped, onSkippedChange, onNext }: {
  open: boolean;
  onClose: () => void;
  title: string;
  /** The planned meals that need shopping for. */
  meals: Meal[];
  loading?: boolean;
  error?: unknown;
  /** Ids of the meals that aren't ticked. Everything else is. */
  skipped: Set<number>;
  onSkippedChange: (skipped: Set<number>) => void;
  onNext: () => void;
}) {
  const features = useFeatures();
  const today = todayIso();
  // A menu is ticked as one meal.
  const entries = planEntries(meals);
  const picked = (e: PlanEntry) => e.meals.some((m) => !skipped.has(m.id));
  const count = entries.filter(picked).length;
  const toggle = (e: PlanEntry) => {
    const next = new Set(skipped);
    for (const m of e.meals) {
      if (picked(e)) next.add(m.id);
      else next.delete(m.id);
    }
    onSkippedChange(next);
  };

  return (
    <Sheet open={open} onClose={onClose} title={title}>
      <div className="space-y-3">
        {error ? <ErrorText error={error} /> : loading ? <Spinner /> : meals.length === 0 ? (
          <p className="text-stone-500">Nothing to buy: no recipes planned{features.freezer && ", or they're all from the freezer"}.</p>
        ) : (
          <>
            <p className="text-sm text-stone-500">Untick any meals you've already bought for.</p>
            <ul className="divide-y divide-stone-100 rounded-2xl bg-surface ring-1 ring-stone-100">
              {entries.map((e) => {
                const on = picked(e);
                return (
                  <li key={e.key}>
                    <button type="button" role="checkbox" aria-checked={on} className="flex w-full items-center gap-3 px-3 py-2 text-left" onClick={() => toggle(e)}>
                      <TickBox on={on} />
                      <span className={cx("min-w-0 flex-1", !on && "text-stone-400")}>
                        <span className="block font-medium">{e.title}</span>
                        <span className="block text-xs text-stone-500">
                          {[
                            `${dayLabel(e.date, today)} ${shortDate(e.date)}`,
                            e.slot !== "dinner" && slotLabels[e.slot],
                            e.menu ? `for ${e.menu.people} · ${e.meals.length} ${e.meals.length === 1 ? "dish" : "dishes"}` : e.meals[0].servings && `${e.meals[0].servings} servings`,
                          ].filter(Boolean).join(" · ")}
                        </span>
                      </span>
                    </button>
                  </li>
                );
              })}
            </ul>
          </>
        )}
        <Button className="w-full" disabled={count === 0} onClick={onNext}>
          Next: ingredients for {count} {count === 1 ? "meal" : "meals"}
        </Button>
      </div>
    </Sheet>
  );
}
