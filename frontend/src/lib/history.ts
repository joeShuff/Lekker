import { i18n, type MessageDescriptor } from "@lingui/core";
import { msg, plural, t } from "@lingui/core/macro";
import type { HouseholdEvent, ItemChange, MealEvent, Slot, StockEvent, UnitSystem } from "../api/types";
import { joinNames, midSentence } from "./i18n";
import { byWhom, changedText, eventTime, weekdayDate } from "./itemHistory";
import { slotLabel } from "./slots";
import { quantityLabel } from "./stock";

/** An event in words: what it's about, a headline saying what and who, and lines with the rest. */
export interface EventText {
  heading: string;
  title: string;
  lines: string[];
}

const text = (heading: string, title: string, lines: (string | false | null | undefined)[]): EventText =>
  ({ heading, title, lines: lines.filter((l): l is string => !!l) });

const mealVerbs: Record<MealEvent["kind"], MessageDescriptor> = {
  added: msg`Planned`,
  changed: msg`Changed`,
  eaten: msg`Marked as eaten`,
  uneaten: msg`Marked as not eaten`,
  removed: msg`Taken off the plan`,
};

/** "Sat 26 Dec", with the slot when it isn't dinner. */
const when = (date?: string | null, slot?: Slot | null) =>
  date && [weekdayDate(date), slot && slot !== "dinner" && midSentence(slotLabel(slot))].filter(Boolean).join(", ");

const setTo = (name: string, c: ItemChange) => changedText(name, c.from, c.to);

function mealChange(c: ItemChange): string {
  const ids = (value?: string | null) => value?.split(",") ?? [];
  switch (c.field) {
    case "date": return t`From ${weekdayDate(c.from!)} to ${weekdayDate(c.to!)}`;
    case "slot": return t`From ${midSentence(slotLabel(c.from as Slot))} to ${midSentence(slotLabel(c.to as Slot))}`;
    case "title": return setTo(t`Name`, c);
    case "servings": return setTo(t`Servings`, c);
    case "note": return setTo(t`Note`, c);
    case "comment": return c.from == null ? t`Comment: ${c.to ?? ""}` : setTo(t`Comment`, c);
    case "photos": {
      const added = ids(c.to).filter((p) => !ids(c.from).includes(p)).length;
      const gone = ids(c.from).filter((p) => !ids(c.to).includes(p)).length;
      return [
        added > 0 && plural(added, { one: "# photo added", other: "# photos added" }),
        gone > 0 && plural(gone, { one: "# photo removed", other: "# photos removed" }),
      ].filter(Boolean).join(", ") || t`Photos put in another order`;
    }
    default: return t`${c.field} changed`;
  }
}

const usedText = (amount: string, place: string, out: boolean) =>
  out ? t`${amount} taken out of the ${place}` : t`${amount} put back in the ${place}`;

export function describeMeal(e: MealEvent, system: UnitSystem): EventText {
  const { via, date, slot, servings, done, changes, swappedWith, used, undoes } = e.details;
  const fields = changes.map((c) => c.field);
  const verb = e.kind === "added" && done ? t`Eaten, without planning it`
    : swappedWith.length ? t`Swapped with ${joinNames(swappedWith)}`
    : fields.length && fields.every((f) => f === "date" || f === "slot") ? t`Moved`
    : i18n._(mealVerbs[e.kind]);
  const day = when(date, slot);
  return text(e.title, byWhom(verb, e.by, via), [
    undoes && t`Undid “${i18n._(mealVerbs[undoes.kind])}” (${eventTime(undoes.at)})`,
    day && (e.kind === "removed" ? t`Was on ${day}` : t`For ${day}`),
    servings != null && e.kind === "added" && plural(servings, { one: "# serving", other: "# servings" }),
    used && usedText(quantityLabel({ quantity: used.quantity, unit: used.batch.unit }, system), midSentence(used.batch.locationName), e.kind === "eaten"),
    ...changes.map(mealChange),
  ]);
}

