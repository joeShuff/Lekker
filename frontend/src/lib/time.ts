import { plural, t } from "@lingui/core/macro";
import { dateLocale } from "./i18n";

export function formatMinutes(min: number | null | undefined): string {
  if (!min) return "";
  if (min < 60) return t`${min} min`;
  const h = Math.floor(min / 60);
  const m = min % 60;
  return m ? t`${h} h ${m} min` : t`${h} h`;
}

export function formatDate(iso: string, opts: Intl.DateTimeFormatOptions = { day: "numeric", month: "short" }): string {
  return new Date(iso).toLocaleDateString(dateLocale(), opts);
}

/** "today", "yesterday", "5 days ago", "3 weeks ago", "4 months ago". */
export function ago(iso: string, now = new Date()): string {
  const day = 24 * 3600_000;
  const startOf = (d: Date) => new Date(d.getFullYear(), d.getMonth(), d.getDate()).getTime();
  const days = Math.round((startOf(now) - startOf(new Date(iso))) / day);
  if (days <= 0) return t`today`;
  if (days === 1) return t`yesterday`;
  if (days < 14) return plural(days, { one: "# day ago", other: "# days ago" });
  if (days < 60) return plural(Math.round(days / 7), { one: "# week ago", other: "# weeks ago" });
  if (days < 730) return plural(Math.round(days / 30.4), { one: "# month ago", other: "# months ago" });
  return plural(Math.round(days / 365), { one: "# year ago", other: "# years ago" });
}

/** Today's date as yyyy-mm-dd in local time, for date inputs. */
export function todayIso(d = new Date()): string {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, "0")}-${String(d.getDate()).padStart(2, "0")}`;
}
