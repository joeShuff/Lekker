import { t } from "@lingui/core/macro";
/** How oven temperatures are shown: for a normal oven in °C, for a fan oven in °C, in °F, or as a gas mark. */
export type OvenScale = "celsius" | "fan" | "fahrenheit" | "gas";

/** One temperature, or the ends of a range such as "180-200C" with what was written between them. */
interface Reading {
  value: number;
  high: number | null;
  between: string;
}

/** A temperature found in step text, with every way it was written: "200C (180C fan)/gas 6" is one temperature. */
export interface Temperature {
  index: number;
  text: string;
  /** Whether it's for an oven. The inside of a chicken or a pan of oil isn't, so those have no fan version or gas mark. */
  oven: boolean;
  written: Partial<Record<OvenScale, Reading>>;
}

// Gaps have a longest length, so text full of them doesn't take forever to search.
const s = "\\s{0,3}";
const fan = `(?:fan|convection)(?:[\\s-]?(?:forced|assisted))?(?:[\\s-]oven)?`;
/** Tells "gas 7 - 5 minutes" and "turn off the gas 5 minutes before" from gas marks. */
const time = `${s}-?${s}(?:h|m|s|hours?|hrs?|minutes?|mins?|seconds?|secs?)(?!\\p{L})`;
const mark = "(?:1/[24]|[1-9][½¼]?|[½¼])";
const gasMark = `gas(?:\\s{1,3}mark)?${s}(?<mark>${mark})(?:(?<gasBetween>${s}(?:[-–]|to)${s})(?<highMark>${mark})(?!\\d|${time}))?(?!${time})`;
const token = new RegExp(
  [
    `(?<gas>${gasMark})(?![\\p{L}\\d])`,
    `(?<before>${fan}:?${s})?(?<value>\\d{2,3})(?:${s}(?:°|º|˚|degrees?|deg))?(?:${s}(?<unit>celsius|centigrade|fahrenheit|c|f)(?!\\p{L}))?` +
      // "160C fan", "160C (fan)" or "160C in a fan oven", but in "200C fan 180C" the fan belongs to the 180.
      `(?<after>${s}\\(${fan}\\)|${s}(?:(?:in|for|with|if\\s{1,3}using)\\s{1,3}an?\\s{1,3})?${fan}(?![\\p{L}-]|:?${s}\\d))?(?![\\p{L}\\d])`,
  ].join("|"),
  "giu",
);
/** What can stand between two ways of writing the same temperature. */
const alternative = /^(?:[\s/,;|()[\]–—-]|\bor\b){0,8}$/i;
const range = /^(?:\s*[-–—]\s*|\s+to\s+)$/i;

const toCelsius = (f: number) => ((f - 32) * 5) / 9;
const toFahrenheit = (c: number) => (c * 9) / 5 + 32;
const nearest = (step: number, n: number) => Math.round(n / step) * step;

/** How much cooler a fan oven is set. */
const FAN = 20;

/** What each gas mark is in °C, as UK recipes have it. */
const marks: [mark: number, celsius: number][] = [[0.25, 110], [0.5, 120], [1, 140], [2, 150], [3, 160], [4, 180], [5, 190], [6, 200], [7, 220], [8, 230], [9, 240]];

/** A mark such as 3½ is halfway between its neighbours. */
function markToCelsius(mark: number): number {
  const i = marks.findIndex(([m]) => m >= mark);
  const [m, c] = marks[i];
  if (m === mark) return c;
  const [below, cooler] = marks[i - 1];
  return cooler + ((mark - below) / (m - below)) * (c - cooler);
}

/** The nearest mark, or the lower of two: 170°C is gas mark 3. */
const celsiusToMark = (c: number) => marks.reduce((best, m) => (Math.abs(m[1] - c) < Math.abs(best[1] - c) ? m : best))[0];

/** "3½" or "1/2" as a number. */
function markIn(text: string): number {
  if (text.includes("/")) return 1 / Number(text[2]);
  const part = text.endsWith("½") ? 0.5 : text.endsWith("¼") ? 0.25 : 0;
  return Number(text.replace(/[½¼]/, "")) + part;
}

