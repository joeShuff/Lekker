import type { ItemChange, MealEvent, Slot, UnitSystem } from "../api/types";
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
