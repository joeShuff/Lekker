import { i18n, type MessageDescriptor } from "@lingui/core";
import { msg, t } from "@lingui/core/macro";
import type { ItemChange, ItemEvent, UnitSystem, WantedFor } from "../api/types";
import { addDays, parseDay } from "./dates";
import { dateLocale, joinNames } from "./i18n";
import { todayIso } from "./time";
import { formatQuantity } from "./units";

const verbs: Record<ItemEvent["kind"], MessageDescriptor> = {
  added: msg`Added`,
  added_more: msg`Added again`,
  changed: msg`Changed`,
  ticked: msg`Ticked off`,
  unticked: msg`Put back on the list`,
  removed: msg`Removed`,
};

const fields: Record<string, MessageDescriptor> = { name: msg`Name`, amount: msg`Amount`, note: msg`Details`, priority: msg`Priority`, tags: msg`Tags`, aisle: msg`Aisle`, list: msg`List` };
const priorities: Record<string, MessageDescriptor> = { normal: msg`normal`, urgent: msg`urgent`, optional: msg`if seen` };

/** "Name changed from Milk to Oat milk". */
export function changedText(name: string, from: string | null | undefined, to: string | null | undefined) {
  if (from == null) return t`${name} set to ${to ?? ""}`;
  if (to == null) return t`${name} removed (was ${from})`;
  return t`${name} changed from ${from} to ${to}`;
}

/** "Sat 26 Dec" */
export const weekdayDate = (iso: string) =>
  parseDay(iso).toLocaleDateString(dateLocale(), { weekday: "short", day: "numeric", month: "short" }).replace(",", "");

/** "Added by Joe through Home Assistant" */
export const byWhom = (what: string, by?: string | null, via?: string | null) =>
  by && via ? t`${what} by ${by} through ${via}` : by ? t`${what} by ${by}` : via ? t`${what} through ${via}` : what;

/** "From the meal plan, for Chilli on Sat 26 Dec", or "For Chilli" when it was added from the recipe. */
function reason(wanted: WantedFor[]) {
  if (!wanted.length) return "";
  const names = wanted.map((w) =>
    w.date ? t`${w.name} on ${weekdayDate(w.date)}` : w.name);
  return wanted.some((w) => w.date) ? t`From the meal plan, for ${joinNames(names)}` : t`For ${joinNames(names)}`;
}

function changeText(c: ItemChange, system: UnitSystem) {
  if (c.field === "checkIfNeeded") return c.to === "true" ? t`Put back under Check if needed` : t`Checked, and it is needed`;
  const show = (value: string | null | undefined, unit: string | null | undefined) => {
    if (value == null) return null;
    if (c.field === "amount") return formatQuantity(Number(value), unit, system);
    if (c.field === "priority") return priorities[value] ? i18n._(priorities[value]) : value;
    return value;
  };
  const name = fields[c.field] ? i18n._(fields[c.field]) : c.field;
  // An item without an aisle is under Other.
  const none = c.field === "aisle" ? t`Other` : null;
  const from = show(c.from, c.fromUnit) ?? none;
  const to = show(c.to, c.toUnit) ?? none;
  return changedText(name, from, to);
}

/** An event in words: a headline saying what and who, and lines with the rest. */
export function describeEvent(e: ItemEvent, system: UnitSystem): { title: string; lines: string[] } {
  const { via, amount, unit, wantedFor, changes, shopName, undoes } = e.details;
  const title = byWhom(i18n._(verbs[e.kind]), e.by, via);
  const lines = [
    undoes && t`Undid “${i18n._(verbs[undoes.kind])}” (${eventTime(undoes.at)})`,
    amount != null && t`Amount: ${formatQuantity(amount, unit, system)}`,
    reason(wantedFor),
    shopName && t`At ${shopName}`,
    ...changes.map((c) => changeText(c, system)),
  ].filter((l): l is string => !!l);
  return { title, lines };
}

/** "Today, 10:33", "Yesterday, 18:02" or "12 Dec, 09:15". */
export function eventTime(iso: string, today = todayIso()): string {
  const at = new Date(iso);
  const day = todayIso(at);
  const time = at.toLocaleTimeString(dateLocale(), { hour: "2-digit", minute: "2-digit" });
  const label = day === today ? t`Today` : day === addDays(today, -1) ? t`Yesterday` : at.toLocaleDateString(dateLocale(), { day: "numeric", month: "short" });
  return `${label}, ${time}`;
}
