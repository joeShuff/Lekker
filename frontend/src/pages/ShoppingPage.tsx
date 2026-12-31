import { plural, t } from "@lingui/core/macro";
import { Trans } from "@lingui/react/macro";
import { useEffect, useMemo, useRef, useState, type FormEvent } from "react";
import { Link } from "react-router";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { ArrowUpDown, Check, ChevronDown, ChevronUp, Circle, CreditCard, Hand, History, Plus, Settings2, ShoppingBasket, Sparkles, Store, Trash2 } from "lucide-react";
import { useCards } from "../api/cards";
import { api } from "../api/client";
import { useCategories, useUnitSystem } from "../api/hooks";
import { useAddItem, usePendingToggles, useRemoveItem, useShoppingList, useShoppingLists, useShops, useSuggestions, useToggleItem } from "../api/shopping";
import type { Priority, ShoppingItem, Suggestion, SuggestionVariant } from "../api/types";
import { CardSheet } from "../components/CardSheet";
import { CheckIfNeeded } from "../components/CheckIfNeeded";
import { ListsSheet } from "../components/ListsSheet";
import { ShoppingItemSheet } from "../components/ShoppingItemSheet";
import { Chip, Empty, ErrorText, IconButton, Input, PageHeader, Select, Spinner, cx } from "../components/ui";
import { cardStyle } from "../lib/cards";
import { useLingering, withLingering } from "../lib/linger";
import { inAisleOrder, inNameOrder, type ListOrder } from "../lib/listOrder";
import { useLongPress } from "../lib/longPress";
import { alreadyOnList, matchSuggestions, roughParse } from "../lib/quickAdd";
import { useSwipeLeft } from "../lib/swipe";
import { useUndoableRemove } from "../lib/undoableRemove";
import { formatQuantity } from "../lib/units";

const LIST_KEY = "lekker.shopping.list";
const HINT_KEY = "lekker.shopping.swipeHintSeen";
const shopKey = (listId: number) => `lekker.shopping.shop.${listId}`;
/** The order this phone wants the list in at a shop. */
const orderKey = (shopId: number | null) => `lekker.shopping.order.${shopId ?? 0}`;
const savedOrder = (shopId: number | null) => (localStorage.getItem(orderKey(shopId)) as ListOrder | null) ?? "smart";

export function ShoppingPage() {
  const lists = useShoppingLists();
  const [listId, setListId] = useState<number | null>(() => Number(localStorage.getItem(LIST_KEY)) || null);
  const [choosing, setChoosing] = useState(false);
  const current = lists.data?.find((l) => l.id === listId) ?? lists.data?.[0];

  useEffect(() => {
    if (current) localStorage.setItem(LIST_KEY, String(current.id));
  }, [current]);

  if (lists.isPending) return <Spinner />;
  if (!current) return <ErrorText error={lists.error ?? t`No lists`} />;

  return (
    <>
      <PageHeader
        title={
          <button className="flex max-w-full items-center gap-1 py-1" aria-label={t`${current.name}, change list`} aria-haspopup="dialog" onClick={() => setChoosing(true)}>
            <span className="truncate">{current.name}</span>
            <ChevronDown className="size-5 shrink-0 text-brand-700" />
          </button>
        }
        actions={
          <>
            <Link to="/shopping/cards" aria-label={t`Loyalty cards`} className="inline-flex size-10 items-center justify-center rounded-full text-brand-700 hover:bg-brand-50">
              <CreditCard className="size-5" />
            </Link>
            <Link to="/shopping/history" aria-label={t`History`} className="inline-flex size-10 items-center justify-center rounded-full text-brand-700 hover:bg-brand-50">
              <History className="size-5" />
            </Link>
            <Link to="/shopping/manage" aria-label={t`Lists and shops`} className="inline-flex size-10 items-center justify-center rounded-full text-brand-700 hover:bg-brand-50">
              <Settings2 className="size-5" />
            </Link>
          </>
        }
      />
      <ListView key={current.id} listId={current.id} defaultShopId={current.shopId ?? null} />
      <ListsSheet open={choosing} onClose={() => setChoosing(false)} lists={lists.data!} currentId={current.id} onPick={setListId} />
    </>
  );
}

