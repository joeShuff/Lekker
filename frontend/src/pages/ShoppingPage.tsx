import { useEffect, useMemo, useRef, useState, type FormEvent } from "react";
import { Link } from "react-router";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { Check, ChevronDown, ChevronUp, Circle, Hand, Plus, Settings2, ShoppingBasket, Sparkles, Store } from "lucide-react";
import { api } from "../api/client";
import { useUnitSystem } from "../api/hooks";
import { useAddItem, useShoppingList, useShoppingLists, useShops, useSuggestions, useToggleItem } from "../api/shopping";
import type { Priority, ShoppingItem, Suggestion, SuggestionVariant } from "../api/types";
import { CheckIfNeeded } from "../components/CheckIfNeeded";
import { ShoppingItemSheet } from "../components/ShoppingItemSheet";
import { Chip, Empty, ErrorText, IconButton, Input, PageHeader, Select, Spinner, cx } from "../components/ui";
import { useLongPress } from "../lib/longPress";
import { matchSuggestions, roughParse } from "../lib/quickAdd";
import { formatQuantity } from "../lib/units";

const LIST_KEY = "lekker.shopping.list";
const HOLD_HINT_KEY = "lekker.shopping.holdHintSeen";
const shopKey = (listId: number) => `lekker.shopping.shop.${listId}`;

export function ShoppingPage() {
  const lists = useShoppingLists();
  const [listId, setListId] = useState<number | null>(() => Number(localStorage.getItem(LIST_KEY)) || null);
  const current = lists.data?.find((l) => l.id === listId) ?? lists.data?.[0];

  useEffect(() => {
    if (current) localStorage.setItem(LIST_KEY, String(current.id));
  }, [current]);

  if (lists.isPending) return <Spinner />;
  if (!current) return <ErrorText error={lists.error ?? "No lists"} />;

  return (
    <>
      <PageHeader
        title={lists.data!.length > 1 ? "" : current.name}
        back={
          lists.data!.length > 1 ? (
            <Select className="w-auto max-w-[60%] border-none bg-transparent text-xl font-semibold" value={current.id} onChange={(e) => setListId(Number(e.target.value))} aria-label="List">
              {lists.data!.map((l) => (
                <option key={l.id} value={l.id}>{l.name}{l.uncheckedCount ? ` (${l.uncheckedCount})` : ""}</option>
              ))}
            </Select>
          ) : undefined
        }
        actions={
          <Link to="/shopping/manage" aria-label="Lists and shops" className="inline-flex size-10 items-center justify-center rounded-full text-brand-700 hover:bg-brand-50">
            <Settings2 className="size-5" />
          </Link>
        }
      />
      <ListView key={current.id} listId={current.id} defaultShopId={current.shopId ?? null} />
    </>
  );
}

