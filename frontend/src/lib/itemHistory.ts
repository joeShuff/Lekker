import type { ItemChange, ItemEvent, UnitSystem, WantedFor } from "../api/types";
import { addDays, parseDay } from "./dates";
import { todayIso } from "./time";
import { formatQuantity } from "./units";

const verbs: Record<ItemEvent["kind"], string> = {
  added: "Added",
  added_more: "Added again",
  changed: "Changed",
  ticked: "Ticked off",
  unticked: "Put back on the list",
  removed: "Removed",
};

const fields: Record<string, string> = { name: "Name", amount: "Amount", note: "Details", priority: "Priority", tags: "Tags", aisle: "Aisle", list: "List" };
const priorities: Record<string, string> = { normal: "normal", urgent: "urgent", optional: "if seen" };

export function joinNames(names: string[]) {
  return names.length < 2 ? names.join("") : `${names.slice(0, -1).join(", ")} and ${names[names.length - 1]}`;
}

/** "Sat 26 Dec" */
export const weekdayDate = (iso: string) =>
  parseDay(iso).toLocaleDateString("en-GB", { weekday: "short", day: "numeric", month: "short" }).replace(",", "");

/** "Added by Joe through Home Assistant" */
export const byWhom = (what: string, by?: string | null, via?: string | null) =>
  [what, by && `by ${by}`, via && `through ${via}`].filter(Boolean).join(" ");

/** "From the meal plan, for Chilli on Sat 26 Dec", or "For Chilli" when it was added from the recipe. */
function reason(wanted: WantedFor[]) {
  if (!wanted.length) return "";
  const names = wanted.map((w) =>
    w.date ? `${w.name} on ${weekdayDate(w.date)}` : w.name);
  return `${wanted.some((w) => w.date) ? "From the meal plan, for" : "For"} ${joinNames(names)}`;
}

function changeText(c: ItemChange, system: UnitSystem) {
  if (c.field === "checkIfNeeded") return c.to === "true" ? "Put back under Check if needed" : "Checked, and it is needed";
  const show = (value: string | null | undefined, unit: string | null | undefined) => {
    if (value == null) return null;
    if (c.field === "amount") return formatQuantity(Number(value), unit, system);
    if (c.field === "priority") return priorities[value] ?? value;
    return value;
  };
  const name = fields[c.field] ?? c.field;
  // An item without an aisle is under Other.
  const none = c.field === "aisle" ? "Other" : null;
  const from = show(c.from, c.fromUnit) ?? none;
  const to = show(c.to, c.toUnit) ?? none;
  if (from == null) return `${name} set to ${to}`;
  if (to == null) return `${name} removed (was ${from})`;
  return `${name} changed from ${from} to ${to}`;
}

/** An event in words: a headline saying what and who, and lines with the rest. */
export function describeEvent(e: ItemEvent, system: UnitSystem): { title: string; lines: string[] } {
  const { via, amount, unit, wantedFor, changes, shopName, undoes } = e.details;
  const title = byWhom(verbs[e.kind], e.by, via);
  const lines = [
    undoes && `Undid “${verbs[undoes.kind]}” (${eventTime(undoes.at)})`,
    amount != null && `Amount: ${formatQuantity(amount, unit, system)}`,
    reason(wantedFor),
    shopName && `At ${shopName}`,
    ...changes.map((c) => changeText(c, system)),
  ].filter((l): l is string => !!l);
  return { title, lines };
}

/** "Today, 10:33", "Yesterday, 18:02" or "12 Dec, 09:15". */
export function eventTime(iso: string, today = todayIso()): string {
  const at = new Date(iso);
  const day = todayIso(at);
  const time = at.toLocaleTimeString("en-GB", { hour: "2-digit", minute: "2-digit" });
  const label = day === today ? "Today" : day === addDays(today, -1) ? "Yesterday" : at.toLocaleDateString("en-GB", { day: "numeric", month: "short" });
  return `${label}, ${time}`;
}
