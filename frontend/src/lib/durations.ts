import { t } from "@lingui/core/macro";
import { formatMinutes } from "./time";

/** A length of time found in step text. `high` is set for a range such as "10 to 15 minutes". */
export interface Duration {
  index: number;
  text: string;
  /** Seconds. */
  low: number;
  high: number | null;
}

const words: Record<string, number> = {
  one: 1, two: 2, three: 3, four: 4, five: 5, six: 6, seven: 7, eight: 8, nine: 9, ten: 10,
};
const fractions: Record<string, number> = { "½": 1 / 2, "¼": 1 / 4, "¾": 3 / 4, "⅓": 1 / 3, "⅔": 2 / 3 };

// Gaps and numbers have a longest length, so text full of either doesn't take forever to search.
const number = `(?:\\d{1,6}[\\s-]{1,3}\\d/\\d|\\d/\\d|\\d{1,6}\\s{0,3}[½¼¾⅓⅔]|[½¼¾⅓⅔]|\\d{1,6}(?:[.,]\\d{1,6})?(?:\\s{1,3}and\\s{1,3}a\\s{1,3}half)?|(?:${Object.keys(words).join("|")})(?:\\s{1,3}and\\s{1,3}a\\s{1,3}half)?)`;
const hours = "(?:hours?|hrs?|h)";
const minutes = "(?:minutes?|mins?|m)";
const seconds = "(?:seconds?|secs?|s)";
/** The end of a unit: not halfway through a word, and not an area such as m². */
const end = "(?![\\p{L}²³])";
const of = (unit: string) => `${number}\\s{0,3}-?\\s{0,3}${unit}${end}`;
const join = "(?:\\s{0,3},\\s{0,3}|\\s{1,3}and\\s{1,3}|\\s{0,3})";

/** One time: "20 mins", "1 hour 15 minutes", "1h30", "half an hour", "an hour and a half". */
const single = `(?:${[
  `\\d{1,6}h\\d{2}(?!\\d)${end}`,
  `half\\s{1,3}an?\\s{1,3}(?:hour|minute)${end}`,
  `an?\\s{1,3}(?:hour|minute)${end}(?:\\s{1,3}and\\s{1,3}a\\s{1,3}half${end})?`,
  `${of(hours)}(?:${join}${of(minutes)})?(?:${join}${of(seconds)})?`,
  `${of(minutes)}(?:${join}${of(seconds)})?`,
  of(seconds),
].join("|")})`;

const separator = "(?:\\s{0,3}[-–—]\\s{0,3}|\\s{1,3}(?:to|or)\\s{1,3})";
const pattern = new RegExp(
  [
    `(?<from>${single})${separator}(?<to>${single})`, // 45 minutes to 1 hour
    // 10-15 minutes, but not "1-1/2 hours", which is one and a half.
    `(?!\\d{1,6}-\\d/\\d\\s{0,3}-?\\s{0,3}(?:${hours}|${minutes}|${seconds})${end})(?<low>${number})${separator}(?<high>${number}\\s{0,3}-?\\s{0,3}(?<unit>${hours}|${minutes}|${seconds})${end})`,
    `(?<only>${single})`,
  ].join("|"),
  "giu",
);

/** Finds the times in plain text. Temperatures, sizes and amounts have other units, so they never match. */
export function findDurations(text: string): Duration[] {
  const found: Duration[] = [];
  pattern.lastIndex = 0;
  for (let m = pattern.exec(text); m; m = pattern.exec(text)) {
    const { from, to, low, high, unit, only } = m.groups!;
    // Part of a longer word or number, such as "x10 m" or "£1.50".
    if (/[\p{L}\d.,/°£$€]$/u.test(text.slice(Math.max(0, m.index - 2), m.index))) {
      pattern.lastIndex = m.index + 1;
      continue;
    }
    let match = m[0];
    let index = m.index;
    let a = only ? secondsIn(only) : from ? secondsIn(from) : numberIn(low) * unitSeconds(unit);
    let b = only ? null : secondsIn(to ?? high);
    if (b != null && a >= b) {
      // Not a range after all: "gas 7 - 5 minutes" is just 5 minutes, "5 minutes or 1 minute" is two times.
      if (from) match = from;
      else {
        match = high;
        index += m[0].length - high.length;
        a = b;
      }
      b = null;
      pattern.lastIndex = index + match.length;
    }
    if (a > 0) found.push({ index, text: match, low: Math.round(a), high: b == null ? null : Math.round(b) });
  }
  return found;
}

function numberIn(text: string): number {
  const t = text.toLowerCase().trim();
  const half = /and\s+a\s+half$/.test(t) ? 0.5 : 0;
  const m = t.match(/^(?:(\d+)[\s-]+)?(\d)\/(\d)$/);
  if (m) return Number(m[1] ?? 0) + (Number(m[3]) ? Number(m[2]) / Number(m[3]) : 0);
  const fraction = fractions[t.slice(-1)];
  if (fraction) return Number(t.slice(0, -1).trim() || 0) + fraction;
  const first = t.split(/\s/)[0];
  return (words[first] ?? Number(first.replace(",", "."))) + half;
}

const unitSeconds = (unit: string) => (/^h/i.test(unit) ? 3600 : /^m/i.test(unit) ? 60 : 1);

const amounts = new RegExp(`(${number})\\s{0,3}-?\\s{0,3}(${hours}|${minutes}|${seconds})${end}`, "giu");

function secondsIn(text: string): number {
  const compact = text.match(/^(\d+)h(\d{2})$/i);
  if (compact) return Number(compact[1]) * 3600 + Number(compact[2]) * 60;
  const worded = text.match(/^(half\s+)?an?\s+(hour|minute)(\s+and\s+a\s+half)?$/i);
  if (worded) return unitSeconds(worded[2]) * (worded[1] ? 0.5 : worded[3] ? 1.5 : 1);
  return [...text.matchAll(amounts)].reduce((sum, m) => sum + numberIn(m[1]) * unitSeconds(m[2]), 0);
}

/** "1 h 15 min", "45 sec", "1 min 30 sec". */
export function formatSeconds(total: number): string {
  const s = total % 60;
  return [formatMinutes(Math.floor(total / 60)), s ? t`${s} sec` : ""].filter(Boolean).join(" ");
}

/** The slider step for choosing within a range. It always divides the range, so both ends can be reached. */
export function rangeStep(low: number, high: number): number {
  const span = high - low;
  const nice = [span > 3600 && 300, span > 300 && 60, span > 60 && 30, 5];
  return nice.find((s): s is number => !!s && span % s === 0) ?? 1;
}
