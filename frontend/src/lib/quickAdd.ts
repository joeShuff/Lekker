import type { ShoppingItem, Suggestion, SuggestionVariant } from "../api/types";
import { units } from "./units";

const unitWords = new Map<string, string>();
for (const u of units) for (const w of [u.code, u.singular, u.plural, ...u.aliases]) unitWords.set(w.toLowerCase(), u.code);

/**
 * A rough, instant reading of what was typed ("2 l milk" → 2, l, milk), used only to show the item
 * before the server has parsed it properly.
 */
export function roughParse(text: string): { name: string; amount: number | null; unit: string | null } {
  const m = text.trim().match(/^(\d+(?:[.,]\d+)?)\s*(.*)$/);
  if (!m) return { name: text.trim(), amount: null, unit: null };
  const amount = parseFloat(m[1].replace(",", "."));
  const [first, ...rest] = m[2].split(/\s+/);
  const code = rest.length > 0 ? unitWords.get(first.toLowerCase()) : undefined;
  return { name: (code ? rest.join(" ") : m[2]).trim(), amount, unit: code ?? null };
}

/** The same simple singular and plural forms the server treats as one item: "courgettes" ~ "courgette". */
export function nameForms(name: string): string[] {
  const n = name.trim().toLowerCase().replace(/\s+/g, " ");
  if (!n) return [];
  const i = n.lastIndexOf(" ");
  const head = i < 0 ? "" : n.slice(0, i + 1);
  const last = n.slice(i + 1);
  const forms = new Set([last]);
  if (last.length > 3 && last.endsWith("ies")) forms.add(last.slice(0, -3) + "y");
  if (last.length > 2 && last.endsWith("s") && !last.endsWith("ss")) forms.add(last.slice(0, -1));
  const esStem = last.slice(0, -2);
  if (last.length > 3 && last.endsWith("es") && ["o", "ch", "sh", "x", "ss", "z"].some((e) => esStem.endsWith(e))) forms.add(esStem);
  if (!last.endsWith("s")) {
    forms.add(last + "s");
    if (/[^aeiou]y$/.test(last)) forms.add(last.slice(0, -1) + "ies");
    if (/(o|ch|sh|x)$/.test(last)) forms.add(last + "es");
  }
  return [...forms].map((f) => head + f);
}

export const sameItemName = (a: string, b: string) => nameForms(a).includes(b.trim().toLowerCase());

type Extras = { note?: string | null; tags?: string[] };

/** Whether an item has this note and these tags. "+ 400 g" in its note is an amount the server couldn't add up, not part of the note. */
export function sameExtras(item: Extras, extras: Extras): boolean {
  const ownNote = (item.note ?? "").trim().toLowerCase().split("; ").filter((p) => !p.startsWith("+ ")).join("; ");
  const tagKey = (tags: string[] = []) => [...new Set(tags.map((t) => t.trim().toLowerCase()).filter(Boolean))].sort().join(",");
  return ownNote === (extras.note ?? "").trim().toLowerCase() && tagKey(item.tags) === tagKey(extras.tags);
}

/**
 * What's already on the list for one suggestion chip. A variant's chip has the items with its note and tags;
 * the plain chip has the rest, so whatever is on the list shows on one of them.
 */
export function alreadyOnList(items: ShoppingItem[], suggestion: Suggestion, variant?: SuggestionVariant): ShoppingItem[] {
  return items.filter((i) => {
    const same = i.ingredientId && suggestion.ingredientId ? i.ingredientId === suggestion.ingredientId : sameItemName(i.name, suggestion.name);
    if (!same) return false;
    return variant ? sameExtras(i, variant) : !suggestion.variants?.some((v) => sameExtras(i, v));
  });
}

/**
 * Suggestions that match what's being typed, best first: names that start with it, then names with a
 * word that starts with it, then names that contain it; most bought lately first within each. Any amount
 * typed in front ("2 l mi") is left out of the search and returned as `prefix`.
 */
export function matchSuggestions<T extends { name: string; score: number }>(all: T[], text: string, limit = 8): { prefix: string; matches: T[] } {
  const term = roughParse(text).name.toLowerCase();
  const prefix = text.trimStart().slice(0, text.trimStart().toLowerCase().lastIndexOf(term)).trimEnd();
  if (!term) return { prefix, matches: [] };
  const rank = (name: string) => {
    const n = name.toLowerCase();
    if (n.startsWith(term)) return 0;
    if (n.split(/[\s-]+/).some((w) => w.startsWith(term))) return 1;
    return n.includes(term) ? 2 : -1;
  };
  const matches = all
    .map((s) => ({ s, r: rank(s.name) }))
    .filter((m) => m.r >= 0)
    .sort((a, b) => a.r - b.r || b.s.score - a.s.score || a.s.name.localeCompare(b.s.name))
    .slice(0, limit)
    .map((m) => m.s);
  return { prefix, matches };
}