const formatMark = (n: number) => `${Math.floor(n) || ""}${{ 0.5: "½", 0.25: "¼" }[n % 1] ?? ""}`;

interface Token {
  start: number;
  end: number;
  value: number;
  unit: "c" | "f" | "gas" | null;
  fan: boolean;
  high: number | null;
  between: string;
}

/** What a normal oven would be set to, in °C. */
const normal = (t: Token) => (t.unit === "gas" ? markToCelsius(t.value) : t.unit === "f" ? toCelsius(t.value) : t.value) + (t.fan ? FAN : 0);

function tokens(text: string): Token[] {
  const all = [...text.matchAll(token)]
    // Not part of a longer word or number, or below zero.
    .filter((m) => !/[\p{L}\d.£$€]$|(?:^|[\s(])[-−–]$/u.test(text.slice(Math.max(0, m.index - 2), m.index)))
    .map((m): Token => {
      const { gas, mark, gasBetween, highMark, before, value, unit, after } = m.groups!;
      const place = { start: m.index, end: m.index + m[0].length };
      if (gas) return { ...place, value: markIn(mark), unit: "gas", fan: false, high: highMark ? markIn(highMark) : null, between: gasBetween ?? "" };
      const isFan = !!(before || after);
      const n = Number(value);
      return {
        ...place,
        value: n,
        unit: unit ? (/^f/i.test(unit) ? "f" : "c") : isFan && n >= 100 && n <= 260 ? "c" : null,
        fan: isFan,
        high: null,
        between: "",
      };
    });
  const out: Token[] = [];
  for (const t of all) {
    const last = out[out.length - 1];
    const gap = last && text.slice(last.end, t.start);
    // A range, but not "200C - 180C fan".
    const joins = last && t.unit && t.unit !== "gas" && !last.fan && last.high == null && (last.unit === t.unit || last.unit == null) &&
      range.test(gap) && (last.value < t.value || (/to/i.test(gap) && !t.fan));
    if (joins) out[out.length - 1] = { ...t, start: last.start, value: last.value, high: t.value, between: gap };
    // "200/180C fan": the first number is in the second one's unit.
    else if (last && !last.unit && last.value >= 100 && t.unit === "c" && /^\s*\/\s*$/.test(gap)) {
      last.unit = "c";
      out.push(t);
    } else out.push(t);
  }
  return out.filter((t) => t.unit === "gas" || (t.unit === "c" ? t.value >= 30 && t.value <= 350 : t.unit === "f" && t.value >= 80 && t.value <= 650));
}

const scaleOf = (t: Token): OvenScale | "fanFahrenheit" =>
  t.unit === "gas" ? "gas" : t.unit === "f" ? (t.fan ? "fanFahrenheit" : "fahrenheit") : t.fan ? "fan" : "celsius";

const opens = (text: string) => text.split("(").length - text.split(")").length;

/**
 * Finds the temperatures in plain text that say their scale. "180 degrees" could be either, so it's left alone.
 * `before` is what the step says before `text`, to tell an oven from a pan of oil.
 */
export function findTemperatures(text: string, before = ""): Temperature[] {
  const all = tokens(text);
  const found: Temperature[] = [];
  for (let i = 0; i < all.length; i++) {
    const group = [all[i]];
    let end = all[i].end;
    for (let j = i + 1, at = end; j < all.length; j++) {
      const t = all[j];
      if (!alternative.test(text.slice(at, t.start))) break;
      at = t.end;
      // The same temperature again has another scale and agrees with the others. Otherwise it's a different one.
      if (group.some((g) => scaleOf(g) === scaleOf(t) || Math.abs(normal(g) - normal(t)) > FAN)) break;
      group.push(t);
      end = t.end;
      i = j;
    }
    const start = group[0].start;
    // Takes in the end of "(180C fan)".
    if (opens(text.slice(start, end)) > 0) end += text.slice(end).match(/^\s{0,3}\)/)?.[0].length ?? 0;

    const sentence = `${before.slice(-200)}${text.slice(Math.max(0, start - 200), start)}`.split(/[.!?]\s|\n/).pop()!;
    // "Heat a fan oven to 180C", or "200C/390F fan", which is one temperature for a fan oven in both units.
    if (group.length === 1 && group[0].unit !== "gas" && new RegExp(`\\b${fan}\\)?\\s{1,3}(?:to|at)\\s{1,3}$`, "iu").test(sentence)) group[0].fan = true;
    for (const f of group.filter((t) => t.fan))
      for (const t of group) if (t.unit !== "gas" && t.unit !== f.unit && Math.abs(normal(t) - (normal(f) - FAN)) <= 5) t.fan = true;

    const written: Temperature["written"] = {};
    for (const t of group) {
      const scale = scaleOf(t);
      const reading = { value: t.value, high: t.high, between: t.between };
      if (scale !== "fanFahrenheit") written[scale] = reading;
      else written.fan ??= mapReading(reading, (f) => nearest(10, toCelsius(f)));
    }
    const oven = group.some((t) => t.fan || t.unit === "gas") || (normal(group[0]) >= 100 && !notAnOven(sentence, text.slice(end)));
    found.push({ index: start, text: text.slice(start, end), oven, written });
  }
  return found;
}