const stockVerbs: Record<StockEvent["kind"], (place: string) => string> = {
  added: (place) => t`Put in the ${place}`,
  used: (place) => t`Used from the ${place}`,
  moved: (place) => t`Moved to the ${place}`,
  discarded: (place) => t`Thrown out from the ${place}`,
};

export const describeStock = (e: StockEvent, system: UnitSystem): EventText =>
  text(e.name, byWhom(stockVerbs[e.kind](midSentence(e.locationName)), e.by), [quantityLabel(e, system)]);

const householdVerbs: Record<string, MessageDescriptor> = {
  recipe_added: msg`Recipe added`,
  recipe_changed: msg`Recipe edited`,
  recipe_removed: msg`Recipe deleted`,
  recipe_shared: msg`Public link made`,
  recipe_unshared: msg`Public link turned off`,
  list_added: msg`List made`,
  list_renamed: msg`List renamed`,
  list_removed: msg`List deleted`,
  list_cleared: msg`Ticked items cleared`,
  settings_changed: msg`Household settings changed`,
  imported: msg`Imported`,
};

const settings: Record<string, MessageDescriptor> = { name: msg`Name`, units: msg`Units`, ovenScale: msg`Oven temperatures`, plan: msg`Plan`, shopping: msg`Shopping`, freezer: msg`Freezer`, backups: msg`Backups`, backupsKept: msg`Backups kept` };
const settingValues: Record<string, MessageDescriptor> = {
  metric: msg`metric`, imperial: msg`UK imperial`, us: msg`US`, celsius: msg`Celsius`, fan: msg`fan oven`, fahrenheit: msg`Fahrenheit`, gas: msg`gas mark`,
  off: msg`off`, daily: msg`every night`, weekly: msg`every week`,
};
const importedCount: Record<string, (n: number) => string> = {
  recipes: (n) => plural(n, { one: "# recipe", other: "# recipes" }),
  meals: (n) => plural(n, { one: "# meal", other: "# meals" }),
  items: (n) => plural(n, { one: "# item to buy", other: "# items to buy" }),
  purchases: (n) => plural(n, { one: "# past purchase", other: "# past purchases" }),
};

const recipeParts: Record<string, MessageDescriptor> = {
  description: msg`description`, servings: msg`servings`, times: msg`times`, ingredients: msg`ingredients`, steps: msg`steps`,
  notes: msg`notes`, tags: msg`tags`, photos: msg`photos`, source: msg`source`,
};

function settingChange(c: ItemChange): string {
  const label = settings[c.field] ? i18n._(settings[c.field]) : c.field;
  const value = (v?: string | null) => (v && settingValues[v] ? i18n._(settingValues[v]) : v);
  if (c.to === "true") return t`${label} turned on`;
  if (c.to === "false") return t`${label} turned off`;
  if (c.field === "name") return setTo(label, c);
  return setTo(label, { ...c, from: value(c.from), to: value(c.to) });
}

export function describeHousehold(e: HouseholdEvent): EventText {
  const { via, changes, parts, items, imported } = e.details;
  // Who joined or left is the person who did it.
  const title = e.kind === "member_joined" ? t`Joined the household`
    : e.kind === "member_left" ? t`Left the household`
    : byWhom(e.kind === "member_removed" ? t`Removed from the household` : householdVerbs[e.kind] ? i18n._(householdVerbs[e.kind]) : t`Changed`, e.by, via);
  const partNames = joinNames(parts.map((p) => (recipeParts[p] ? i18n._(recipeParts[p]) : p)));
  return text(e.name, title, [
    ...changes.map(settingChange),
    partNames && t`Changed the ${partNames}`,
    items != null && (items > 0 || e.kind === "list_cleared") && (e.kind === "list_removed" ? plural(items, { one: "# item still to buy", other: "# items still to buy" }) : plural(items, { one: "# item", other: "# items" })),
    joinNames(Object.entries(imported).map(([kind, n]) => importedCount[kind]?.(n) ?? `${n} ${kind}`)),
  ]);
}
