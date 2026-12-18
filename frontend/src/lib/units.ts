import unitsJson from "../../../shared/units.json";
import type { UnitSystem } from "../api/types";

export interface UnitDef {
  code: string;
  dimension: string;
  toBase: number;
  system: "metric" | "imperial" | "us" | "spoon" | "neutral";
  singular: string;
  plural: string;
  aliases: string[];
}

export const units = unitsJson as UnitDef[];
const byCode = new Map(units.map((u) => [u.code, u]));

export function unit(code: string | null | undefined): UnitDef | undefined {
  return code ? byCode.get(code) : undefined;
}

/** Units offered in pickers, roughly most-used first. */
export const commonUnitCodes = ["g", "kg", "ml", "l", "tsp", "tbsp", "pc", "clove", "can", "pack", "pinch", "bunch", "handful", "slice", "jar", "cup", "oz", "lb", "floz", "pint"];

const ladders: Record<UnitSystem, Record<string, { code: string; below?: number }[]>> = {
  metric: {
    mass: [{ code: "g", below: 1000 }, { code: "kg" }],
    volume: [{ code: "ml", below: 1000 }, { code: "l" }],
  },
  imperial: {
    mass: [{ code: "oz", below: 16 }, { code: "lb" }],
    volume: [{ code: "floz", below: 20 }, { code: "pint" }],
  },
  us: {
    mass: [{ code: "oz", below: 16 }, { code: "lb" }],
    volume: [{ code: "usfloz", below: 8 }, { code: "cup", below: 16 }, { code: "quart" }],
  },
};

function fits(u: UnitDef, system: UnitSystem) {
  if (u.system === "neutral" || u.system === "spoon" || u.system === system) return true;
  // The US shares ounces and pounds with the UK.
  return system === "us" && u.system === "imperial" && u.dimension === "mass";
}

/** Converts an amount into the household's unit system. Spoons, counts and matching units stay as written. */
export function toSystem(amount: number, code: string | null | undefined, system: UnitSystem): { amount: number; code: string | null } {
  const u = unit(code);
  if (!u || fits(u, system)) return { amount, code: code ?? null };
  const ladder = ladders[system][u.dimension];
  if (!ladder) return { amount, code: code ?? null };
  const base = amount * u.toBase;
  for (const step of ladder) {
    const target = byCode.get(step.code)!;
    const value = base / target.toBase;
    if (step.below === undefined || value < step.below) return { amount: value, code: target.code };
  }
  return { amount, code: code ?? null };
}

const fractions: [number, string][] = [
  [1 / 8, "⅛"],
  [1 / 4, "¼"],
  [1 / 3, "⅓"],
  [1 / 2, "½"],
  [2 / 3, "⅔"],
  [3 / 4, "¾"],
];

/** Formats a number for a recipe: fractions for spoons and counts, sensible rounding for weights. */
export function formatNumber(n: number, useFractions: boolean): string {
  if (useFractions && n < 20) {
    const whole = Math.floor(n);
    const rest = n - whole;
    if (rest < 0.04) return String(whole || (n > 0 ? "" : "0")) || "0";
    if (rest > 0.96) return String(whole + 1);
    for (const [value, glyph] of fractions) {
      if (Math.abs(rest - value) < 0.04) return whole ? `${whole}${glyph}` : glyph;
    }
  }
  const digits = n >= 100 ? 0 : n >= 10 ? 1 : 2;
  return String(Number(n.toFixed(digits)));
}

/** "500 g", "2 cloves", "½ tsp", "3". Converts to the household's system and scales by `scale`. */
export function formatQuantity(
  amount: number | null | undefined,
  code: string | null | undefined,
  system: UnitSystem = "metric",
  scale = 1,
): string {
  if (amount == null) {
    return "";
  }
  const converted = toSystem(amount * scale, code, system);
  const u = unit(converted.code);
  const useFractions = !u || u.system === "neutral" || u.system === "spoon" || u.code === "cup";
  const num = formatNumber(converted.amount, useFractions);
  if (!u) return num;
  const label = converted.amount > 1 ? u.plural : u.singular;
  if (!label) return num;
  return u.system === "metric" ? `${num} ${label}`.replace(/^(\d+(?:\.\d+)?) (g|kg|mg|ml|l)$/, "$1$2") : `${num} ${label}`;
}

export function unitLabel(code: string | null | undefined, plural = true): string {
  const u = unit(code);
  if (!u) return "";
  return (plural ? u.plural : u.singular) || "pieces";
}
