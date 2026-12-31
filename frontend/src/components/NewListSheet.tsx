import { useState, type FormEvent } from "react";
import { useCreateList, useShops } from "../api/shopping";
import { Sheet } from "./Sheet";
import { Button, ErrorText, Field, Input, Select } from "./ui";

/** Makes another shopping list, and hands its id to onCreated once the lists include it. */
export function NewListSheet({ open, onClose, onCreated }: { open: boolean; onClose: () => void; onCreated: (id: number) => void }) {
  return (
    <Sheet open={open} onClose={onClose} title="New list">
      <NewListForm onCreated={onCreated} />
    </Sheet>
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
      <Field label="Name">
        <Input autoFocus placeholder="e.g. IKEA" value={name} onChange={(e) => setName(e.target.value)} />
      </Field>
      {shops.length > 0 && (
        <Field label="Usual shop">
          <Select value={shopId ?? ""} onChange={(e) => setShopId(e.target.value ? Number(e.target.value) : null)}>
            <option value="">No usual shop</option>
            {shops.map((s) => <option key={s.id} value={s.id}>{s.name}</option>)}
          </Select>
        </Field>
      )}
      <ErrorText error={create.error} />
      <Button type="submit" className="w-full" disabled={!name.trim()} busy={create.isPending}>Make list</Button>
    </form>
  );
}
