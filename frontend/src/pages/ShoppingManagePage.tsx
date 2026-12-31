import { plural, t } from "@lingui/core/macro";
import { Trans } from "@lingui/react/macro";
import { useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { Trash2 } from "lucide-react";
import { api } from "../api/client";
import { useShoppingLists, useShops } from "../api/shopping";
import { BackLink, Button, Card, ErrorText, IconButton, Input, PageHeader, Select } from "../components/ui";

export function ShoppingManagePage() {
  const lists = useShoppingLists();
  const shops = useShops();
  const qc = useQueryClient();
  const [listName, setListName] = useState("");
  const [shopName, setShopName] = useState("");
  const refresh = () => qc.invalidateQueries({ queryKey: ["shopping"] });

  const addList = useMutation({ mutationFn: () => api.post("/api/shopping-lists", { name: listName }), onSuccess: () => { setListName(""); refresh(); } });
  const updateList = useMutation({
    mutationFn: ({ id, name, shopId }: { id: number; name: string; shopId: number | null }) => api.patch(`/api/shopping-lists/${id}`, { name, shopId }),
    onSuccess: refresh,
  });
  const deleteList = useMutation({ mutationFn: (id: number) => api.delete(`/api/shopping-lists/${id}`), onSuccess: refresh });
  const addShop = useMutation({ mutationFn: () => api.post("/api/shops", { name: shopName }), onSuccess: () => { setShopName(""); refresh(); } });
  const renameShop = useMutation({ mutationFn: ({ id, name }: { id: number; name: string }) => api.patch(`/api/shops/${id}`, { name }), onSuccess: refresh });
  const deleteShop = useMutation({ mutationFn: (id: number) => api.delete(`/api/shops/${id}`), onSuccess: refresh });
  const forget = useMutation({ mutationFn: (id: number) => api.post(`/api/shops/${id}/forget-order`), onSuccess: refresh });

  return (
    <>
      <PageHeader title={t`Lists and shops`} back={<BackLink to="/shopping" />} />
      <div className="space-y-4 px-4 pb-6">
        <Card className="space-y-3">
          <h2 className="font-semibold"><Trans>Lists</Trans></h2>
          {lists.data?.map((l) => (
            <div key={l.id} className="space-y-2 rounded-xl bg-stone-50 p-2">
              <div className="flex gap-2">
                <Input defaultValue={l.name} aria-label={t`List name`} onBlur={(e) => e.target.value.trim() && e.target.value !== l.name && updateList.mutate({ id: l.id, name: e.target.value, shopId: l.shopId ?? null })} />
                <IconButton aria-label={t`Delete ${l.name}`} disabled={(lists.data?.length ?? 0) < 2} onClick={() => confirm(t`Delete the ${l.name} list and everything on it?`) && deleteList.mutate(l.id)}>
                  <Trash2 className="size-4" />
                </IconButton>
              </div>
              <Select value={l.shopId ?? ""} aria-label={t`Usual shop`} onChange={(e) => updateList.mutate({ id: l.id, name: l.name, shopId: e.target.value ? Number(e.target.value) : null })}>
                <option value=""><Trans>No usual shop</Trans></option>
                {shops.data?.map((s) => <option key={s.id} value={s.id}><Trans>Usually {s.name}</Trans></option>)}
              </Select>
            </div>
          ))}
          <form className="flex gap-2" onSubmit={(e) => { e.preventDefault(); addList.mutate(); }}>
            <Input placeholder={t`New list, e.g. Party`} value={listName} onChange={(e) => setListName(e.target.value)} />
            <Button type="submit" disabled={!listName.trim()} busy={addList.isPending}><Trans>Add</Trans></Button>
          </form>
        </Card>

        <Card className="space-y-3">
          <h2 className="font-semibold"><Trans>Shops</Trans></h2>
          <p className="text-sm text-stone-600">
            <Trans>Pick a shop when you're out shopping. Lekker remembers the order you tick things off in each shop, and after two trips it sorts the list that way.</Trans>
          </p>
          {shops.data?.map((s) => (
            <div key={s.id} className="space-y-1 rounded-xl bg-stone-50 p-2">
              <div className="flex gap-2">
                <Input defaultValue={s.name} aria-label={t`Shop name`} onBlur={(e) => e.target.value.trim() && e.target.value !== s.name && renameShop.mutate({ id: s.id, name: e.target.value })} />
                <IconButton aria-label={t`Delete ${s.name}`} onClick={() => confirm(t`Delete ${s.name}?`) && deleteShop.mutate(s.id)}><Trash2 className="size-4" /></IconButton>
              </div>
              <div className="flex items-center justify-between px-1 text-xs text-stone-500">
                <span>{s.trips === 0 ? t`No trips yet` : plural(s.trips, { one: "Learned from # trip", other: "Learned from # trips" })}</span>
                {s.trips > 0 && <button className="underline" onClick={() => confirm(t`Forget the order for ${s.name}?`) && forget.mutate(s.id)}><Trans>Forget order</Trans></button>}
              </div>
            </div>
          ))}
          <form className="flex gap-2" onSubmit={(e) => { e.preventDefault(); addShop.mutate(); }}>
            <Input placeholder={t`New shop, e.g. Tesco Extra`} value={shopName} onChange={(e) => setShopName(e.target.value)} />
            <Button type="submit" disabled={!shopName.trim()} busy={addShop.isPending}><Trans>Add</Trans></Button>
          </form>
        </Card>
        <ErrorText error={addList.error ?? updateList.error ?? deleteList.error ?? addShop.error ?? renameShop.error ?? deleteShop.error} />
      </div>
    </>
  );
}
