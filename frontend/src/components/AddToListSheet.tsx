import { useEffect, useMemo, useState } from "react";
import { Check } from "lucide-react";
import { useIngredients, useUnitSystem } from "../api/hooks";
import { useAddItems, useShoppingLists } from "../api/shopping";
import type { ShoppingItemInput } from "../api/types";
import { formatQuantity } from "../lib/units";
import { Sheet } from "./Sheet";
import { Button, ErrorText, Field, Select, cx } from "./ui";

export interface ListLine {
  key: string;
  label: string;
  detail?: string;
  /** Ticked by default unless this is set: e.g. you already have some. */
  skip?: boolean;
  skipReason?: string;
  input: ShoppingItemInput;
}

/** Pick which ingredients to put on a shopping list. */
export function AddToListSheet({ open, onClose, title, lines, loading }: {
  open: boolean;
  onClose: () => void;
  title: string;
  lines: ListLine[];
  loading?: boolean;
}) {
  const lists = useShoppingLists();
  const add = useAddItems();
  const system = useUnitSystem();
  const library = useIngredients();
  const bulkStored = useMemo(() => new Set(library.data?.filter((i) => i.bulkStored).map((i) => i.id)), [library.data]);
  const [selected, setSelected] = useState<Set<string>>(new Set());
  const [listId, setListId] = useState<number | null>(null);
  const [added, setAdded] = useState<number | null>(null);

  useEffect(() => {
    if (open) {
      setSelected(new Set(lines.filter((l) => !l.skip).map((l) => l.key)));
      setAdded(null);
      add.reset();
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open, lines.length]);

  const target = listId ?? lists.data?.[0]?.id;
  const toggle = (k: string) => {
    const next = new Set(selected);
    if (next.has(k)) next.delete(k);
    else next.add(k);
    setSelected(next);
  };

  return (
    <Sheet open={open} onClose={onClose} title={title}>
      {added !== null ? (
        <div className="space-y-3 text-center">
          <p className="py-4">Added {added} {added === 1 ? "item" : "items"} to {lists.data?.find((l) => l.id === target)?.name}.</p>
          <Button className="w-full" onClick={onClose}>Done</Button>
        </div>
      ) : (
        <div className="space-y-3">
          {loading ? (
            <p className="text-stone-500">Working out what you need…</p>
          ) : lines.length === 0 ? (
            <p className="text-stone-500">Nothing to buy: no recipes planned, or they're all from the freezer.</p>
          ) : (
            <ul className="divide-y divide-stone-100 rounded-2xl bg-surface ring-1 ring-stone-100">
              {lines.map((l) => {
                const on = selected.has(l.key);
                const bulk = l.input.ingredientId != null && bulkStored.has(l.input.ingredientId) && "Bulk stored, to check first";
                return (
                  <li key={l.key}>
                    <button type="button" className="flex w-full items-center gap-3 px-3 py-2 text-left" onClick={() => toggle(l.key)}>
                      <span className={cx("flex size-6 shrink-0 items-center justify-center rounded-md border", on ? "border-brand-600 bg-brand-600 text-white" : "border-stone-300")}>
                        {on && <Check className="size-4" />}
                      </span>
                      <span className={cx("flex-1", !on && "text-stone-400")}>
                        <span className="font-medium">{l.label}</span>
                        {l.input.amount != null && <span className="ml-2 text-sm text-stone-500">{formatQuantity(l.input.amount, l.input.unit, system)}</span>}
                        {(l.detail || l.skipReason || bulk) && (
                          <span className="block text-xs text-stone-500">{[l.skipReason, bulk, l.detail].filter(Boolean).join(" · ")}</span>
                        )}
                      </span>
                    </button>
                  </li>
                );
              })}
            </ul>
          )}
          {(lists.data?.length ?? 0) > 1 && (
            <Field label="Add to">
              <Select value={target ?? ""} onChange={(e) => setListId(Number(e.target.value))}>
                {lists.data?.map((l) => <option key={l.id} value={l.id}>{l.name}</option>)}
              </Select>
            </Field>
          )}
          <ErrorText error={add.error} />
          <Button
            className="w-full"
            busy={add.isPending}
            disabled={!target || selected.size === 0}
            onClick={() =>
              add.mutate(
                { listId: target!, items: lines.filter((l) => selected.has(l.key)).map((l) => l.input) },
                { onSuccess: () => setAdded(selected.size) },
              )
            }
          >
            Add {selected.size} to list
          </Button>
        </div>
      )}
    </Sheet>
  );
}
