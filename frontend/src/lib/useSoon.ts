import { i18n } from "@lingui/core";
import { plural, t } from "@lingui/core/macro";
import type { UseSoonItem } from "../api/types";
import { addDays, shortDate, weekday } from "./dates";
import { joinNames as joinAll } from "./i18n";
import { todayIso } from "./time";

export const upperFirst = (s: string) => s.charAt(0).toUpperCase() + s.slice(1);
/** For mid-sentence: "Broccoli" becomes "broccoli", but foods named after a place keep their capital, as do all of them in German. */
export const lowerFirst = (s: string) => (i18n.locale === "de" || /^(Brussels|Greek|Parma|Savoy|Danish|Italian|French|Swiss|Quorn)\b/.test(s) ? s : s.charAt(0).toLowerCase() + s.slice(1));

/** "eggs", "eggs and ham", "eggs, ham and 3 more". */
export function joinNames(names: string[], max = names.length): string {
  const more = names.length - max + 1;
  return joinAll(names.length > max ? [...names.slice(0, max - 1), t`${more} more`] : names);
}

/** "today", "yesterday", "Saturday", or "8 Dec" from a week ago, when the weekday alone would be unclear. */
function pastDay(iso: string, today: string): string {
  if (iso >= today) return t`today`;
  if (iso === addDays(today, -1)) return t`yesterday`;
  return iso > addDays(today, -7) ? weekday(iso) : shortDate(iso);
}

/** Why something is on the list: "Bought Saturday, keeps about 5 days". */
export function whyText(item: UseSoonItem, today = todayIso()): string {
  const from = pastDay(item.since, today);
  const days = plural(item.keepDays, { one: "about # day", other: "about # days" });
  if (item.source === "shopping") return t`Bought ${from}, keeps ${days}`;
  return item.recipeId ? t`In the fridge since ${from}, leftovers keep ${days}` : t`In the fridge since ${from}, keeps ${days}`;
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
      item.bestBy < today ? t`Check it first`
      : item.bestBy === today ? t`Today`
      : item.bestBy === addDays(today, 1) ? t`By tomorrow`
      : t`By ${weekday(item.bestBy)}`;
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
    return [past.length && t`Check the ${list(past)}.`, now.length && t`Eat the ${list(now)} today.`].filter(Boolean).join(" ");
  }
  const [next] = groupByDay(items, today);
  if (!next) return "";
  const { bestBy } = next.items[0];
  return bestBy === addDays(today, 1) ? t`Eat the ${list(next.items)} by tomorrow.` : t`Eat the ${list(next.items)} by ${weekday(bestBy)}.`;
}
