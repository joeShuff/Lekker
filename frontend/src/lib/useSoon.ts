import type { UseSoonItem } from "../api/types";
import { addDays, parseDay, shortDate } from "./dates";
import { todayIso } from "./time";

export const upperFirst = (s: string) => s.charAt(0).toUpperCase() + s.slice(1);
/** For mid-sentence: "Broccoli" becomes "broccoli", but foods named after a place keep their capital. */
export const lowerFirst = (s: string) => (/^(Brussels|Greek|Parma|Savoy|Danish|Italian|French|Swiss|Quorn)\b/.test(s) ? s : s.charAt(0).toLowerCase() + s.slice(1));

/** "eggs", "eggs and ham", "eggs, ham and 3 more". */
export function joinNames(names: string[], max = names.length): string {
  const shown = names.length > max ? [...names.slice(0, max - 1), `${names.length - max + 1} more`] : names;
  return shown.length < 2 ? (shown[0] ?? "") : `${shown.slice(0, -1).join(", ")} and ${shown[shown.length - 1]}`;
}

const weekday = (iso: string) => parseDay(iso).toLocaleDateString("en-GB", { weekday: "long" });

/** "today", "yesterday", "Saturday", or "8 Dec" from a week ago, when the weekday alone would be unclear. */
function pastDay(iso: string, today: string): string {
  if (iso >= today) return "today";
  if (iso === addDays(today, -1)) return "yesterday";
  return iso > addDays(today, -7) ? weekday(iso) : shortDate(iso);
}

/** Why something is on the list: "Bought Saturday, keeps about 5 days". */
export function whyText(item: UseSoonItem, today = todayIso()): string {
  const from = pastDay(item.since, today);
  const days = `about ${item.keepDays} ${item.keepDays === 1 ? "day" : "days"}`;
  if (item.source === "shopping") return `Bought ${from}, keeps ${days}`;
  return `In the fridge since ${from}, ${item.recipeId ? "leftovers keep" : "keeps"} ${days}`;
}

export interface UseSoonGroup {
  title: string;
  items: UseSoonItem[];
}

/** What still needs eating, by when: past its guess, today, then day by day. */
export function groupByDay(items: UseSoonItem[], today = todayIso()): UseSoonGroup[] {
  const groups = new Map<string, UseSoonItem[]>();
  for (const item of items) {
    const title =
      item.bestBy < today ? "Check it first"
      : item.bestBy === today ? "Today"
      : item.bestBy === addDays(today, 1) ? "By tomorrow"
      : `By ${weekday(item.bestBy)}`;
    groups.set(title, [...(groups.get(title) ?? []), item]);
  }
  return [...groups].map(([title, items]) => ({ title, items }));
}

/** The card's one line, about whatever is most pressing: "Check the quiche. Eat the broccoli today." */
export function summary(items: UseSoonItem[], today = todayIso()): string {
  const list = (group: UseSoonItem[]) => joinNames(group.map((i) => lowerFirst(i.name)), 3);
  const past = items.filter((i) => i.bestBy < today);
  const now = items.filter((i) => i.bestBy === today);
  if (past.length || now.length) {
    return [past.length && `Check the ${list(past)}.`, now.length && `Eat the ${list(now)} today.`].filter(Boolean).join(" ");
  }
  const [next] = groupByDay(items, today);
  return next ? `Eat the ${list(next.items)} ${lowerFirst(next.title)}.` : "";
}