function ListView({ listId, defaultShopId }: { listId: number; defaultShopId: number | null }) {
  const shops = useShops();
  const [shopId, setShopId] = useState<number | null>(() => {
    const saved = localStorage.getItem(shopKey(listId));
    return saved === null ? defaultShopId : Number(saved) || null;
  });
  const list = useShoppingList(listId, shopId);
  const toggle = useToggleItem(listId, shopId);
  const system = useUnitSystem();
  const [editing, setEditing] = useState<ShoppingItem | null>(null);
  const [tag, setTag] = useState<string | null>(null);
  const [onlyUrgent, setOnlyUrgent] = useState(false);
  const [showRecent, setShowRecent] = useState(false);
  const [holdHint, setHoldHint] = useState(() => !localStorage.getItem(HOLD_HINT_KEY));
  const hideHoldHint = () => {
    setHoldHint(false);
    localStorage.setItem(HOLD_HINT_KEY, "1");
  };
  const qc = useQueryClient();
  const clear = useMutation({
    mutationFn: () => api.post(`/api/shopping-lists/${listId}/clear-checked`),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["shopping"] }),
  });

  const chooseShop = (id: number | null) => {
    setShopId(id);
    localStorage.setItem(shopKey(listId), String(id ?? 0));
  };

  const data = list.data;
  const tags = useMemo(() => [...new Set(data?.items.flatMap((i) => i.tags) ?? [])].sort(), [data]);
  const matching = (data?.items ?? []).filter((i) => (!tag || i.tags.includes(tag)) && (!onlyUrgent || i.priority === "urgent"));
  const toCheck = matching.filter((i) => i.checkIfNeeded);
  const visible = matching.filter((i) => !i.checkIfNeeded);
  const urgentCount = data?.items.filter((i) => i.priority === "urgent").length ?? 0;
  const groups = useMemo(() => {
    if (!data || data.learnedOrder) return [[null, visible] as const];
    const map = new Map<string, ShoppingItem[]>();
    for (const i of visible) {
      const k = i.categoryName ?? "Other";
      if (!map.has(k)) map.set(k, []);
      map.get(k)!.push(i);
    }
    return [...map.entries()];
  }, [data, visible]);
  const shopName = shops.data?.find((s) => s.id === shopId)?.name;

  return (
    <div className="space-y-3 px-4">
      <QuickAdd listId={listId} />

      <div className="flex items-center gap-2 text-sm">
        <Store className="size-4 text-stone-500" />
        <Select className="w-auto flex-1 py-1.5 text-sm" value={shopId ?? ""} onChange={(e) => chooseShop(e.target.value ? Number(e.target.value) : null)} aria-label="Shop">
          <option value="">Not at a shop (group by aisle)</option>
          {shops.data?.map((s) => <option key={s.id} value={s.id}>Shopping at {s.name}</option>)}
        </Select>
      </div>
      {data?.learnedOrder && shopName && (
        <p className="flex items-center gap-1 text-xs text-brand-700"><Sparkles className="size-3" /> In the order you usually shop at {shopName}</p>
      )}

      {(tags.length > 0 || urgentCount > 0) && (
        <div className="-mx-4 flex gap-2 overflow-x-auto px-4 pb-1">
          {urgentCount > 0 && <Chip active={onlyUrgent} onClick={() => setOnlyUrgent(!onlyUrgent)}>Urgent ({urgentCount})</Chip>}
          {tags.map((t) => <Chip key={t} active={tag === t} onClick={() => setTag(tag === t ? null : t)}>#{t}</Chip>)}
        </div>
      )}

      <ErrorText error={list.error ?? toggle.error} />
      <CheckIfNeeded listId={listId} items={toCheck} system={system} onEdit={setEditing} />
      {list.isPending ? (
        <Spinner />
      ) : visible.length === 0 ? toCheck.length === 0 && (
        <Empty icon={<ShoppingBasket className="size-10" />} title={data?.items.length ? "Nothing matches" : "All done"}>
          <p className="text-sm">Add something above, or add a recipe's ingredients from the recipe page.</p>
        </Empty>
      ) : (
        <div className="space-y-3">
          {holdHint && <HoldHint onDismiss={hideHoldHint} />}
          {groups.map(([group, items]) => (
            <section key={group ?? "all"}>
              {group && <h2 className="mb-1 px-1 text-xs font-semibold tracking-wide text-stone-500 uppercase">{group}</h2>}
              <ul className="divide-y divide-stone-100 overflow-hidden rounded-2xl bg-surface ring-1 ring-stone-100">
                {items.map((item) => (
                  <ItemRow key={item.id} item={item} system={system} showAisle={!!data?.learnedOrder} onToggle={() => item.id > 0 && toggle.mutate({ item, checked: true })} onEdit={() => {
                    if (item.id <= 0) return;
                    hideHoldHint();
                    setEditing(item);
                  }} />
                ))}
              </ul>
            </section>
          ))}
        </div>
      )}

      {!!data?.recent.length && (
        <section className="pb-4">
          <div className="flex items-center">
            <button className="flex flex-1 items-center gap-1 py-2 text-sm font-medium text-stone-500" onClick={() => setShowRecent(!showRecent)}>
              {showRecent ? <ChevronUp className="size-4" /> : <ChevronDown className="size-4" />} Recently bought ({data.recent.length})
            </button>
            {showRecent && <button className="text-sm text-stone-500 underline" onClick={() => clear.mutate()}>Clear</button>}
          </div>
          {showRecent && (
            <ul className="divide-y divide-stone-100 overflow-hidden rounded-2xl bg-surface/60 ring-1 ring-stone-100">
              {data.recent.map((item) => (
                <li key={item.id}>
                  <button className="flex w-full items-center gap-3 px-4 py-2.5 text-left text-stone-400" onClick={() => toggle.mutate({ item, checked: false })}>
                    <Check className="size-5 text-brand-500" />
                    <span className="flex-1 line-through">{item.name}</span>
                    <span className="text-xs">{item.checkedBy}</span>
                  </button>
                </li>
              ))}
            </ul>
          )}
        </section>
      )}
      <ShoppingItemSheet item={editing} onClose={() => setEditing(null)} />
    </div>
  );
}

const priorityStyle: Record<Priority, string> = {
  urgent: "border-l-4 border-l-red-500",
  normal: "border-l-4 border-l-transparent",
  optional: "border-l-4 border-l-transparent opacity-70",
};

function ItemRow({ item, system, showAisle, onToggle, onEdit }: {
  item: ShoppingItem;
  system: ReturnType<typeof useUnitSystem>;
  showAisle: boolean;
  onToggle: () => void;
  onEdit: () => void;
}) {
  const qty = formatQuantity(item.amount, item.unit, system);
  const press = useLongPress(onToggle, onEdit);
  return (
    <li className={cx("relative", priorityStyle[item.priority])}>
      <button
        {...press}
        aria-label={`Tick off ${item.name}`}
        className="flex w-full items-center text-left select-none [-webkit-touch-callout:none] active:bg-stone-50"
      >
        <span className="p-3 text-stone-300"><Circle className="size-6" /></span>
        <span className="flex min-w-0 flex-1 flex-col py-2.5 pr-3">
          <span className="flex items-baseline gap-2">
            <span className={cx("truncate text-base", item.priority === "optional" && "italic")}>{item.name}</span>
            {qty && <span className="shrink-0 text-sm text-stone-500">{qty}</span>}
            {item.priority === "urgent" && <span className="shrink-0 rounded bg-red-50 px-1.5 text-[10px] font-semibold text-red-700 uppercase">Urgent</span>}
            {item.priority === "optional" && <span className="shrink-0 text-[10px] text-stone-400 uppercase">If seen</span>}
          </span>
          {(item.note || item.tags.length > 0 || item.recipeName || (showAisle && item.categoryName)) && (
            <span className="truncate text-xs text-stone-500">
              {[item.note, item.recipeName && `for ${item.recipeName}`, ...item.tags.map((t) => `#${t}`), showAisle && item.categoryName].filter(Boolean).join(" · ")}
            </span>
          )}
        </span>
      </button>
      {/* Pressing and holding isn't possible with a screen reader, so offer the details as a button too. */}
      <button className="sr-only" onClick={onEdit}>Details for {item.name}</button>
    </li>
  );
}

/** Shown until the first press and hold, so people know where the details went. */
function HoldHint({ onDismiss }: { onDismiss: () => void }) {
  return (
    <div className="flex items-center gap-3 rounded-2xl bg-brand-50 px-4 py-2.5 text-sm text-brand-700 ring-1 ring-brand-100">
      <Hand className="size-5 shrink-0" />
      <p className="flex-1">Tap an item to tick it off. Press and hold it to see or change the details.</p>
      <button className="shrink-0 font-semibold" onClick={onDismiss}>Got it</button>
    </div>
  );
}

/** One tap-to-add suggestion: the name, and underneath it any note and tags it will be added with. */
function SuggestionChip({ name, prefix, variant, onPick }: { name: string; prefix: string; variant?: SuggestionVariant; onPick: () => void }) {
  return (
    // preventDefault on pointer down keeps the input focused, so the keyboard stays up.
    <button
      type="button"
      onPointerDown={(e) => e.preventDefault()}
      onClick={onPick}
      className={cx(
        "flex max-w-[14rem] items-center gap-1.5 rounded-2xl px-3 py-1.5 text-left text-sm ring-1 active:bg-brand-100",
        variant ? "bg-surface ring-brand-100" : "bg-brand-50 ring-brand-100",
      )}
    >
      <Plus className="size-3.5 shrink-0 text-brand-600" />
      <span className="min-w-0">
        <span className="block truncate font-medium text-brand-700">
          {prefix && <span className="text-brand-600">{prefix} </span>}{name}
        </span>
        {variant && (
          <span className="block truncate text-xs text-stone-500">
            {[variant.note, ...variant.tags.map((t) => `#${t}`)].filter(Boolean).join(" · ")}
          </span>
        )}
      </span>
    </button>
  );
}

function QuickAdd({ listId }: { listId: number }) {
  const [text, setText] = useState("");
  const [priority, setPriority] = useState<Priority>("normal");
  const add = useAddItem(listId);
  const suggestions = useSuggestions();
  const input = useRef<HTMLInputElement>(null);
  const { prefix, matches } = useMemo(() => matchSuggestions(suggestions.data ?? [], text), [suggestions.data, text]);
  const done = () => {
    setText("");
    setPriority("normal");
    input.current?.focus();
  };
  // Without a variant the item goes on bare: no note, no tags, even if it had them last time.
  const pick = (s: Suggestion, variant?: SuggestionVariant) => {
    const ingredientId = s.ingredientId ?? undefined;
    const extras = { note: variant?.note ?? null, tags: variant?.tags ?? [] };
    add.mutate(prefix ? { text: `${prefix} ${s.name}`, ingredientId, priority, ...extras } : { name: s.name, ingredientId, priority, ...extras });
    done();
  };
  const submit = (e: FormEvent) => {
    e.preventDefault();
    const value = text.trim();
    if (!value) return;
    const exact = matches.find((s) => s.name.toLowerCase() === roughParse(value).name.toLowerCase());
    if (exact) return pick(exact);
    add.mutate({ text: value, priority });
    done();
  };
  const next: Record<Priority, Priority> = { normal: "urgent", urgent: "optional", optional: "normal" };
  return (
    <form onSubmit={submit} className="space-y-2">
      <div className="flex gap-2">
        <Input ref={input} value={text} onChange={(e) => setText(e.target.value)} placeholder="Add an item, e.g. 2 l milk" aria-label="Add an item" enterKeyHint="done" autoComplete="off" />
        <button
          type="button"
          onClick={() => setPriority(next[priority])}
          className={cx("rounded-xl border px-2 text-xs font-semibold uppercase", priority === "urgent" ? "border-red-300 bg-red-50 text-red-700" : priority === "optional" ? "border-stone-300 bg-stone-100 text-stone-500" : "border-stone-200 bg-surface text-stone-400")}
          aria-label={`Priority: ${priority}`}
        >
          {priority === "normal" ? "Normal" : priority === "urgent" ? "Urgent" : "If seen"}
        </button>
        <IconButton type="submit" aria-label="Add" className="bg-brand-600 text-white hover:bg-brand-700 dark:hover:bg-brand-500"><Plus className="size-5" /></IconButton>
      </div>
      {matches.length > 0 && (
        <ul className="flex flex-wrap gap-2" aria-label="Suggestions">
          {matches.flatMap((s) => [
            ...(s.variants ?? []).map((v, i) => (
              <li key={`${s.name}-${i}`}>
                <SuggestionChip name={s.name} prefix={prefix} variant={v} onPick={() => pick(s, v)} />
              </li>
            )),
            <li key={s.name}>
              <SuggestionChip name={s.name} prefix={prefix} onPick={() => pick(s)} />
            </li>,
          ])}
        </ul>
      )}
      <ErrorText error={add.error} />
    </form>
  );
}
