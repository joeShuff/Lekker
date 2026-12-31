import { t } from "@lingui/core/macro";
import { Plural, Trans } from "@lingui/react/macro";
import { useEffect, useMemo, useState, type ReactNode } from "react";
import { useFeatures, useIngredients, useUnitSystem } from "../api/hooks";
import { useAddItems, useShoppingLists } from "../api/shopping";
import { ChefHat } from "lucide-react";
import type { MadeFrom, PlannedIngredient, ShoppingItemInput } from "../api/types";
import { formatQuantity } from "../lib/units";
import { Sheet } from "./Sheet";
import { Button, ErrorText, Field, Select, TickBox, cx } from "./ui";

export interface ListLine {
  key: string;
  label: string;
  detail?: string;
  /** Ticked by default unless this is set: e.g. you already have some. */
  skip?: boolean;
  skipReason?: string;
  /** The recipe it can be made from instead. */
  madeFrom?: MadeFrom | null;
  /** It's being made, so it isn't bought: what the recipe needs is in the list instead. */
  making?: boolean;
  input: ShoppingItemInput;
}

export function toListLine(i: PlannedIngredient, detail?: string): ListLine {
  return {
    key: `${i.ingredientId}-${i.unit ?? ""}-${i.madeFrom?.recipeId ?? ""}`,
    label: i.name,
    detail,
    skip: i.inStock || i.optional,
    skipReason: i.inStock ? t`You have some in stock` : i.optional ? t`Optional` : undefined,
    madeFrom: i.madeFrom,
    making: i.making,
    input: { ingredientId: i.ingredientId, amount: i.amount, unit: i.unit, recipeId: i.recipeIds[0], mealIds: i.mealIds },
  };
}

export const nothingToBuy = (freezer: boolean) =>
  freezer ? t`Nothing to buy: no recipes planned, or they're all from the freezer.` : t`Nothing to buy: no recipes planned.`;

/** Pick which ingredients to put on a shopping list. */
export function AddToListSheet({ open, onClose, onBack, title, lines, loading, updating, error, onMake }: {
  open: boolean;
  onClose: () => void;
  /** Shows a Back button, when there's a step before this one. */
  onBack?: () => void;
  title: string;
  lines: ListLine[];
  loading?: boolean;
  /** The lines are about to change, so they can't be added yet. */
  updating?: boolean;
  /** Why the lines couldn't be loaded. */
  error?: unknown;
  /** Called to make an ingredient from a recipe, or to go back to buying it. The lines should change to match. */
  onMake?: (recipeId: number, make: boolean) => void;
}) {
  const features = useFeatures();
  const lists = useShoppingLists();
  const add = useAddItems();
  const system = useUnitSystem();
  const library = useIngredients();
  const bulkStored = useMemo(() => new Set(library.data?.filter((i) => i.bulkStored).map((i) => i.id)), [library.data]);
  // Only what was tapped: the rest follow their lines, which change when something is made instead of bought.
  const [tapped, setTapped] = useState<Map<string, boolean>>(new Map());
  const [listId, setListId] = useState<number | null>(null);
  const [added, setAdded] = useState<number | null>(null);

  useEffect(() => {
    if (open) {
      setTapped(new Map());
      setAdded(null);
      add.reset();
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [open]);

  const target = listId ?? lists.data?.[0]?.id;
  const isOn = (l: ListLine) => !l.making && (tapped.get(l.key) ?? !l.skip);
  const toggle = (l: ListLine) => setTapped(new Map(tapped).set(l.key, !isOn(l)));
  const chosen = lines.filter(isOn);
  const listName = lists.data?.find((l) => l.id === target)?.name;

  return (
    <Sheet open={open} onClose={onClose} title={title}>
      {added !== null ? (
        <div className="space-y-3 text-center">
          <p className="py-4"><Plural value={added} one={`Added # item to ${listName}.`} other={`Added # items to ${listName}.`} /></p>
          <Button className="w-full" onClick={onClose}><Trans>Done</Trans></Button>
        </div>
      ) : (
        <div className="space-y-3">
          {error ? (
            <ErrorText error={error} />
          ) : loading ? (
            <p className="text-stone-500"><Trans>Working out what you need…</Trans></p>
          ) : lines.length === 0 ? (
            <p className="text-stone-500">{nothingToBuy(features.freezer)}</p>
          ) : (
            <ul className="divide-y divide-stone-100 rounded-2xl bg-surface ring-1 ring-stone-100">
              {lines.map((l) => {
                const on = isOn(l);
                const bulk = l.input.ingredientId != null && bulkStored.has(l.input.ingredientId) && t`Bulk stored, to check first`;
                const from = l.madeFrom;
                if (from && l.making) {
                  return (
                    <li key={l.key} className="flex items-center gap-3 bg-brand-50 px-3 py-2">
                      <ChefHat aria-hidden className="size-6 shrink-0 text-brand-700" />
                      <span className="flex-1">
                        <span className="font-medium">{l.label}</span>
                        <span className="block text-xs text-stone-600"><Trans>Making it: what it needs is in this list</Trans></span>
                      </span>
                      <MakeButton onClick={() => onMake?.(from.recipeId, false)}><Trans>Buy it instead</Trans></MakeButton>
                    </li>
                  );
                }
                return (
                  <li key={l.key} className="flex items-center">
                    <button type="button" className="flex min-w-0 flex-1 items-center gap-3 px-3 py-2 text-left" onClick={() => toggle(l)}>
                      <TickBox on={on} />
                      <span className={cx("flex-1", !on && "text-stone-400")}>
                        <span className="font-medium">{l.label}</span>
                        {l.input.amount != null && <span className="ml-2 text-sm text-stone-500">{formatQuantity(l.input.amount, l.input.unit, system)}</span>}
                        {(l.detail || l.skipReason || bulk) && (
                          <span className="block text-xs text-stone-500">{[l.skipReason, bulk, l.detail].filter(Boolean).join(" · ")}</span>
                        )}
                      </span>
                    </button>
                    {from && onMake && <span className="pr-3"><MakeButton onClick={() => onMake(from.recipeId, true)}><Trans>Make it instead</Trans></MakeButton></span>}
                  </li>
                );
              })}
            </ul>
          )}
          {(lists.data?.length ?? 0) > 1 && (
            <Field label={t`Add to`}>
              <Select value={target ?? ""} onChange={(e) => setListId(Number(e.target.value))}>
                {lists.data?.map((l) => <option key={l.id} value={l.id}>{l.name}</option>)}
              </Select>
            </Field>
          )}
          <ErrorText error={add.error} />
          <div className="flex gap-2">
            {onBack && <Button variant="secondary" onClick={onBack}><Trans>Back</Trans></Button>}
            <Button
              className="flex-1"
              busy={add.isPending}
              disabled={!target || updating || chosen.length === 0}
              onClick={() =>
                add.mutate(
                  { listId: target!, items: chosen.map((l) => l.input) },
                  { onSuccess: () => setAdded(chosen.length) },
                )
              }
            >
              <Trans>Add {chosen.length} to list</Trans>
            </Button>
          </div>
        </div>
      )}
    </Sheet>
  );
}

function MakeButton({ onClick, children }: { onClick: () => void; children: ReactNode }) {
  return (
    <button type="button" onClick={onClick} className="shrink-0 rounded-full border border-brand-100 bg-surface px-3 py-1.5 text-xs font-medium text-brand-700 hover:bg-brand-50">
      {children}
    </button>
  );
}
