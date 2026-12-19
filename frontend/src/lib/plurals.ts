/**
 * A best guess at the singular of `name`, for showing "1 egg" when an ingredient was saved as
 * "eggs" with no plural name. Only the last word changes, by the plain ies / oes / ches / shes /
 * xes / s rules; words ending in ss, us or is ("cress", "hummus", "anise") stay as they are.
 * Mirrors `singularOf` in the backend's Plurals.kt.
 */
export function singularOf(name: string): string {
  const trimmed = name.trim();
  const space = trimmed.lastIndexOf(" ");
  const head = space < 0 ? "" : trimmed.slice(0, space + 1);
  const last = trimmed.slice(space + 1);
  const lower = last.toLowerCase();
  if (lower.length <= 3 || !lower.endsWith("s")) return trimmed;
  if (["ss", "us", "is"].some((e) => lower.endsWith(e))) return trimmed;
  if (lower.endsWith("ies")) return head + last.slice(0, -3) + "y";
  if (["oes", "ches", "shes", "xes", "sses", "zes"].some((e) => lower.endsWith(e))) return head + last.slice(0, -2);
  return head + last.slice(0, -1);
}
