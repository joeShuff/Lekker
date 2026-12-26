/** How oven temperatures are shown: for a normal oven in °C, for a fan oven in °C, or in °F. */
export type OvenScale = "celsius" | "fan" | "fahrenheit";

/** One temperature, or the ends of a range such as "180-200C" with what was written between them. */
interface Reading {
  value: number;
  high: number | null;
  between: string;
}

/** A temperature found in step text, with every way it was written: "200C (180C fan)/400F" is one temperature. */
export interface Temperature {
  index: number;
  text: string;
  /** A gas mark written in the middle of it, which has to be shown after it. */
  gas: string | null;
  /** Whether it's for an oven. The inside of a chicken or a pan of oil isn't, so those have no fan version. */
  oven: boolean;
  written: Partial<Record<OvenScale, Reading>>;
}

// Gaps have a longest length, so text full of them doesn't take forever to search.
const s = "\\s{0,3}";
const fan = `(?:fan|convection)(?:[\\s-]?(?:forced|assisted))?(?:[\\s-]oven)?`;
const gasMark = `gas(?:\\s{1,3}mark)?${s}(?:\\d/\\d|\\d{1,2}[½¼]?|[½¼])(?:${s}[-–]${s}\\d)?`;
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

interface Token {
  start: number;
  end: number;
  gas: string | null;
  value: number;
  unit: "c" | "f" | null;
  fan: boolean;
  high: number | null;
  between: string;
}

/** What a normal oven would be set to, in °C. */
const normal = (t: Token) => (t.unit === "f" ? toCelsius(t.value) : t.value) + (t.fan ? FAN : 0);

