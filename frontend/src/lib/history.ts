import type { HouseholdEvent, ItemChange, MealEvent, Slot, StockEvent, UnitSystem } from "../api/types";
import { byWhom, eventTime, joinNames, weekdayDate } from "./itemHistory";
import { slotLabels } from "./slots";
import { quantityLabel } from "./stock";

/** An event in words: what it's about, a headline saying what and who, and lines with the rest. */
export interface EventText {
  heading: string;
  title: string;
  lines: string[];
}

const text = (heading: string, title: string, lines: (string | false | null | undefined)[]): EventText =>
  ({ heading, title, lines: lines.filter((l): l is string => !!l) });

const mealVerbs: Record<MealEvent["kind"], string> = {
  added: "Planned",
  changed: "Changed",
  eaten: "Marked as eaten",
  uneaten: "Marked as not eaten",
  removed: "Taken off the plan",
};

/** "Sat 26 Dec", with the slot when it isn't dinner. */
const when = (date?: string | null, slot?: Slot | null) =>
  date && [weekdayDate(date), slot && slot !== "dinner" && slotLabels[slot].toLowerCase()].filter(Boolean).join(", ");

const setTo = (name: string, c: ItemChange) =>
  c.from == null ? `${name} set to ${c.to}` : c.to == null ? `${name} removed (was ${c.from})` : `${name} changed from ${c.from} to ${c.to}`;

function mealChange(c: ItemChange): string {
  const ids = (value?: string | null) => value?.split(",") ?? [];
  switch (c.field) {
    case "date": return `From ${weekdayDate(c.from!)} to ${weekdayDate(c.to!)}`;
    case "slot": return `From ${slotLabels[c.from as Slot].toLowerCase()} to ${slotLabels[c.to as Slot].toLowerCase()}`;
    case "title": return setTo("Name", c);
    case "servings": return setTo("Servings", c);
    case "note": return setTo("Note", c);
    case "comment": return c.from == null ? `Comment: ${c.to}` : setTo("Comment", c);
    case "photos": {
      const added = ids(c.to).filter((p) => !ids(c.from).includes(p)).length;
      const gone = ids(c.from).filter((p) => !ids(c.to).includes(p)).length;
      const count = (n: number, what: string) => n > 0 && `${n} ${n === 1 ? "photo" : "photos"} ${what}`;
      return [count(added, "added"), count(gone, "removed")].filter(Boolean).join(", ") || "Photos put in another order";
    }
    default: return `${c.field} changed`;
  }
}

export function describeMeal(e: MealEvent, system: UnitSystem): EventText {
  const { via, date, slot, servings, done, changes, swappedWith, used, undoes } = e.details;
  const fields = changes.map((c) => c.field);
  const verb = e.kind === "added" && done ? "Eaten, without planning it"
    : swappedWith.length ? `Swapped with ${joinNames(swappedWith)}`
    : fields.length && fields.every((f) => f === "date" || f === "slot") ? "Moved"
    : mealVerbs[e.kind];
  return text(e.title, byWhom(verb, e.by, via), [
    undoes && `Undid “${mealVerbs[undoes.kind]}” (${eventTime(undoes.at)})`,
    when(date, slot) && `${e.kind === "removed" ? "Was on" : "For"} ${when(date, slot)}`,
    servings != null && e.kind === "added" && `${servings} ${servings === 1 ? "serving" : "servings"}`,
    used && `${quantityLabel({ quantity: used.quantity, unit: used.batch.unit }, system)} ${e.kind === "eaten" ? "taken out of" : "put back in"} the ${used.batch.locationName.toLowerCase()}`,
    ...changes.map(mealChange),
  ]);
}

const stockVerbs: Record<StockEvent["kind"], (place: string) => string> = {
  added: (place) => `Put in the ${place}`,
  used: (place) => `Used from the ${place}`,
  moved: (place) => `Moved to the ${place}`,
  discarded: (place) => `Thrown out from the ${place}`,
};

export const describeStock = (e: StockEvent, system: UnitSystem): EventText =>
  text(e.name, byWhom(stockVerbs[e.kind](e.locationName.toLowerCase()), e.by), [quantityLabel(e, system)]);

const householdVerbs: Record<string, string> = {
  recipe_added: "Recipe added",
  recipe_changed: "Recipe edited",
  recipe_removed: "Recipe deleted",
  recipe_shared: "Public link made",
  recipe_unshared: "Public link turned off",
  list_added: "List made",
  list_renamed: "List renamed",
  list_removed: "List deleted",
  list_cleared: "Ticked items cleared",
  settings_changed: "Household settings changed",
  imported: "Imported",
};

const settings: Record<string, string> = { name: "Name", units: "Units", ovenScale: "Oven temperatures", plan: "Plan", shopping: "Shopping", freezer: "Freezer", backups: "Backups", backupsKept: "Backups kept" };
const settingValues: Record<string, string> = {
  metric: "metric", imperial: "UK imperial", us: "US", celsius: "Celsius", fan: "fan oven", fahrenheit: "Fahrenheit", gas: "gas mark",
  off: "off", daily: "every night", weekly: "every week",
};
const kinds: Record<string, [one: string, many: string]> = {
  recipes: ["recipe", "recipes"], meals: ["meal", "meals"], items: ["item to buy", "items to buy"], purchases: ["past purchase", "past purchases"],
};

function settingChange(c: ItemChange): string {
  const label = settings[c.field] ?? c.field;
  if (c.to === "true" || c.to === "false") return `${label} turned ${c.to === "true" ? "on" : "off"}`;
  if (c.field === "name") return setTo(label, c);
  return setTo(label, { ...c, from: settingValues[c.from ?? ""] ?? c.from, to: settingValues[c.to ?? ""] ?? c.to });
}

export function describeHousehold(e: HouseholdEvent): EventText {
  const { via, changes, parts, items, imported } = e.details;
  // Who joined or left is the person who did it.
  const title = e.kind === "member_joined" ? "Joined the household"
    : e.kind === "member_left" ? "Left the household"
    : byWhom(e.kind === "member_removed" ? "Removed from the household" : householdVerbs[e.kind] ?? "Changed", e.by, via);
  const partNames = joinNames(parts);
  return text(e.name, title, [
    ...changes.map(settingChange),
    partNames && `Changed the ${partNames}`,
    items != null && (items > 0 || e.kind === "list_cleared") && `${items} ${items === 1 ? "item" : "items"}${e.kind === "list_removed" ? " still to buy" : ""}`,
    joinNames(Object.entries(imported).map(([kind, n]) => `${n} ${kinds[kind]?.[n === 1 ? 0 : 1] ?? kind}`)),
  ]);
}
