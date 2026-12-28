import { Check, Pencil, Plus, Trash2, Undo2, type LucideIcon } from "lucide-react";
import { useUnitSystem } from "../api/hooks";
import { useItemHistory } from "../api/shopping";
import type { ItemEvent, ShoppingItem } from "../api/types";
import { describeEvent } from "../lib/itemHistory";
import { HistoryRow } from "./HistoryRow";

export const itemIcons: Record<ItemEvent["kind"], LucideIcon> = { added: Plus, added_more: Plus, changed: Pencil, ticked: Check, unticked: Undo2, removed: Trash2 };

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
        {history.data.map((e) => <HistoryRow key={e.id} icon={itemIcons[e.kind]} at={e.at} {...describeEvent(e, system)} />)}
      </ol>
    </section>
  );
}