function ListView({ listId, defaultShopId }: { listId: number; defaultShopId: number | null }) {
  const shops = useShops();
  const [shopId, setShopId] = useState<number | null>(() => {
    const saved = localStorage.getItem(shopKey(listId));
    return saved === null ? defaultShopId : Number(saved) || null;
  });
  const [chosenOrder, setChosenOrder] = useState(() => savedOrder(shopId));
  const aisles = useCategories().data;
  const list = useShoppingList(listId, shopId);
  const toggle = useToggleItem(listId, shopId);
  const system = useUnitSystem();
  const [editing, setEditing] = useState<ShoppingItem | null>(null);
  const [tag, setTag] = useState<string | null>(null);
  const [onlyUrgent, setOnlyUrgent] = useState(false);
  const [showRecent, setShowRecent] = useState(false);
  const [hint, setHint] = useState(() => !localStorage.getItem(HINT_KEY));
  const hideHint = () => {
    setHint(false);
    localStorage.setItem(HINT_KEY, "1");
  };
  const { lingering, keep, touch } = useLingering<ShoppingItem>();
  const pendingToggles = usePendingToggles();
  const removeItem = useRemoveItem(listId);
  const { removed, remove, undo } = useUndoableRemove<ShoppingItem>(removeItem.mutate);
  const qc = useQueryClient();
  const clear = useMutation({
    mutationFn: () => api.post(`/api/shopping-lists/${listId}/clear-checked`),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["shopping"] }),
  });

  const chooseShop = (id: number | null) => {
    setShopId(id);
    localStorage.setItem(shopKey(listId), String(id ?? 0));
    setChosenOrder(savedOrder(id));
  };
  const chooseOrder = (order: ListOrder) => {
    setChosenOrder(order);
    localStorage.setItem(orderKey(shopId), order);
  };

  const data = list.data;
  // Only how the list is shown: ticks still go to the shop, so Lekker keeps learning its order.
  // Without a shop chosen the server answers with the order of the list's usual shop.
  const canBeSmart = !!data?.learnedOrder && shopId !== null;
  const order = chosenOrder === "smart" && !canBeSmart ? "aisle" : chosenOrder;
  const items = useMemo(() => {
    if (!data) return [];
    if (order === "name") return inNameOrder(data.items);
    // Without a learned order the server has already sorted by aisle.
    return order === "aisle" && data.learnedOrder ? inAisleOrder(data.items, aisles ?? []) : data.items;
  }, [data, order, aisles]);
  const tags = useMemo(() => [...new Set(data?.items.flatMap((i) => i.tags) ?? [])].sort(), [data]);
  // What's left to buy, plus what was just ticked, less what was just swiped away.
  const unticked = new Set(data?.items.map((i) => i.id));
  const isTicked = (item: ShoppingItem) => pendingToggles.get(item.id) ?? !unticked.has(item.id);
  const removedIds = new Set(removed.map((i) => i.id));
  const shown = withLingering(items, lingering).filter((i) => !removedIds.has(i.id));
  const lingeringIds = new Set(lingering.map((l) => l.item.id));
  const recent = (data?.recent ?? []).filter((i) => !lingeringIds.has(i.id));
  const matching = shown.filter((i) => (!tag || i.tags.includes(tag)) && (!onlyUrgent || i.priority === "urgent"));
  const toCheck = matching.filter((i) => i.checkIfNeeded);
  const visible = matching.filter((i) => !i.checkIfNeeded);
  const urgentCount = data?.items.filter((i) => i.priority === "urgent").length ?? 0;
  const groups = useMemo(() => {
    if (order !== "aisle") return [[null, visible] as const];
    const map = new Map<string, ShoppingItem[]>();
    for (const i of visible) {
      const k = i.categoryName ?? t`Other`;
      if (!map.has(k)) map.set(k, []);
      map.get(k)!.push(i);
    }
    return [...map.entries()];
  }, [order, visible]);
  const shopName = shops.data?.find((s) => s.id === shopId)?.name;

  return (
    <div className="space-y-3 px-4">
      <QuickAdd listId={listId} items={data?.items.filter((i) => !removedIds.has(i.id)) ?? []} system={system} />

      <div className="flex items-center gap-2 text-sm">
        <Store className="size-4 shrink-0 text-stone-500" />
        <Select className="min-h-0 w-auto min-w-0 flex-1 py-1.5 text-sm" value={shopId ?? ""} onChange={(e) => chooseShop(e.target.value ? Number(e.target.value) : null)} aria-label={t`Shop`}>
          <option value=""><Trans>Not at a shop</Trans></option>
          {shops.data?.map((s) => <option key={s.id} value={s.id}><Trans>Shopping at {s.name}</Trans></option>)}
        </Select>
        <ArrowUpDown className="size-4 shrink-0 text-stone-500" />
        <Select className="min-h-0 w-28 py-1.5 text-sm" value={order} onChange={(e) => chooseOrder(e.target.value as ListOrder)} aria-label={t`Sort by`}>
          <option value="smart" disabled={!canBeSmart}>{canBeSmart ? t`Smart` : shopId ? t`Smart (still learning this shop)` : t`Smart (choose a shop first)`}</option>
          <option value="aisle"><Trans>Aisle</Trans></option>
          <option value="name"><Trans>A to Z</Trans></option>
        </Select>
      </div>
      {order === "smart" && shopName && (
        <p className="flex items-center gap-1 text-xs text-brand-700"><Sparkles className="size-3" /> <Trans>In the order you usually shop at {shopName}</Trans></p>
      )}

      <ShopCards shopId={shopId} />

      {(tags.length > 0 || urgentCount > 0) && (
        <div className="-mx-4 flex gap-2 overflow-x-auto px-4 pb-1">
          {urgentCount > 0 && <Chip active={onlyUrgent} onClick={() => setOnlyUrgent(!onlyUrgent)}><Trans>Urgent ({urgentCount})</Trans></Chip>}
          {tags.map((t) => <Chip key={t} active={tag === t} onClick={() => setTag(tag === t ? null : t)}>#{t}</Chip>)}
        </div>
      )}

      <ErrorText error={list.error ?? toggle.error ?? removeItem.error} />
      <CheckIfNeeded listId={listId} items={toCheck} system={system} onEdit={setEditing} />
      {list.isPending ? (
        <Spinner />
      ) : visible.length === 0 ? toCheck.length === 0 && (
        <Empty icon={<ShoppingBasket className="size-10" />} title={data?.items.length ? t`Nothing matches` : t`All done`}>
          <p className="text-sm"><Trans>Add something above, or add a recipe's ingredients from the recipe page.</Trans></p>
        </Empty>
      ) : (
        <div className="space-y-3" onPointerDown={touch}>
          {hint && <GestureHint onDismiss={hideHint} />}
          {groups.map(([group, items]) => (
            <section key={group ?? "all"}>
              {group && <h2 className="mb-1 px-1 text-xs font-semibold tracking-wide text-stone-500 uppercase">{group}</h2>}
              <ul className="divide-y divide-stone-100 overflow-hidden rounded-2xl bg-surface ring-1 ring-stone-100">
                {items.map((item) => (
                  <ItemRow
                    key={item.id}
                    item={item}
                    ticked={isTicked(item)}
                    system={system}
                    showAisle={order !== "aisle"}
                    onToggle={() => {
                      if (item.id <= 0) return;
                      keep(item, shown);
                      toggle.mutate({ item, checked: !isTicked(item) });
                    }}
                    onEdit={() => item.id > 0 && setEditing(item)}
                    onRemove={() => {
                      hideHint();
                      remove(item);
                    }}
                  />
                ))}
              </ul>
            </section>
          ))}
        </div>
      )}

      {recent.length > 0 && (
        <section className="pb-4">
          <div className="flex items-center">
            <button className="flex flex-1 items-center gap-1 py-2 text-sm font-medium text-stone-500" onClick={() => setShowRecent(!showRecent)}>
              {showRecent ? <ChevronUp className="size-4" /> : <ChevronDown className="size-4" />} <Trans>Recently bought ({recent.length})</Trans>
            </button>
            {showRecent && <button className="text-sm text-stone-500 underline" onClick={() => clear.mutate()}><Trans>Clear</Trans></button>}
          </div>
          {showRecent && (
            <ul className="divide-y divide-stone-100 overflow-hidden rounded-2xl bg-surface/60 ring-1 ring-stone-100">
              {recent.map((item) => (
                <RecentRow key={item.id} item={item} onPutBack={() => toggle.mutate({ item, checked: false })} onEdit={() => setEditing(item)} />
              ))}
            </ul>
          )}
        </section>
      )}
      <ShoppingItemSheet item={editing} onClose={() => setEditing(null)} />
      {removed.length > 0 && <UndoBar text={removed.length === 1 ? t`Removed ${removed[0].name}` : plural(removed.length, { one: "Removed # item", other: "Removed # items" })} onUndo={undo} />}
    </div>
  );
}

/** The loyalty cards for the shop we're at, one tap away from the list. Always here, so cards are kept for later without signal. */
function ShopCards({ shopId }: { shopId: number | null }) {
  const cards = useCards().data?.filter((c) => shopId && c.shopId === shopId) ?? [];
  const [openId, setOpenId] = useState<number | null>(null);
  if (cards.length === 0) return null;
  return (
    <div className="flex flex-wrap gap-2">
      {cards.map((c) => (
        <button key={c.id} className="flex max-w-full items-center gap-2 rounded-xl px-4 py-2.5 text-sm font-medium ring-1 ring-stone-500/20 ring-inset" style={cardStyle(c.colour)} onClick={() => setOpenId(c.id)}>
          <CreditCard className="size-4 shrink-0" /> <span className="truncate"><Trans>Show {c.name}</Trans></span>
        </button>
      ))}
      <CardSheet card={cards.find((c) => c.id === openId) ?? null} onClose={() => setOpenId(null)} />
    </div>
  );
}

const priorityStyle: Record<Priority, string> = {
  urgent: "border-l-4 border-l-red-500",
  normal: "border-l-4 border-l-transparent",
  optional: "border-l-4 border-l-transparent opacity-70",
};

function ItemRow({ item, ticked, system, showAisle, onToggle, onEdit, onRemove }: {
  item: ShoppingItem;
  /** Just ticked off: it stays a few seconds, so a slip can be put right by tapping again. */
  ticked: boolean;
  system: ReturnType<typeof useUnitSystem>;
  showAisle: boolean;
  onToggle: () => void;
  onEdit: () => void;
  onRemove: () => void;
}) {
  const qty = formatQuantity(item.amount, item.unit, system);
  const press = useLongPress(onToggle, onEdit);
  const swipe = useSwipeLeft(onRemove, !ticked && item.id > 0);
  return (
    <li className={cx("relative overflow-hidden", priorityStyle[item.priority])}>
      {swipe.dx < 0 && (
        <span aria-hidden className={cx("absolute inset-0 flex items-center justify-end gap-2 px-5 text-sm font-semibold text-white transition-colors", swipe.armed ? "bg-red-600" : "bg-stone-400")}>
          <Trans>Remove</Trans> <Trash2 className="size-5" />
        </span>
      )}
      <div
        {...swipe.bind}
        className={cx("relative touch-pan-y bg-surface", !swipe.dragging && "transition-transform duration-150")}
        style={swipe.dx ? { transform: `translateX(${swipe.dx}px)` } : undefined}
      >
        <button
          {...press}
          aria-label={ticked ? t`Put ${item.name} back` : t`Tick off ${item.name}`}
          className="flex w-full items-center text-left select-none [-webkit-touch-callout:none] active:bg-stone-50"
        >
          {ticked ? <span className="p-3 text-brand-500"><Check className="size-6" /></span> : <span className="p-3 text-stone-300"><Circle className="size-6" /></span>}
          <span className={cx("flex min-w-0 flex-1 flex-col py-2.5 pr-3", ticked && "opacity-50")}>
            <span className="flex items-baseline gap-2">
              <span className={cx("truncate text-base", item.priority === "optional" && "italic", ticked && "line-through")}>{item.name}</span>
              {qty && <span className="shrink-0 text-sm text-stone-500">{qty}</span>}
              {item.priority === "urgent" && <span className="shrink-0 rounded bg-red-50 px-1.5 text-[10px] font-semibold text-red-700 uppercase"><Trans>Urgent</Trans></span>}
              {item.priority === "optional" && <span className="shrink-0 text-[10px] text-stone-400 uppercase"><Trans>If seen</Trans></span>}
            </span>
            {(item.note || item.tags.length > 0 || item.recipeName || (showAisle && item.categoryName)) && (
              <span className="truncate text-xs text-stone-500">
                {[item.note, item.recipeName && t`for ${item.recipeName}`, ...item.tags.map((tag) => `#${tag}`), showAisle && item.categoryName].filter(Boolean).join(" · ")}
              </span>
            )}
          </span>
        </button>
      </div>
      {/* Pressing and holding isn't possible with a screen reader, so offer the details as a button too. */}
      <button className="sr-only" onClick={onEdit}><Trans>Details for {item.name}</Trans></button>
    </li>
  );
}

/** Something already bought: tap to put it back on the list, or hold for its details and history. */
function RecentRow({ item, onPutBack, onEdit }: { item: ShoppingItem; onPutBack: () => void; onEdit: () => void }) {
  const press = useLongPress(onPutBack, onEdit);
  return (
    <li>
      <button {...press} className="flex w-full items-center gap-3 px-4 py-2.5 text-left text-stone-400 select-none [-webkit-touch-callout:none]">
        <Check className="size-5 text-brand-500" />
        <span className="flex-1 line-through">{item.name}</span>
        <span className="text-xs">{item.checkedBy}</span>
      </button>
      <button className="sr-only" onClick={onEdit}><Trans>Details for {item.name}</Trans></button>
    </li>
  );
}

/** Shown until the first swipe, because nothing on a row says it can be held or swiped. */
function GestureHint({ onDismiss }: { onDismiss: () => void }) {
  return (
    <div className="flex items-center gap-3 rounded-2xl bg-brand-50 px-4 py-2.5 text-sm text-brand-700 ring-1 ring-brand-100">
      <Hand className="size-5 shrink-0" />
      <p className="flex-1"><Trans>Tap an item to tick it off, or swipe it left to remove it without buying it. Press and hold for the details.</Trans></p>
      <button className="shrink-0 font-semibold" onClick={onDismiss}><Trans>Got it</Trans></button>
    </div>
  );
}

/** Sits above the bottom navigation while a removal can still be undone. */
function UndoBar({ text, onUndo }: { text: string; onUndo: () => void }) {
  return (
    <div role="status" className="fixed inset-x-4 bottom-[calc(env(safe-area-inset-bottom)+4.5rem)] z-20 mx-auto flex max-w-md items-center gap-3 rounded-2xl bg-ink px-4 py-1.5 text-sm text-cream shadow-lg lg:bottom-6">
      <span className="min-w-0 flex-1 truncate">{text}</span>
      <button className="shrink-0 px-2 py-2 font-semibold text-saffron dark:text-brand-600" onClick={onUndo}><Trans>Undo</Trans></button>
    </div>
  );
}

/** One tap-to-add suggestion: the name, any note and tags it will be added with, and what's already on the list. */
function SuggestionChip({ name, prefix, variant, onList, system, onPick }: {
  name: string;
  prefix: string;
  variant?: SuggestionVariant;
  onList: ShoppingItem[];
  system: ReturnType<typeof useUnitSystem>;
  onPick: () => void;
}) {
  const details = onList
    .map((i) => [formatQuantity(i.amount, i.unit, system), ...(variant ? [] : [i.note, ...i.tags.map((t) => `#${t}`)])].filter(Boolean).join(" · "))
    .filter(Boolean);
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
        {onList.length > 0 && (
          <span className="flex items-center gap-1 text-xs font-medium text-brand-700">
            <Check className="size-3 shrink-0" />
            <span className="truncate">{details.length > 0 ? t`On the list: ${details.join(", ")}` : t`On the list`}</span>
          </span>
        )}
      </span>
    </button>
  );
}

