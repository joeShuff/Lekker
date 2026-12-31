import { t } from "@lingui/core/macro";
import { Trans } from "@lingui/react/macro";
import { useEffect, useState } from "react";
import { PackageOpen } from "lucide-react";
import { useCheckAnswer } from "../api/shopping";
import type { ShoppingItem, UnitSystem } from "../api/types";
import { formatQuantity } from "../lib/units";
import { ErrorText } from "./ui";

const UNDO_MS = 8_000;

/**
 * Bulk stored ingredients that recipes put on the list. Someone looks in the cupboard before
 * the shop: what's needed joins the list below, and what's already there comes off.
 */
export function CheckIfNeeded({ listId, items, system, onEdit }: {
  listId: number;
  items: ShoppingItem[];
  system: UnitSystem;
  onEdit: (item: ShoppingItem) => void;
}) {
  const { answer, undo } = useCheckAnswer(listId);
  const [last, setLast] = useState<{ item: ShoppingItem; needed: boolean } | null>(null);

  useEffect(() => {
    if (!last) return;
    const timer = setTimeout(() => setLast(null), UNDO_MS);
    return () => clearTimeout(timer);
  }, [last]);

  const decide = (item: ShoppingItem, needed: boolean) => {
    answer.mutate({ item, needed }, { onError: () => setLast(null) });
    setLast({ item, needed });
  };

  const error = answer.error ?? undo.error;
  if (!items.length && !last && !error) return null;
  return (
    <section aria-labelledby="check-if-needed" className="overflow-hidden rounded-2xl bg-saffron/10 ring-1 ring-saffron/50">
      <div className="flex items-start gap-3 px-4 pt-3 pb-2">
        <PackageOpen className="mt-0.5 size-5 shrink-0 text-saffron" />
        <div>
          <h2 id="check-if-needed" className="font-semibold"><Trans>Check if needed</Trans>{items.length > 0 && ` (${items.length})`}</h2>
          <p className="text-xs text-stone-600">
            {items.length ? t`You store these in bulk. See if there's enough before you go.` : t`All checked. You're ready to shop.`}
          </p>
        </div>
      </div>
      <ErrorText error={error} />
      <ul className="divide-y divide-saffron/25">
        {items.map((item) => {
          const qty = formatQuantity(item.amount, item.unit, system);
          const detail = [item.note, item.recipeName && t`for ${item.recipeName}`, ...item.tags.map((tag) => `#${tag}`)].filter(Boolean).join(" · ");
          return (
            <li key={item.id} className="flex items-center gap-2 py-2 pr-3 pl-4">
              <button type="button" className="min-w-0 flex-1 text-left" onClick={() => onEdit(item)} aria-label={t`Details for ${item.name}`}>
                <span className="flex items-baseline gap-2">
                  <span className="truncate">{item.name}</span>
                  {qty && <span className="shrink-0 text-sm text-stone-500">{qty}</span>}
                </span>
                {detail && <span className="block truncate text-xs text-stone-500">{detail}</span>}
              </button>
              <button
                type="button"
                className="shrink-0 rounded-xl bg-surface px-3 py-2 text-sm font-medium text-stone-700 ring-1 ring-stone-200 active:bg-stone-100"
                onClick={() => decide(item, false)}
                aria-label={t`Have enough ${item.name}, take it off the list`}
              >
                <Trans>Have it</Trans>
              </button>
              <button
                type="button"
                className="shrink-0 rounded-xl bg-brand-600 px-3 py-2 text-sm font-medium text-white active:bg-brand-700 dark:active:bg-brand-500"
                onClick={() => decide(item, true)}
                aria-label={t`Need ${item.name}, add it to the shopping`}
              >
                <Trans>Need it</Trans>
              </button>
            </li>
          );
        })}
      </ul>
      {last && (
        <div role="status" className="flex items-center gap-3 border-t border-saffron/25 px-4 py-2 text-sm text-stone-600">
          <span className="min-w-0 flex-1 truncate">{last.needed ? t`${last.item.name} is on your list` : t`${last.item.name} taken off`}</span>
          <button
            type="button"
            className="shrink-0 py-1 font-semibold text-brand-700"
            onClick={() => {
              undo.mutate(last);
              setLast(null);
            }}
          >
            <Trans>Undo</Trans>
          </button>
        </div>
      )}
    </section>
  );
}
