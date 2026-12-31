import { plural, t } from "@lingui/core/macro";
import { Plural, Trans } from "@lingui/react/macro";
import { useState, type ReactNode } from "react";
import { useNavigate } from "react-router";
import { Check, ChevronRight, Clock, Leaf, Minus, Plus, Snowflake, UtensilsCrossed } from "lucide-react";
import { useFeatures } from "../api/hooks";
import { useDealWith, useSetKeepTime, useUseSoon } from "../api/useSoon";
import type { UseSoonItem } from "../api/types";
import { dayInSentence, parseDay } from "../lib/dates";
import { writeHaves } from "../lib/haves";
import { dateLocale } from "../lib/i18n";
import { todayIso } from "../lib/time";
import { useUndoableRemove } from "../lib/undoableRemove";
import { groupByDay, joinNames, lowerFirst, summary, upperFirst, whyText } from "../lib/useSoon";
import { Sheet } from "./Sheet";
import { Button, ErrorText, IconButton } from "./ui";

const same = (a: UseSoonItem, b: UseSoonItem) => a.source === b.source && a.id === b.id;

/** The recipe search, looking for what uses the most of these. Leftovers are already cooked. */
const findMealPath = (items: UseSoonItem[]) =>
  `/recipes/find?${writeHaves(items.filter((i) => !i.recipeId).map((i) => i.ingredientId ?? i.name.toLowerCase()))}`;

/** A card saying what to eat first, which opens the whole list. Nothing shows when nothing needs eating. */
export function UseSoon() {
  const soon = useUseSoon();
  const deal = useDealWith();
  const { removed, remove, undo } = useUndoableRemove<UseSoonItem>((item) => deal.mutate({ item, how: "used" }));
  const [open, setOpen] = useState(false);
  const items = (soon.data?.items ?? []).filter((i) => !removed.some((r) => same(r, i)));
  const toEat = items.filter((i) => !i.covered);

  return (
    // One element, so the page's spacing between things isn't added to the sheet.
    <div className="empty:hidden">
      {toEat.length > 0 && (
        <button type="button" onClick={() => setOpen(true)} className="flex w-full items-center gap-3 rounded-2xl bg-herb/10 p-3 text-left ring-1 ring-herb/20 dark:bg-leaf/10 dark:ring-leaf/20">
          <span className="flex size-10 shrink-0 items-center justify-center rounded-xl bg-surface text-herb dark:text-leaf"><Leaf className="size-5" /></span>
          <span className="min-w-0 flex-1">
            <span className="block font-semibold"><Trans>Use soon</Trans></span>
            <span className="block text-sm">{summary(toEat)}</span>
          </span>
          <ChevronRight className="size-5 shrink-0 text-herb dark:text-leaf" />
        </button>
      )}
      <Sheet open={open} onClose={() => setOpen(false)} title={t`Use soon`}>
        <UseSoonContent
          toEat={toEat}
          covered={items.filter((i) => i.covered)}
          hidden={soon.data?.hidden ?? []}
          error={soon.error ?? deal.error}
          removed={removed}
          onUsed={remove}
          onUndo={undo}
          onDeal={(item, how) => deal.mutate({ item, how })}
        />
      </Sheet>
    </div>
  );
}

function Heading({ children }: { children: ReactNode }) {
  return <h3 className="mb-1.5 px-1 text-xs font-semibold tracking-wide text-stone-500 uppercase">{children}</h3>;
}

