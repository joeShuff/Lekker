import { plural } from "@lingui/core/macro";
import { Plural, Trans } from "@lingui/react/macro";
import { useFeatures } from "../api/hooks";
import type { Meal } from "../api/types";
import { dayLabel, shortDate } from "../lib/dates";
import { todayIso } from "../lib/time";
import { slotLabel } from "../lib/slots";
import { nothingToBuy } from "./AddToListSheet";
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
  const count = meals.filter((m) => !skipped.has(m.id)).length;
  const toggle = (id: number) => {
    const next = new Set(skipped);
    if (!next.delete(id)) next.add(id);
    onSkippedChange(next);
  };

  return (
    <Sheet open={open} onClose={onClose} title={title}>
      <div className="space-y-3">
        {error ? <ErrorText error={error} /> : loading ? <Spinner /> : meals.length === 0 ? (
          <p className="text-stone-500">{nothingToBuy(features.freezer)}</p>
        ) : (
          <>
            <p className="text-sm text-stone-500"><Trans>Untick any meals you've already bought for.</Trans></p>
            <ul className="divide-y divide-stone-100 rounded-2xl bg-surface ring-1 ring-stone-100">
              {meals.map((m) => {
                const on = !skipped.has(m.id);
                return (
                  <li key={m.id}>
                    <button type="button" role="checkbox" aria-checked={on} className="flex w-full items-center gap-3 px-3 py-2 text-left" onClick={() => toggle(m.id)}>
                      <TickBox on={on} />
                      <span className={cx("min-w-0 flex-1", !on && "text-stone-400")}>
                        <span className="block font-medium">{m.title}</span>
                        <span className="block text-xs text-stone-500">
                          {[`${dayLabel(m.date, today)} ${shortDate(m.date)}`, m.slot !== "dinner" && slotLabel(m.slot), m.servings && plural(m.servings, { one: "# serving", other: "# servings" })].filter(Boolean).join(" · ")}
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
          <Plural value={count} one="Next: ingredients for # meal" other="Next: ingredients for # meals" />
        </Button>
      </div>
    </Sheet>
  );
}
