import { t } from "@lingui/core/macro";
import { dateLocale } from "./i18n";
import { todayIso } from "./time";

export function parseDay(iso: string): Date {
  const [y, m, d] = iso.split("-").map(Number);
  return new Date(y, m - 1, d);
}

export function addDays(iso: string, days: number): string {
  const d = parseDay(iso);
  d.setDate(d.getDate() + days);
  return todayIso(d);
}

/** [count] consecutive days from [start]. */
export function dayRange(start: string, count: number): string[] {
  return Array.from({ length: count }, (_, i) => addDays(start, i));
}

export function dayLabel(iso: string, today = todayIso()): string {
  if (iso === today) return t`Today`;
  if (iso === addDays(today, 1)) return t`Tomorrow`;
  if (iso === addDays(today, -1)) return t`Yesterday`;
  const day = weekday(iso);
  return day.charAt(0).toUpperCase() + day.slice(1);
}

/** The same for the middle of a sentence: "today", "tomorrow", "yesterday" or "Monday". */
export function dayInSentence(iso: string, today = todayIso()): string {
  if (iso === today) return t`today`;
  if (iso === addDays(today, 1)) return t`tomorrow`;
  if (iso === addDays(today, -1)) return t`yesterday`;
  return weekday(iso);
}

/** "Monday", or "lundi": with a capital only in languages that give days one. */
export const weekday = (iso: string) => parseDay(iso).toLocaleDateString(dateLocale(), { weekday: "long" });

export function shortDate(iso: string): string {
  return parseDay(iso).toLocaleDateString(dateLocale(), { day: "numeric", month: "short" });
}
