import { t } from "@lingui/core/macro";
import { Trans } from "@lingui/react/macro";
import { useState } from "react";
import { Link } from "react-router";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { CalendarPlus, History, Minus, Plus, Refrigerator, Snowflake, Package } from "lucide-react";
import { AddMealSheet } from "../components/MealSheets";
import { api } from "../api/client";
import { useFeatures, useUnitSystem } from "../api/hooks";
import { useStock, useStockHistory, useStorage, useUseStock } from "../api/stock";
import type { LocationKind, StockEvent, StockItem } from "../api/types";
import { AddStockSheet } from "../components/AddStockSheet";
import { Photo } from "../components/Photo";
import { Sheet } from "../components/Sheet";
import { Button, Chip, Empty, ErrorText, Field, IconButton, Input, PageHeader, Select, Spinner } from "../components/ui";
import { midSentence } from "../lib/i18n";
import { ago, formatDate } from "../lib/time";
import { quantityLabel } from "../lib/stock";

export const locationIcon: Record<LocationKind, typeof Snowflake> = {
  freezer: Snowflake,
  fridge: Refrigerator,
  cupboard: Package,
  other: Package,
};

const eventText: Record<StockEvent["kind"], (who: string, amount: string, name: string, place: string) => string> = {
  added: (who, amount, name, place) => t`${who} put ${amount} of ${name} in the ${place}`,
  used: (who, amount, name, place) => t`${who} used ${amount} of ${name} from the ${place}`,
  moved: (who, amount, name, place) => t`${who} moved ${amount} of ${name} to the ${place}`,
  discarded: (who, amount, name, place) => t`${who} threw out ${amount} of ${name} from the ${place}`,
};

export function StockPage() {
  const storage = useStorage();
  const stock = useStock();
  const use = useUseStock();
  const system = useUnitSystem();
  const [locationId, setLocationId] = useState<number | null>(null);
  const [adding, setAdding] = useState(false);
  const [editing, setEditing] = useState<StockItem | null>(null);
  const [showHistory, setShowHistory] = useState(false);
  const history = useStockHistory(showHistory);

  const items = (stock.data ?? []).filter((i) => locationId === null || i.locationId === locationId);
  const byLocation = (storage.data ?? [])
    .filter((l) => locationId === null || l.id === locationId)
    .map((l) => [l, items.filter((i) => i.locationId === l.id)] as const)
    .filter(([, list]) => list.length > 0 || locationId !== null);

  return (
    <>
      <PageHeader
        title={t`Freezer & fridge`}
        actions={
          <>
            <IconButton aria-label={t`History`} onClick={() => setShowHistory(!showHistory)}><History className="size-5" /></IconButton>
            <Button onClick={() => setAdding(true)}><Plus className="size-4" /> <Trans>Add</Trans></Button>
          </>
        }
      />
      <div className="space-y-3 px-4 pb-6">
        <div className="-mx-4 flex gap-2 overflow-x-auto px-4 pb-1">
          <Chip active={locationId === null} onClick={() => setLocationId(null)}><Trans>Everything</Trans></Chip>
          {storage.data?.map((l) => (
            <Chip key={l.id} active={locationId === l.id} onClick={() => setLocationId(l.id)}>
              {l.name}{l.itemCount ? ` (${l.itemCount})` : ""}
            </Chip>
          ))}
        </div>
        <ErrorText error={stock.error ?? use.error} />
        {stock.isPending ? (
          <Spinner />
        ) : items.length === 0 ? (
          <Empty icon={<Snowflake className="size-10" />} title={t`Nothing put away`}>
            <p className="text-sm"><Trans>When you cook, tap "Made it" on the recipe to freeze the spare portions. They'll show up here.</Trans></p>
          </Empty>
        ) : (
          byLocation.map(([loc, list]) => {
            const Icon = locationIcon[loc.kind];
            return (
              <section key={loc.id}>
                <h2 className="mb-1 flex items-center gap-1 px-1 text-xs font-semibold tracking-wide text-stone-500 uppercase">
                  <Icon className="size-3.5" /> {loc.name}
                </h2>
                <ul className="divide-y divide-stone-100 overflow-hidden rounded-2xl bg-surface ring-1 ring-stone-100">
                  {list.map((item) => (
                    <li key={item.id} className="flex items-center gap-3 p-3">
                      {item.recipeId ? (
                        <Link to={`/recipes/${item.recipeId}`}><Photo id={item.recipeCoverPhotoId} thumb className="size-12 rounded-xl" /></Link>
                      ) : (
                        <div className="flex size-12 items-center justify-center rounded-xl bg-brand-50 text-brand-600"><Icon className="size-5" /></div>
                      )}
                      <button className="min-w-0 flex-1 text-left" onClick={() => setEditing(item)}>
                        <div className="truncate font-medium">{item.name}</div>
                        <div className="text-xs text-stone-500">
                          <Trans>{quantityLabel(item, system)} · added {formatDate(item.addedAt)} ({ago(item.addedAt)})</Trans>
                        </div>
                        {item.note && <div className="truncate text-xs text-stone-400">{item.note}</div>}
                      </button>
                      <Button variant="secondary" className="px-3" onClick={() => use.mutate({ id: item.id, quantity: item.unit ? item.quantity : 1 })} aria-label={t`Use one ${item.name}`}>
                        <Minus className="size-4" /> {item.unit ? t`All` : "1"}
                      </Button>
                    </li>
                  ))}
                </ul>
              </section>
            );
          })
        )}
        {showHistory && (
          <section>
            <h2 className="mb-1 px-1 text-xs font-semibold tracking-wide text-stone-500 uppercase"><Trans>History</Trans></h2>
            <ul className="space-y-1 rounded-2xl bg-surface p-3 text-sm ring-1 ring-stone-100">
              {history.data?.map((e) => (
                <li key={e.id} className="flex gap-2">
                  <span className="w-16 shrink-0 text-stone-400">{formatDate(e.at)}</span>
                  <span>
                    {eventText[e.kind](e.by ?? t`Someone`, quantityLabel(e, system), e.name, midSentence(e.locationName))}
                  </span>
                </li>
              ))}
              {history.data?.length === 0 && <li className="text-stone-500"><Trans>Nothing yet.</Trans></li>}
            </ul>
          </section>
        )}
      </div>
      <AddStockSheet open={adding} onClose={() => setAdding(false)} />
      <EditStockSheet item={editing} onClose={() => setEditing(null)} />
    </>
  );
}