function UseSoonContent({ toEat, covered, hidden, error, removed, onUsed, onUndo, onDeal }: {
  toEat: UseSoonItem[];
  covered: UseSoonItem[];
  hidden: string[];
  error: unknown;
  removed: UseSoonItem[];
  onUsed: (item: UseSoonItem) => void;
  onUndo: () => void;
  onDeal: (item: UseSoonItem, how: "snooze" | "freeze") => void;
}) {
  const navigate = useNavigate();
  const keep = useSetKeepTime();
  // A copy, so it stays put while a change to its days moves it in the list or off it.
  const [chosen, setChosen] = useState<UseSoonItem | null>(null);
  const fresh = toEat.filter((i) => !i.recipeId);
  const meals = [...new Map(covered.map((i) => [i.meal!.id, i.meal!])).values()].sort((a, b) => a.date.localeCompare(b.date));

  return (
    <div className="space-y-4">
      <p className="text-sm text-stone-500"><Trans>Guessed from when you ticked things off. Always go by the date on the pack.</Trans></p>
      <ErrorText error={error ?? keep.error} />
      {toEat.length === 0 && <p className="py-4 text-center text-stone-500"><Trans>Nothing needs eating soon.</Trans></p>}
      {groupByDay(toEat).map((g) => (
        <section key={g.title}>
          <Heading>{g.title}</Heading>
          <ul className="divide-y divide-stone-100 overflow-hidden rounded-2xl bg-surface ring-1 ring-stone-100">
            {g.items.map((i) => (
              <li key={`${i.source}-${i.id}`} className="flex items-center gap-1 pr-1">
                <button type="button" onClick={() => setChosen(i)} className="min-w-0 flex-1 py-2 pl-3 text-left">
                  <span className="block truncate font-medium">{upperFirst(i.name)}</span>
                  <span className="block text-xs text-stone-500">{whyText(i)}</span>
                  {i.meal && <span className="block text-xs text-stone-500"><Trans>{i.meal.title} isn't until {dayInSentence(i.meal.date)}</Trans></span>}
                </button>
                <Button type="button" variant="ghost" className="shrink-0 gap-1.5 px-3" aria-label={t`${upperFirst(i.name)} is used up`} onClick={() => onUsed(i)}>
                  <Check className="size-4" /> <Trans>Used</Trans>
                </Button>
              </li>
            ))}
          </ul>
        </section>
      ))}
      {covered.length > 0 && (
        <section>
          <Heading><Trans>Already in a meal</Trans></Heading>
          <div className="space-y-1 rounded-2xl bg-surface p-3 ring-1 ring-stone-100">
            {meals.map((meal) => (
              <p key={meal.id} className="flex items-start gap-1.5 text-sm text-herb dark:text-leaf">
                <Leaf className="mt-0.5 size-4 shrink-0" />
                <span>
                  {upperFirst(joinNames(covered.filter((i) => i.meal!.id === meal.id).map((i) => lowerFirst(i.name))))}: {meal.title}, {dayInSentence(meal.date)}
                </span>
              </p>
            ))}
            <p className="text-xs text-stone-500"><Trans>These clear themselves once the meal has passed.</Trans></p>
          </div>
        </section>
      )}
      {hidden.length > 0 && (
        <section>
          <Heading><Trans>Never shown</Trans></Heading>
          <div className="flex flex-wrap gap-2">
            {hidden.map((name) => (
              <button key={name} type="button" onClick={() => keep.mutate({ name, hidden: false })} aria-label={t`Show ${name} again`} className="inline-flex items-center gap-1 rounded-full bg-brand-50 px-3 py-1.5 text-sm text-brand-700 ring-1 ring-brand-100">
                <Plus className="size-3.5" /> {upperFirst(name)}
              </button>
            ))}
          </div>
        </section>
      )}
      {(removed.length > 0 || fresh.length > 0) && (
        // Stays in view while the list scrolls, so there is time to undo. It reaches over the sheet's bottom padding.
        <div className="sticky bottom-[calc(env(safe-area-inset-bottom)*-1-1rem)] -mb-[calc(env(safe-area-inset-bottom)+1rem)] space-y-2 bg-cream pt-2 pb-[calc(env(safe-area-inset-bottom)+1rem)]">
          {removed.length > 0 && (
            <div role="status" className="flex items-center gap-3 rounded-2xl bg-ink px-4 py-1.5 text-sm text-cream">
              <span className="min-w-0 flex-1 truncate">{removed.length === 1 ? t`${upperFirst(removed[0].name)} used up` : plural(removed.length, { one: "# thing used up", other: "# things used up" })}</span>
              <button type="button" className="shrink-0 px-2 py-2 font-semibold text-saffron dark:text-brand-600" onClick={onUndo}><Trans>Undo</Trans></button>
            </div>
          )}
          {fresh.length > 0 && (
            <Button type="button" className="w-full" onClick={() => navigate(findMealPath(fresh))}>
              <UtensilsCrossed className="size-4" /> {fresh.length === 1 ? t`Find a meal that uses this` : t`Find a meal that uses these`}
            </Button>
          )}
        </div>
      )}

      <Sheet open={!!chosen} onClose={() => setChosen(null)} title={chosen ? upperFirst(chosen.name) : ""}>
        {chosen && (
          <ItemActions
            item={chosen}
            onUsed={() => { onUsed(chosen); setChosen(null); }}
            onDeal={(how) => { onDeal(chosen, how); setChosen(null); }}
            onFind={() => navigate(findMealPath([chosen]))}
            onDays={(days) => keep.mutate({ name: chosen.keepName, days })}
            onHide={() => { keep.mutate({ name: chosen.keepName, hidden: true }); setChosen(null); }}
          />
        )}
      </Sheet>
    </div>
  );
}

/** What to do about one thing, and how long it keeps from now on. */
function ItemActions({ item, onUsed, onDeal, onFind, onDays, onHide }: {
  item: UseSoonItem;
  onUsed: () => void;
  onDeal: (how: "snooze" | "freeze") => void;
  onFind: () => void;
  onDays: (days: number) => void;
  onHide: () => void;
}) {
  const features = useFeatures();
  const [days, setDays] = useState(item.keepDays);
  const change = (next: number) => {
    setDays(next);
    onDays(next);
  };
  const today = todayIso();
  const longDate = (iso: string) => parseDay(iso).toLocaleDateString(dateLocale(), { weekday: "long", day: "numeric", month: "long" });
  // Cooked meals are all kept under one name.
  const keepName = item.recipeId ? t`leftovers` : lowerFirst(item.keepName);
  return (
    <div className="space-y-4">
      <p className="text-stone-700">
        {item.source === "shopping" ? (item.shopName ? t`Bought on ${longDate(item.since)} at ${item.shopName}.` : t`Bought on ${longDate(item.since)}.`) : t`In the fridge since ${longDate(item.since)}.`}{" "}
        {item.bestBy < today ? t`It may be past its best, so check it first.` : item.bestBy === today ? t`Probably best eaten today.` : t`Probably best eaten by ${longDate(item.bestBy)}.`}
      </p>
      <div className="grid gap-2">
        <Button type="button" onClick={onUsed}><Check className="size-4" /> <Trans>Used it up</Trans></Button>
        {features.freezer && <Button type="button" variant="secondary" onClick={() => onDeal("freeze")}><Snowflake className="size-4" /> <Trans>Put it in the freezer</Trans></Button>}
        <Button type="button" variant="secondary" onClick={() => onDeal("snooze")}><Clock className="size-4" /> <Trans>Still fine, ask me in 2 days</Trans></Button>
        {!item.recipeId && <Button type="button" variant="secondary" onClick={onFind}><UtensilsCrossed className="size-4" /> <Trans>Find a meal that uses it</Trans></Button>}
      </div>
      <div className="flex items-center gap-1 rounded-2xl bg-surface py-2 pr-1 pl-4 ring-1 ring-stone-100">
        <div className="min-w-0 flex-1">
          <div className="font-medium">{item.recipeId ? t`How long ${keepName} keep` : t`How long ${keepName} should last`}</div>
          <div className="text-xs text-stone-500"><Trans>Remembered for next time</Trans></div>
        </div>
        <IconButton type="button" aria-label={t`One day less`} disabled={days <= 1} className="disabled:opacity-40" onClick={() => change(days - 1)}><Minus className="size-4" /></IconButton>
        <span aria-live="polite" className="w-16 text-center font-medium"><Plural value={days} one="# day" other="# days" /></span>
        <IconButton type="button" aria-label={t`One day more`} disabled={days >= 60} className="disabled:opacity-40" onClick={() => change(days + 1)}><Plus className="size-4" /></IconButton>
      </div>
      <Button type="button" variant="ghost" className="w-full" onClick={onHide}><Trans>Never show {keepName} here</Trans></Button>
    </div>
  );
}
