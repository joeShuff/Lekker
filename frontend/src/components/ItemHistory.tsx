import type { ReactNode } from "react";
import { Check, Pencil, Plus, Trash2, Undo2, type LucideIcon } from "lucide-react";
import { useUnitSystem } from "../api/hooks";
import { useItemHistory } from "../api/shopping";
import type { ItemEvent, ShoppingItem, UnitSystem } from "../api/types";
import { describeEvent, eventTime } from "../lib/itemHistory";

const icons: Record<ItemEvent["kind"], LucideIcon> = { added: Plus, added_more: Plus, changed: Pencil, ticked: Check, unticked: Undo2, removed: Trash2 };

/** Who added an item and why, and everything that has happened to it since, newest first. */
export function ItemHistory({ item }: { item: ShoppingItem }) {
  const history = useItemHistory(item.id);
  const system = useUnitSystem();
  // Without signal there's still what came with the list.
  if (!history.data) {
    return item.addedBy ? <p className="text-xs text-stone-500">Added by {item.addedBy}{item.recipeName ? ` for ${item.recipeName}` : ""}</p> : null;
  }
  return (
    <section aria-labelledby="item-history">
      <h3 id="item-history" className="mb-2 text-sm font-medium text-stone-700">History</h3>
      <ol className="space-y-3">
        {history.data.map((e) => <EventRow key={e.id} event={e} system={system} />)}
      </ol>
    </section>
  );
}

/** One thing that happened to an item. Give it a heading when it isn't already clear which item it's about. */
export function EventRow({ event, system, heading, action }: { event: ItemEvent; system: UnitSystem; heading?: string; action?: ReactNode }) {
  const { title, lines } = describeEvent(event, system);
  const Icon = icons[event.kind];
  return (
    <li className="flex gap-3">
      <span className="flex size-7 shrink-0 items-center justify-center rounded-full bg-brand-50 text-brand-700"><Icon className="size-4" /></span>
      <div className="min-w-0 flex-1 text-sm">
        <p className="flex items-baseline justify-between gap-x-3">
          <span className="min-w-0 font-medium break-words">{heading ?? title}</span>
          <time dateTime={event.at} className="shrink-0 text-xs text-stone-500">{eventTime(event.at)}</time>
        </p>
        {(heading ? [title, ...lines] : lines).map((l) => <p key={l} className="break-words text-stone-500">{l}</p>)}
      </div>
      {action}
    </li>
  );
}
