import type { RebuyItem } from "../api/types";
import { joinNames, lowerFirst } from "./useSoon";

/** A number of days as people say it: "10 days", "week", "4 weeks", "3 months". One of something has no number. */
function span(days: number): { count: number; unit: string } {
  const months = Math.round(days / 30.4);
  if (days >= 56) return { count: months, unit: "month" };
  const weeks = Math.round(days / 7);
  // The longer it is, the less a day or two matters.
  if (weeks >= 1 && Math.abs(days - weeks * 7) <= (weeks >= 3 ? 3 : 1)) return { count: weeks, unit: "week" };
  return { count: days, unit: "day" };
}

/** "every week", "every 4 weeks". */
export function everyText(days: number): string {
  const { count, unit } = span(days);
  return count === 1 ? `every ${unit}` : `every ${count} ${unit}s`;
}

/** "a week", "4 weeks". */
export function lengthText(days: number): string {
  const { count, unit } = span(days);
  return count === 1 ? `a ${unit}` : `${count} ${unit}s`;
}

/** The card's one line. */
export function rebuySummary(items: RebuyItem[]): string {
  if (items.length !== 1) return `You usually buy ${joinNames(items.map((i) => lowerFirst(i.name)), 3)} about now.`;
  const [{ name, daysSince, everyDays }] = items;
  return `It's been ${lengthText(daysSince)} since you bought ${lowerFirst(name)}, and you usually buy it ${everyText(everyDays)}.`;
}
