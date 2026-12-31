import { useState } from "react";
import { ChevronRight, Clock, Plus, RefreshCw } from "lucide-react";
import { useDismissRebuy, useRebuy, useShowRebuy } from "../api/rebuy";
import { useAddItem } from "../api/shopping";
import type { RebuyItem, ShoppingItem, UnitSystem } from "../api/types";
import { sameItemName } from "../lib/quickAdd";
import { everyText, lengthText, rebuySummary } from "../lib/rebuy";
import { formatQuantity } from "../lib/units";
import { lowerFirst, upperFirst } from "../lib/useSoon";
import { Sheet } from "./Sheet";
import { Button, ErrorText } from "./ui";

const onList = (item: RebuyItem, list: ShoppingItem[]) =>
  list.some((i) => (i.ingredientId && item.ingredientId ? i.ingredientId === item.ingredientId : sameItemName(i.name, item.name)));

/** A card saying what's probably due to be bought again, which opens the list to add from. Nothing shows when nothing is due. */
export function Rebuy({ listId, listItems, system }: { listId: number; listItems: ShoppingItem[]; system: UnitSystem }) {
  const rebuy = useRebuy();
  const add = useAddItem(listId);
  const dismiss = useDismissRebuy();
  const show = useShowRebuy();
  const [open, setOpen] = useState(false);
  const [chosen, setChosen] = useState<RebuyItem | null>(null);
  // The server leaves out what's on a list, but this phone knows first about what was just added.
  const items = (rebuy.data?.items ?? []).filter((i) => !onList(i, listItems));
  const hidden = rebuy.data?.hidden ?? [];
  const buy = ({ name, ingredientId, amount, unit }: RebuyItem) => add.mutate({ name, ingredientId, amount, unit });
  const answer = (item: RebuyItem, how: "snooze" | "hide") => {
    dismiss.mutate({ item, how });
    setChosen(null);
  };

  return (
    // One element, so the page's spacing between things isn't added to the sheet.
    <div className="empty:hidden">
      {items.length > 0 && (
        <button type="button" onClick={() => setOpen(true)} className="flex w-full items-center gap-3 rounded-2xl bg-herb/10 p-3 text-left ring-1 ring-herb/20 dark:bg-leaf/10 dark:ring-leaf/20">
          <span className="flex size-10 shrink-0 items-center justify-center rounded-xl bg-surface text-herb dark:text-leaf"><RefreshCw className="size-5" /></span>
          <span className="min-w-0 flex-1">
            <span className="block font-semibold">Time to buy again?</span>
            <span className="block text-sm">{rebuySummary(items)}</span>
          </span>
          <ChevronRight className="size-5 shrink-0 text-herb dark:text-leaf" />
        </button>
      )}
      <Sheet open={open} onClose={() => setOpen(false)} title="Time to buy again?">
        <div className="space-y-4">
          <p className="text-sm text-stone-500">Guessed from how often you tick things off. Tap one if you don't need it yet.</p>
          <ErrorText error={rebuy.error ?? add.error ?? dismiss.error ?? show.error} />
          {items.length === 0 ? (
            <p className="py-4 text-center text-stone-500">Nothing else is due.</p>
          ) : (
            <ul className="divide-y divide-stone-100 overflow-hidden rounded-2xl bg-surface ring-1 ring-stone-100">
              {items.map((i) => {
                const quantity = formatQuantity(i.amount, i.unit, system);
                return (
                  <li key={i.name} className="flex items-center gap-1 pr-1">
                    <button type="button" onClick={() => setChosen(i)} className="min-w-0 flex-1 py-2 pl-3 text-left">
                      <span className="flex items-baseline gap-2">
                        <span className="truncate font-medium">{upperFirst(i.name)}</span>
                        {quantity && <span className="shrink-0 text-sm text-stone-500">{quantity}</span>}
                      </span>
                      <span className="block text-xs text-stone-500">{upperFirst(everyText(i.everyDays))}, last bought {lengthText(i.daysSince)} ago</span>
                    </button>
                    <Button type="button" variant="ghost" className="shrink-0 gap-1.5 px-3" aria-label={`Add ${lowerFirst(i.name)} to the list`} onClick={() => buy(i)}>
                      <Plus className="size-4" /> Add
                    </Button>
                  </li>
                );
              })}
            </ul>
          )}
          {items.length > 1 && (
            <Button type="button" className="w-full" onClick={() => { items.forEach(buy); setOpen(false); }}>
              <Plus className="size-4" /> Add all {items.length}
            </Button>
          )}
          {hidden.length > 0 && (
            <section>
              <h3 className="mb-1.5 px-1 text-xs font-semibold tracking-wide text-stone-500 uppercase">Never suggested</h3>
              <div className="flex flex-wrap gap-2">
                {hidden.map((name) => (
                  <button key={name} type="button" onClick={() => show.mutate(name)} aria-label={`Suggest ${lowerFirst(name)} again`} className="inline-flex items-center gap-1 rounded-full bg-brand-50 px-3 py-1.5 text-sm text-brand-700 ring-1 ring-brand-100">
                    <Plus className="size-3.5" /> {upperFirst(name)}
                  </button>
                ))}
              </div>
            </section>
          )}
        </div>
        <Sheet open={!!chosen} onClose={() => setChosen(null)} title={chosen ? upperFirst(chosen.name) : ""}>
          {chosen && (
            <div className="grid gap-2">
              <p className="mb-2 text-stone-700">You usually buy this {everyText(chosen.everyDays)}, and last bought it {lengthText(chosen.daysSince)} ago.</p>
              <Button type="button" onClick={() => { buy(chosen); setChosen(null); }}><Plus className="size-4" /> Add to the list</Button>
              <Button type="button" variant="secondary" onClick={() => answer(chosen, "snooze")}><Clock className="size-4" /> Not yet, ask me in {lengthText(chosen.snoozeDays)}</Button>
              <Button type="button" variant="ghost" onClick={() => answer(chosen, "hide")}>Never suggest {lowerFirst(chosen.name)}</Button>
            </div>
          )}
        </Sheet>
      </Sheet>
    </div>
  );
}