/** Whether the last thing the sentence speaks of before a temperature, or what comes right after it, is something other than an oven. */
function notAnOven(sentence: string, rest: string): boolean {
  const heated = [...sentence.matchAll(/\b(?:(oven|bak\w+|roast\w*|cook\w*|grill\w*|turn\w*|reduc\w*|lower\w*|increas\w*)|air[\s-]?fry\w*|\w*fry\w*|oil|fat|syrup|sugar|caramel|water|milk|thermometer|probe|internal\w*|inside|temperature|reach\w*)\b/gi)].pop();
  return (!!heated && !heated[1]) || /^\s*(?:in|on|inside)\s+(?:(?:an?|the|your)\s+)?(?:\w+\s+)?(?:air[\s-]?fryer|thermometer|probe|oil)\b/i.test(rest);
}

const mapReading = (r: Reading, f: (n: number) => number): Reading => ({ ...r, value: f(r.value), high: r.high == null ? null : f(r.high) });

/** What it is in a scale: as the recipe has it, or else converted and rounded the way recipes do. */
function readIn(t: Temperature, scale: OvenScale): Reading {
  const { celsius, fan, fahrenheit, gas } = t.written;
  if (t.written[scale]) return t.written[scale];
  if (scale === "fan") return mapReading(readIn(t, "celsius"), (c) => c - FAN);
  if (scale === "gas") return mapReading(readIn(t, "celsius"), celsiusToMark);
  if (scale === "celsius") {
    if (fan) return mapReading(fan, (c) => c + FAN);
    return fahrenheit ? mapReading(fahrenheit, (f) => nearest(t.oven ? 10 : 1, toCelsius(f))) : mapReading(gas!, markToCelsius);
  }
  return mapReading(celsius ?? readIn(t, "celsius"), (c) => nearest(t.oven ? 25 : 1, toFahrenheit(c)));
}

/** The scale it's shown in when the page is set to `scale`: what isn't an oven is only in °C or °F. */
export const shownScale = (t: Temperature, scale: OvenScale): OvenScale => (t.oven || scale === "fahrenheit" ? scale : "celsius");

/** The scale that tapping it goes to. */
export function nextScale(t: Temperature, scale: OvenScale): OvenScale {
  const scales: OvenScale[] = t.oven ? ["celsius", "fan", "fahrenheit", "gas"] : ["celsius", "fahrenheit"];
  return scales[(scales.indexOf(shownScale(t, scale)) + 1) % scales.length];
}

export const scaleName = (scale: OvenScale) => ({ celsius: "°C", fan: t`°C fan`, fahrenheit: "°F", gas: t`gas mark` })[scale];

/** "180°C", "160°C fan", "350°F" or "gas mark 4". */
export function formatTemperature(temperature: Temperature, scale: OvenScale): string {
  const shown = shownScale(temperature, scale);
  const { value, high, between } = readIn(temperature, shown);
  const number = shown === "gas" ? formatMark : String;
  const amount = `${number(value)}${high != null && high !== value ? `${between}${number(high)}` : ""}`;
  return shown === "gas" ? t`gas mark ${amount}` : `${amount}${scaleName(shown)}`;
}
