import { t } from "@lingui/core/macro";
import { Trans } from "@lingui/react/macro";
import { useEffect, useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { api } from "../api/client";
import { useCategories } from "../api/hooks";
import { useShoppingLists } from "../api/shopping";
import type { Priority, ShoppingItem } from "../api/types";
import { ItemHistory } from "./ItemHistory";
import { Sheet } from "./Sheet";
import { UnitSelect } from "./UnitSelect";
import { Button, ErrorText, Field, Input, Select, cx } from "./ui";

export function ShoppingItemSheet({ item, onClose }: { item: ShoppingItem | null; onClose: () => void }) {
  return (
    <Sheet open={!!item} onClose={onClose} title={item?.name ?? ""}>
      {item && (
        <div className="space-y-5">
          <ItemForm key={item.id} item={item} onClose={onClose} />
          <ItemHistory item={item} />
        </div>
      )}
    </Sheet>
  );
}

function ItemForm({ item, onClose }: { item: ShoppingItem; onClose: () => void }) {
  const categories = useCategories();
  const lists = useShoppingLists();
  const qc = useQueryClient();
  const [name, setName] = useState(item.name);
  const [amount, setAmount] = useState(item.amount?.toString() ?? "");
  const [unit, setUnit] = useState(item.unit ?? null);
  const [note, setNote] = useState(item.note ?? "");
  const [priority, setPriority] = useState<Priority>(item.priority);
  const [tags, setTags] = useState(item.tags.join(", "));
  const [categoryId, setCategoryId] = useState<number | null>(item.categoryId ?? null);
  const [listId, setListId] = useState(item.listId);
  useEffect(() => setName(item.name), [item.name]);

  const done = () => {
    qc.invalidateQueries({ queryKey: ["shopping"] });
    onClose();
  };
  const save = useMutation({
    mutationFn: () => {
      const n = parseFloat(amount.replace(",", "."));
      return api.patch<ShoppingItem>(`/api/shopping-items/${item.id}`, {
        name,
        amount: Number.isFinite(n) ? n : null,
        clearAmount: !Number.isFinite(n),
        unit,
        note,
        priority,
        tags: tags.split(",").map((t) => t.trim()).filter(Boolean),
        categoryId,
        clearCategory: categoryId === null,
        listId,
      });
    },
    onSuccess: done,
  });
  const remove = useMutation({ mutationFn: () => api.delete(`/api/shopping-items/${item.id}`), onSuccess: done });

  return (
    <form className="space-y-3" onSubmit={(e) => { e.preventDefault(); save.mutate(); }}>
      <Field label={t`Item`}>
        <Input value={name} onChange={(e) => setName(e.target.value)} required />
      </Field>
      <div className="flex gap-2">
        <Field label={t`Amount`}>
          <Input className="w-24" inputMode="decimal" value={amount} onChange={(e) => setAmount(e.target.value)} />
        </Field>
        <Field label={t`Unit`}>
          <UnitSelect value={unit} onChange={setUnit} emptyLabel="–" />
        </Field>
      </div>
      <Field label={t`Details`} hint={t`Brand, size, variety… e.g. “the 4 pint one” or “ripe”`}>
        <Input value={note} onChange={(e) => setNote(e.target.value)} />
      </Field>
      <div>
        <span className="text-sm font-medium text-stone-700"><Trans>Priority</Trans></span>
        <div className="mt-1 grid grid-cols-3 gap-1 rounded-xl bg-stone-100 p-1">
          {(["optional", "normal", "urgent"] as Priority[]).map((p) => (
            <button
              type="button"
              key={p}
              onClick={() => setPriority(p)}
              className={cx("rounded-lg py-1.5 text-sm", priority === p ? (p === "urgent" ? "bg-red-600 text-white" : "bg-surface shadow-sm") : "text-stone-600")}
            >
              {p === "optional" ? t`If seen` : p === "normal" ? t`Normal` : t`Urgent`}
            </button>
          ))}
        </div>
      </div>
      <Field label={t`Tags`} hint={t`Comma separated, e.g. aldi, party`}>
        <Input value={tags} onChange={(e) => setTags(e.target.value)} />
      </Field>
      <div className="grid grid-cols-2 gap-2">
        <Field label={t`Aisle`}>
          <Select value={categoryId ?? ""} onChange={(e) => setCategoryId(e.target.value ? Number(e.target.value) : null)}>
            <option value=""><Trans>Other</Trans></option>
            {categories.data?.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}
          </Select>
        </Field>
        {(lists.data?.length ?? 0) > 1 && (
          <Field label={t`List`}>
            <Select value={listId} onChange={(e) => setListId(Number(e.target.value))}>
              {lists.data?.map((l) => <option key={l.id} value={l.id}>{l.name}</option>)}
            </Select>
          </Field>
        )}
      </div>
      <ErrorText error={save.error ?? remove.error} />
      <div className="flex gap-2">
        <Button type="button" variant="danger" onClick={() => remove.mutate()} busy={remove.isPending}><Trans>Remove</Trans></Button>
        <Button type="submit" className="flex-1" busy={save.isPending}><Trans>Save</Trans></Button>
      </div>
    </form>
  );
}