function tokens(text: string): Token[] {
  const all = [...text.matchAll(token)]
    // Not part of a longer word or number, or below zero.
    .filter((m) => !/[\p{L}\d.£$€]$|(?:^|[\s(])[-−–]$/u.test(text.slice(Math.max(0, m.index - 2), m.index)))
    .map((m): Token => {
      const { gas, before, value, unit, after } = m.groups!;
      const isFan = !!(before || after);
      const n = Number(value);
      return {
        start: m.index,
        end: m.index + m[0].length,
        gas: gas ?? null,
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
    const joins = last && !last.gas && !t.gas && t.unit && !last.fan && last.high == null && (last.unit === t.unit || last.unit == null) &&
      range.test(gap) && (last.value < t.value || (/to/i.test(gap) && !t.fan));
    if (joins) out[out.length - 1] = { ...t, start: last.start, value: last.value, high: t.value, between: gap };
    // "200/180C fan": the first number is in the second one's unit.
    else if (last && !last.gas && !last.unit && last.value >= 100 && t.unit === "c" && /^\s*\/\s*$/.test(gap)) {
      last.unit = "c";
      out.push(t);
    } else out.push(t);
  }
  return out.filter((t) => t.gas || (t.unit === "c" ? t.value >= 30 && t.value <= 350 : t.unit === "f" && t.value >= 80 && t.value <= 650));
}

const scaleOf = (t: Token): OvenScale | "fanFahrenheit" => (t.unit === "f" ? (t.fan ? "fanFahrenheit" : "fahrenheit") : t.fan ? "fan" : "celsius");

const opens = (text: string) => text.split("(").length - text.split(")").length;

/**
 * Finds the temperatures in plain text that say their scale. "180 degrees" could be either, so it's left alone.
 * `before` is what the step says before `text`, to tell an oven from a pan of oil.
 */
export function findTemperatures(text: string, before = ""): Temperature[] {
  const all = tokens(text);
  const found: Temperature[] = [];
  for (let i = 0; i < all.length; i++) {
    if (all[i].gas) continue;
    const group = [all[i]];
    let gas: string | null = null;
    let end = all[i].end;
    for (let j = i + 1, at = end, pending: string | null = null; j < all.length; j++) {
      const t = all[j];
      if (!alternative.test(text.slice(at, t.start))) break;
      at = t.end;
      if (t.gas) {
        if (pending) break;
        pending = t.gas;
        continue;
      }
      // The same temperature again has another scale and agrees with the others. Otherwise it's a different one.
      if (group.some((g) => scaleOf(g) === scaleOf(t) || Math.abs(normal(g) - normal(t)) > FAN)) break;
      group.push(t);
      gas = pending ?? gas;
      end = t.end;
      i = j;
    }
    const start = group[0].start;
    // Takes in the end of "(180C fan)", or of "(180C fan, gas 6)".
    if (opens(text.slice(start, end)) > 0) {
      const rest = text.slice(end).match(new RegExp(`^${s}(?:[,/;]?${s}(${gasMark})${s})?\\)`, "iu"));
      if (rest) {
        end += rest[0].length;
        gas = rest[1] ?? gas;
      }
    }

    const sentence = `${before.slice(-200)}${text.slice(Math.max(0, start - 200), start)}`.split(/[.!?]\s|\n/).pop()!;
    // "Heat a fan oven to 180C", or "200C/390F fan", which is one temperature for a fan oven in both units.
    if (group.length === 1 && new RegExp(`\\b${fan}\\)?\\s{1,3}(?:to|at)\\s{1,3}$`, "iu").test(sentence)) group[0].fan = true;
    for (const f of group.filter((t) => t.fan))
      for (const t of group) if (t.unit !== f.unit && Math.abs(normal(t) - (normal(f) - FAN)) <= 5) t.fan = true;

    const written: Temperature["written"] = {};
    for (const t of group) {
      const scale = scaleOf(t);
      const reading = { value: t.value, high: t.high, between: t.between };
      if (scale !== "fanFahrenheit") written[scale] = reading;
      else written.fan ??= mapReading(reading, (f) => nearest(10, toCelsius(f)));
    }
    const oven = group.some((t) => t.fan) || !!gas || followedByGas(text.slice(end)) || (normal(group[0]) >= 100 && !notAnOven(sentence, text.slice(end)));
    found.push({ index: start, text: text.slice(start, end), gas, oven, written });
  }
  return found;
}

const followedByGas = (rest: string) => new RegExp(`^[\\s/,;()-]{0,4}${gasMark}`, "iu").test(rest);

/** Whether the last thing the sentence speaks of before a temperature, or what comes right after it, is something other than an oven. */
function notAnOven(sentence: string, rest: string): boolean {
  const heated = [...sentence.matchAll(/\b(?:(oven|bak\w+|roast\w*|cook\w*|grill\w*|turn\w*|reduc\w*|lower\w*|increas\w*)|air[\s-]?fry\w*|\w*fry\w*|oil|fat|syrup|sugar|caramel|water|milk|thermometer|probe|internal\w*|inside|temperature|reach\w*)\b/gi)].pop();
  return (!!heated && !heated[1]) || /^\s*(?:in|on|inside)\s+(?:(?:an?|the|your)\s+)?(?:\w+\s+)?(?:air[\s-]?fryer|thermometer|probe|oil)\b/i.test(rest);
}

const mapReading = (r: Reading, f: (n: number) => number): Reading => ({ ...r, value: f(r.value), high: r.high == null ? null : f(r.high) });

/** What it is in a scale: as the recipe has it, or else converted and rounded the way recipes do. */
function readIn(t: Temperature, scale: OvenScale): Reading {
  const { celsius, fan, fahrenheit } = t.written;
  if (t.written[scale]) return t.written[scale];
  if (scale === "fan") return mapReading(readIn(t, "celsius"), (c) => c - FAN);
  if (scale === "celsius") return fan ? mapReading(fan, (c) => c + FAN) : mapReading(fahrenheit!, (f) => nearest(t.oven ? 10 : 1, toCelsius(f)));
  return mapReading(celsius ?? readIn(t, "celsius"), (c) => nearest(t.oven ? 25 : 1, toFahrenheit(c)));
}

/** The scale it's shown in when the page is set to `scale`: what isn't an oven has no fan version. */
export const shownScale = (t: Temperature, scale: OvenScale): OvenScale => (scale === "fan" && !t.oven ? "celsius" : scale);

/** The scale that tapping it goes to. */
export function nextScale(t: Temperature, scale: OvenScale): OvenScale {
  const scales: OvenScale[] = t.oven ? ["celsius", "fan", "fahrenheit"] : ["celsius", "fahrenheit"];
  return scales[(scales.indexOf(shownScale(t, scale)) + 1) % scales.length];
}

export const scaleNames: Record<OvenScale, string> = { celsius: "°C", fan: "°C fan", fahrenheit: "°F" };

/** "180°C", "160°C fan" or "350°F". */
export function formatTemperature(t: Temperature, scale: OvenScale): string {
  const shown = shownScale(t, scale);
  const { value, high, between } = readIn(t, shown);
  return `${value}${high != null && high !== value ? `${between}${high}` : ""}${scaleNames[shown]}`;
}