function QuickAdd({ listId, items, system }: { listId: number; items: ShoppingItem[]; system: ReturnType<typeof useUnitSystem> }) {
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
  const priorityName = priority === "normal" ? t`Normal` : priority === "urgent" ? t`Urgent` : t`If seen`;
  const next: Record<Priority, Priority> = { normal: "urgent", urgent: "optional", optional: "normal" };
  return (
    <form onSubmit={submit} className="space-y-2">
      <div className="flex gap-2">
        <Input ref={input} value={text} onChange={(e) => setText(e.target.value)} placeholder={t`Add an item, e.g. 2 l milk`} aria-label={t`Add an item`} enterKeyHint="done" autoComplete="off" />
        <button
          type="button"
          onClick={() => setPriority(next[priority])}
          className={cx("rounded-xl border px-2 text-xs font-semibold uppercase", priority === "urgent" ? "border-red-300 bg-red-50 text-red-700" : priority === "optional" ? "border-stone-300 bg-stone-100 text-stone-500" : "border-stone-200 bg-surface text-stone-400")}
          aria-label={t`Priority: ${priorityName}`}
        >
          {priorityName}
        </button>
        <IconButton type="submit" aria-label={t`Add`} className="shrink-0 bg-brand-600 text-white hover:bg-brand-700 dark:hover:bg-brand-500"><Plus className="size-5" /></IconButton>
      </div>
      {matches.length > 0 && (
        <ul className="flex flex-wrap gap-2" aria-label={t`Suggestions`}>
          {matches.flatMap((s) => [
            ...(s.variants ?? []).map((v, i) => (
              <li key={`${s.name}-${i}`}>
                <SuggestionChip name={s.name} prefix={prefix} variant={v} onList={alreadyOnList(items, s, v)} system={system} onPick={() => pick(s, v)} />
              </li>
            )),
            <li key={s.name}>
              <SuggestionChip name={s.name} prefix={prefix} onList={alreadyOnList(items, s)} system={system} onPick={() => pick(s)} />
            </li>,
          ])}
        </ul>
      )}
      <ErrorText error={add.error} />
    </form>
  );
}
