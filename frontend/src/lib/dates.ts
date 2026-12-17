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

/** The Monday of the week containing [iso]. */
export function weekStart(iso: string): string {
  const d = parseDay(iso);
  const back = (d.getDay() + 6) % 7;
  return addDays(iso, -back);
}

export function weekDays(start: string): string[] {
  return Array.from({ length: 7 }, (_, i) => addDays(start, i));
}

export function dayLabel(iso: string, today = todayIso()): string {
  if (iso === today) return "Today";
  if (iso === addDays(today, 1)) return "Tomorrow";
  if (iso === addDays(today, -1)) return "Yesterday";
  return parseDay(iso).toLocaleDateString("en-GB", { weekday: "long" });
}

export function shortDate(iso: string): string {
  return parseDay(iso).toLocaleDateString("en-GB", { day: "numeric", month: "short" });
}
