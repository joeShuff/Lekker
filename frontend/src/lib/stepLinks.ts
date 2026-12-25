/**
 * Ingredient links in step text, so a step's amounts scale with the recipe.
 * Mirrors backend/.../recipes/StepLinks.kt.
 *
 * Stored (from the API): {{ingredient:12}} or {{ingredient:12|100|g}}
 * Written (in the editor): {{Butter}} or {{Butter|100 g}}
 */
export type StepPart =
  | { kind: "text"; text: string }
  | { kind: "link"; ingredientId: number; amount: number | null; unit: string | null };

// Never runs past the next link, so long text stays quick.
const stored = /\{\{ingredient:(\d{1,18})(?:\|([\d.]{1,30})\|([^{}]*))?}}/g;

export function parseStep(text: string): StepPart[] {
  const parts: StepPart[] = [];
  let last = 0;
  for (const m of text.matchAll(stored)) {
    if (m.index! > last) parts.push({ kind: "text", text: text.slice(last, m.index) });
    parts.push({
      kind: "link",
      ingredientId: Number(m[1]),
      amount: m[2] != null ? Number(m[2]) : null,
      unit: m[3] ? m[3] : null,
    });
    last = m.index! + m[0].length;
  }
  if (last < text.length) parts.push({ kind: "text", text: text.slice(last) });
  return parts;
}

/** Stored links as names, for editing. A link to an ingredient no longer in the recipe keeps its id. */
export function toWritten(text: string, names: Map<number, string>): string {
  return text.replace(stored, (whole, id: string, amount?: string, unit?: string) => {
    const name = names.get(Number(id));
    if (!name) return whole;
    return amount != null ? `{{${name}|${amount}${unit ? ` ${unit}` : ""}}}` : `{{${name}}}`;
  });
}

/** Puts {{name}} into text at the cursor, with spaces either side where needed. */
export function insertLink(text: string, at: number, name: string): { text: string; cursor: number } {
  const before = text.slice(0, at);
  const after = text.slice(at);
  const token = `${before && !/\s$/.test(before) ? " " : ""}{{${name}}}${after && !/^[\s.,;:!?)]/.test(after) ? " " : ""}`;
  return { text: before + token + after, cursor: before.length + token.length };
}