function EditStockSheet({ item, onClose }: { item: StockItem | null; onClose: () => void }) {
  return (
    <Sheet open={!!item} onClose={onClose} title={item?.name ?? ""}>
      {item && <EditStockForm key={item.id} item={item} onClose={onClose} />}
    </Sheet>
  );
}

function EditStockForm({ item, onClose }: { item: StockItem; onClose: () => void }) {
  const features = useFeatures();
  const storage = useStorage();
  const qc = useQueryClient();
  const [name, setName] = useState(item.name);
  const [quantity, setQuantity] = useState(String(item.quantity));
  const [locationId, setLocationId] = useState(item.locationId);
  const [note, setNote] = useState(item.note ?? "");
  const [addedAt, setAddedAt] = useState(item.addedAt.slice(0, 10));
  const done = () => {
    qc.invalidateQueries({ queryKey: ["stock"] });
    onClose();
  };
  const save = useMutation({
    mutationFn: () => api.patch(`/api/stock/${item.id}`, { name, quantity: parseFloat(quantity.replace(",", ".")), locationId, note, addedAt }),
    onSuccess: done,
  });
  const discard = useMutation({ mutationFn: () => api.delete(`/api/stock/${item.id}`), onSuccess: done });
  const [planning, setPlanning] = useState(false);

  return (
    <form className="space-y-3" onSubmit={(e) => { e.preventDefault(); save.mutate(); }}>
      <Field label={t`Name`}><Input value={name} onChange={(e) => setName(e.target.value)} /></Field>
      <div className="grid grid-cols-2 gap-2">
        <Field label={item.unit ? t`Amount` : t`Portions`}><Input inputMode="decimal" value={quantity} onChange={(e) => setQuantity(e.target.value)} /></Field>
        <Field label={t`Where`}>
          <Select value={locationId} onChange={(e) => setLocationId(Number(e.target.value))}>
            {storage.data?.map((l) => <option key={l.id} value={l.id}>{l.name}</option>)}
          </Select>
        </Field>
      </div>
      <Field label={t`Added on`}><Input type="date" value={addedAt} onChange={(e) => setAddedAt(e.target.value)} /></Field>
      <Field label={t`Note`}><Input value={note} onChange={(e) => setNote(e.target.value)} /></Field>
      {item.addedBy && <p className="text-xs text-stone-500"><Trans>Put away by {item.addedBy}</Trans></p>}
      {features.plan && !item.unit && (
        <Button type="button" variant="secondary" className="w-full" onClick={() => setPlanning(true)}>
          <CalendarPlus className="size-4" /> <Trans>Plan it for a meal</Trans>
        </Button>
      )}
      <AddMealSheet open={planning} onClose={() => { setPlanning(false); onClose(); }} stockItem={{ id: item.id, name: item.name }} />
      <ErrorText error={save.error ?? discard.error} />
      <div className="flex gap-2">
        <Button type="button" variant="danger" onClick={() => confirm(t`Throw out ${item.name}?`) && discard.mutate()}><Trans>Throw out</Trans></Button>
        <Button type="submit" className="flex-1" busy={save.isPending}><Trans>Save</Trans></Button>
      </div>
    </form>
  );
}
