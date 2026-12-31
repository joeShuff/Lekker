import { useState, type FormEvent } from "react";
import { plural, t } from "@lingui/core/macro";
import { Trans } from "@lingui/react/macro";
import { Check, Plus, ShoppingBasket } from "lucide-react";
import { useCreateList, useShops } from "../api/shopping";
import type { ShoppingListSummary } from "../api/types";
import { Sheet } from "./Sheet";
import { Button, ErrorText, Field, Input, Select, cx } from "./ui";

/** Pick which shopping list to look at, or make another one, which opens as soon as it's made. */
export function ListsSheet({ open, onClose, lists, currentId, onPick }: {
  open: boolean;
  onClose: () => void;
  lists: ShoppingListSummary[];
  currentId: number;
  onPick: (id: number) => void;
}) {
  const [adding, setAdding] = useState(false);
  const close = () => {
    setAdding(false);
    onClose();
  };
  const pick = (id: number) => {
    onPick(id);
    close();
  };
  return (
    <Sheet open={open} onClose={close} title={adding ? t`New list` : t`Your lists`}>
      {adding ? <NewListForm onCreated={pick} /> : <ListPicker lists={lists} currentId={currentId} onPick={pick} onAdd={() => setAdding(true)} />}
    </Sheet>
  );
}

function ListPicker({ lists, currentId, onPick, onAdd }: { lists: ShoppingListSummary[]; currentId: number; onPick: (id: number) => void; onAdd: () => void }) {
  const shops = useShops().data;
  return (
    <div className="space-y-3">
      <ul className="divide-y divide-stone-100 overflow-hidden rounded-2xl bg-surface ring-1 ring-stone-100">
        {lists.map((l) => {
          const current = l.id === currentId;
          const shop = shops?.find((s) => s.id === l.shopId)?.name;
          return (
            <li key={l.id}>
              <button className="flex w-full items-center gap-3 px-4 py-3 text-left active:bg-stone-50" aria-current={current || undefined} onClick={() => onPick(l.id)}>
                <span className={cx("flex size-10 shrink-0 items-center justify-center rounded-full", current ? "bg-brand-600 text-white" : "bg-brand-50 text-brand-700")}>
                  <ShoppingBasket className="size-5" />
                </span>
                <span className="min-w-0 flex-1">
                  <span className="block truncate font-medium">{l.name}</span>
                  <span className="block truncate text-sm text-stone-500">
                    {[l.uncheckedCount ? plural(l.uncheckedCount, { one: "# to buy", other: "# to buy" }) : t`Nothing to buy`, shop && t`Usually ${shop}`].filter(Boolean).join(" · ")}
                  </span>
                </span>
                {current && <Check className="size-5 shrink-0 text-brand-600" />}
              </button>
            </li>
          );
        })}
      </ul>
      <button className="flex w-full items-center gap-3 rounded-2xl border border-dashed border-stone-300 px-4 py-3 text-left font-medium text-brand-700 active:bg-brand-50" onClick={onAdd}>
        <span className="flex size-10 shrink-0 items-center justify-center rounded-full bg-brand-50"><Plus className="size-5" /></span>
        <Trans>New list</Trans>
      </button>
    </div>
  );
}

function NewListForm({ onCreated }: { onCreated: (id: number) => void }) {
  const shops = useShops().data ?? [];
  const create = useCreateList();
  const [name, setName] = useState("");
  const [shopId, setShopId] = useState<number | null>(null);
  const submit = (e: FormEvent) => {
    e.preventDefault();
    create.mutate({ name: name.trim(), shopId }, { onSuccess: (list) => onCreated(list.id) });
  };
  return (
    <form className="space-y-4" onSubmit={submit}>
      <Field label={t`Name`}>
        <Input autoFocus placeholder={t`e.g. IKEA`} value={name} onChange={(e) => setName(e.target.value)} />
      </Field>
      {shops.length > 0 && (
        <Field label={t`Usual shop`}>
          <Select value={shopId ?? ""} onChange={(e) => setShopId(e.target.value ? Number(e.target.value) : null)}>
            <option value=""><Trans>No usual shop</Trans></option>
            {shops.map((s) => <option key={s.id} value={s.id}>{s.name}</option>)}
          </Select>
        </Field>
      )}
      <ErrorText error={create.error} />
      <Button type="submit" className="w-full" disabled={!name.trim()} busy={create.isPending}><Trans>Make list</Trans></Button>
    </form>
  );
}
