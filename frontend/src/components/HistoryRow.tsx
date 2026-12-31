import { t } from "@lingui/core/macro";
import { Trans } from "@lingui/react/macro";
import { useMemo } from "react";
import {
  BookOpen, CalendarPlus, Check, Download, History, Link2, ListChecks, Pencil, Settings, Snowflake, Trash2, Undo2, UserMinus, UserPlus, type LucideIcon,
} from "lucide-react";
import { useUnitSystem } from "../api/hooks";
import { useMealHistory, useUndoMealEvent } from "../api/plan";
import { useShoppingLists, useUndoEvent } from "../api/shopping";
import type { HistoryEntry, Meal, MealEvent } from "../api/types";
import { describeHousehold, describeMeal, describeStock, type EventText } from "../lib/history";
import { describeEvent, eventTime } from "../lib/itemHistory";
import { itemIcons } from "./ItemHistory";
import { Card, Empty, ErrorText, Spinner } from "./ui";

interface RowProps extends Omit<EventText, "heading"> {
  icon: LucideIcon;
  at: string;
  /** Needed when it isn't already clear what it's about. */
  heading?: string;
  onUndo?: () => void;
  undoing?: boolean;
}

/** One thing that happened: what, who, when and the details. */
export function HistoryRow({ icon: Icon, at, heading, title, lines, onUndo, undoing }: RowProps) {
  return (
    <li className="flex gap-3">
      <span className="flex size-7 shrink-0 items-center justify-center rounded-full bg-brand-50 text-brand-700"><Icon className="size-4" /></span>
      <div className="min-w-0 flex-1 text-sm">
        <p className="flex items-baseline justify-between gap-x-3">
          <span className="min-w-0 font-medium break-words">{heading ?? title}</span>
          <time dateTime={at} className="shrink-0 text-xs text-stone-500">{eventTime(at)}</time>
        </p>
        {(heading ? [title, ...lines] : lines).map((l) => <p key={l} className="break-words text-stone-500">{l}</p>)}
      </div>
      {onUndo && (
        <button
          className="min-h-10 shrink-0 self-center rounded-full px-3 text-sm font-semibold text-brand-700 hover:bg-brand-50 disabled:opacity-50"
          aria-label={heading ? t`Undo: ${heading}, ${title}` : t`Undo: ${title}`}
          disabled={undoing}
          onClick={onUndo}
        >
          <Trans>Undo</Trans>
        </button>
      )}
    </li>
  );
}

const mealIcons: Record<MealEvent["kind"], LucideIcon> = { added: CalendarPlus, changed: Pencil, eaten: Check, uneaten: Undo2, removed: Trash2 };
const householdIcons: Record<string, LucideIcon> = {
  recipe_added: BookOpen, recipe_changed: Pencil, recipe_removed: Trash2, recipe_shared: Link2, recipe_unshared: Link2,
  list_added: ListChecks, list_renamed: Pencil, list_removed: Trash2, list_cleared: ListChecks,
  member_joined: UserPlus, member_left: UserMinus, member_removed: UserMinus, settings_changed: Settings, imported: Download,
};

/** A page's worth of history, from any part of the household. Meals and list items have Undo while nothing newer would be lost. */
export function HistoryList({ entries, error, about }: { entries: HistoryEntry[] | undefined; error: unknown; about: string }) {
  const system = useUnitSystem();
  const lists = useShoppingLists();
  const undoItem = useUndoEvent();
  const undoMeal = useUndoMealEvent();
  const severalLists = (lists.data?.length ?? 0) > 1;
  const undoing = undoItem.isPending || undoMeal.isPending;

  const rows = useMemo(() => entries?.map(({ meal, item, stock, event }): (RowProps & { key: string }) | null => {
    if (meal) return { key: `meal-${meal.id}`, icon: mealIcons[meal.kind], at: meal.at, ...describeMeal(meal, system), onUndo: meal.canUndo ? () => undoMeal.mutate(meal) : undefined };
    if (item) {
      const heading = [item.name, severalLists && item.details.listName].filter(Boolean).join(" · ");
      return { key: `item-${item.id}`, icon: itemIcons[item.kind], at: item.at, heading, ...describeEvent(item, system), onUndo: item.canUndo ? () => undoItem.mutate(item) : undefined };
    }
    if (stock) return { key: `stock-${stock.id}`, icon: Snowflake, at: stock.at, ...describeStock(stock, system) };
    return event ? { key: `event-${event.id}`, icon: householdIcons[event.kind] ?? Pencil, at: event.at, ...describeHousehold(event) } : null;
  }).filter((r) => r !== null), [entries, system, severalLists, undoItem.mutate, undoMeal.mutate]);

  return (
    <>
      <ErrorText error={undoItem.error ?? undoMeal.error ?? error} />
      {!rows ? !error && <Spinner /> : rows.length === 0 ? (
        <Empty icon={<History className="size-10" />} title={t`Nothing in the last two weeks`} />
      ) : (
        <>
          <p className="px-1 text-sm text-stone-500">{about}</p>
          <Card>
            <ol className="space-y-4">
              {rows.map(({ key, ...row }) => <HistoryRow key={key} {...row} undoing={undoing} />)}
            </ol>
          </Card>
        </>
      )}
    </>
  );
}

/** Who planned a meal, and what has happened to it since, newest first. */
export function MealHistory({ meal }: { meal: Meal }) {
  const history = useMealHistory(meal.id);
  const system = useUnitSystem();
  if (!history.data?.length) return null;
  return (
    <section aria-labelledby="meal-history">
      <h3 id="meal-history" className="mb-2 text-sm font-medium text-stone-700"><Trans>History</Trans></h3>
      <ol className="space-y-3">
        {history.data.map((e) => {
          const { title, lines } = describeMeal(e, system);
          return <HistoryRow key={e.id} icon={mealIcons[e.kind]} at={e.at} title={title} lines={lines} />;
        })}
      </ol>
    </section>
  );
}
