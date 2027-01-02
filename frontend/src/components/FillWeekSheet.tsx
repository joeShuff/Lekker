import { useMemo, useState } from "react";
import { Clock, Lock, LockOpen, RefreshCw, Snowflake, Sparkles, X } from "lucide-react";
import { useFeatures, useRecipes } from "../api/hooks";
import { useAddMeals, useSuggestMeals } from "../api/plan";
import type { Meal, NightKind, SuggestedMeal } from "../api/types";
import { dayLabel, dayRange, parseDay, shortDate } from "../lib/dates";
import { formatMinutes, todayIso } from "../lib/time";
import { Photo } from "./Photo";
import { Sheet } from "./Sheet";
import { Button, Chip, ErrorText, Field, IconButton, Input, Select, cx } from "./ui";

export const nightLabels: Record<NightKind, string> = { normal: "Normal", quick: "Quick", free: "Free", visitors: "Visitors", out: "Out" };

/** Marks the recipes that are a dinner. Only those are suggested, so it isn't a tag to choose. */
const DINNER_TAG = "dinner";

const OPTIONS_KEY = "lekker.fillWeek";

/** How many old favourites and freezer portions to use, remembered on this device. */
function savedOptions(): { favourites: number; portions: number } {
  const fallback = { favourites: 1, portions: 2 };
  try {
    return { ...fallback, ...JSON.parse(localStorage.getItem(OPTIONS_KEY) ?? "{}") };
  } catch {
    return fallback;
  }
}

/** Why a dinner was suggested, in a few words. */
export function reasonText(s: SuggestedMeal, today = todayIso()): string {
  const day = (iso: string) =>
    parseDay(iso).toLocaleDateString("en-GB", iso.slice(0, 4) === today.slice(0, 4) ? { day: "numeric", month: "long" } : { month: "long", year: "numeric" });
  switch (s.reason) {
    case "freezer":
      return `From the freezer, put away ${day(s.frozenOn!)}`;
    case "favourite":
      return `Old favourite: had ${s.timesEaten} times, last in ${parseDay(s.lastEaten!).toLocaleDateString("en-GB", { month: "long", year: "numeric" })}`;
    case "new":
      return "You haven't had this yet";
    default:
      return `Regular, last had ${day(s.lastEaten!)}`;
  }
}

/** The tags that can still be added to a night with [chosen], and how many dinners have them all. */
export function tagChoices(dinners: string[][], chosen: string[]): [tag: string, dinners: number][] {
  const counts = new Map<string, number>();
  for (const tags of dinners) {
    if (!chosen.every((t) => tags.includes(t))) continue;
    for (const t of tags) if (t !== DINNER_TAG && !chosen.includes(t)) counts.set(t, (counts.get(t) ?? 0) + 1);
  }
  return [...counts].sort(([a], [b]) => a.localeCompare(b));
}

/** Suggests a dinner for each empty night. Nothing joins the plan until it's accepted. */
export function FillWeekSheet({ open, onClose, start, days, meals }: {
  open: boolean;
  onClose: () => void;
  start: string;
  days: number;
  /** What's planned already, so those nights are left alone. */
  meals: Meal[];
}) {
  return (
    <Sheet open={open} onClose={onClose} tall title="Fill my week">
      {open && <FillWeek start={start} days={days} meals={meals} onDone={onClose} />}
    </Sheet>
  );
}

function FillWeek({ start, days, meals, onDone }: { start: string; days: number; meals: Meal[]; onDone: () => void }) {
  const features = useFeatures();
  const today = todayIso();
  const suggest = useSuggestMeals();
  const add = useAddMeals();
  const planned = new Set(meals.filter((m) => m.slot === "dinner").map((m) => m.date));
  const nights = dayRange(start, days).filter((d) => d >= today && !planned.has(d));
  const [kinds, setKinds] = useState<Record<string, NightKind>>({});
  const [tags, setTags] = useState<Record<string, string[]>>({});
  const recipes = useRecipes();
  const dinners = useMemo(() => (recipes.data ?? []).map((r) => r.tags).filter((t) => t.includes(DINNER_TAG)), [recipes.data]);
  const [options, setOptions] = useState(savedOptions);
  const [picks, setPicks] = useState<Record<string, SuggestedMeal> | null>(null);
  const [locked, setLocked] = useState<Set<string>>(new Set());
  const [servings, setServings] = useState<Record<string, string>>({});
  /** Turned down since the sheet was opened, so they don't come straight back. */
  const [avoid, setAvoid] = useState<{ recipes: number[]; stock: number[] }>({ recipes: [], stock: [] });
  /** Nights left empty on purpose. */
  const [removed, setRemoved] = useState<Set<string>>(new Set());

  const kind = (d: string) => kinds[d] ?? "normal";
  const open = nights.filter((d) => kind(d) !== "out" && !removed.has(d));
  const chosen = open.flatMap((d) => (picks?.[d] ? [picks[d]] : []));

  const changeOptions = (change: Partial<typeof options>) => {
    const next = { ...options, ...change };
    setOptions(next);
    localStorage.setItem(OPTIONS_KEY, JSON.stringify(next));
  };

  /** Asks for dinners on [dates], fitting them round the ones that are staying. */
  const ask = (dates: string[], turnedDown = avoid, seed = 0) => {
    const staying = chosen.filter((s) => !dates.includes(s.date));
    suggest.mutate(
      {
        nights: dates.map((date) => ({ date, kind: kind(date), tags: tags[date] })),
        keep: staying.map(({ date, recipeId, stockItemId }) => ({ date, recipeId, stockItemId })),
        avoidRecipes: turnedDown.recipes,
        avoidStock: turnedDown.stock,
        ...options,
        freezer: features.freezer,
        seed,
      },
      {
        onSuccess: (found) => {
          setPicks(Object.fromEntries([...staying, ...found].map((s) => [s.date, s])));
          setServings((old) => {
            const next = { ...old };
            for (const s of found) next[s.date] = String(kind(s.date) === "visitors" ? Math.max(6, s.servings) : s.servings);
            return next;
          });
        },
      },
    );
  };

  const swap = (s: SuggestedMeal) => {
    const next = s.stockItemId
      ? { ...avoid, stock: [...avoid.stock, s.stockItemId] }
      : { ...avoid, recipes: [...avoid.recipes, s.recipeId!] };
    setAvoid(next);
    ask([s.date], next);
  };

  const toggleLock = (date: string) =>
    setLocked((old) => {
      const next = new Set(old);
      if (!next.delete(date)) next.add(date);
      return next;
    });

  const accept = () =>
    add.mutate(
      chosen.map((s) => ({
        date: s.date,
        slot: "dinner" as const,
        recipeId: s.stockItemId ? null : s.recipeId,
        stockItemId: s.stockItemId,
        servings: parseInt(servings[s.date]) || s.servings,
      })),
      { onSuccess: onDone },
    );

  if (nights.length === 0) return <p className="text-stone-500">Every night here already has a dinner.</p>;

  if (!picks) {
    return (
      <div className="flex min-h-0 flex-1 flex-col gap-3">
        <p className="shrink-0 text-sm text-stone-500">What sort of night is each one? Quick nights get something fast{features.freezer && " or from the freezer"}. Free nights get a bigger cook.</p>
        <ul className="min-h-0 flex-1 space-y-2 overflow-y-auto overscroll-contain">
          {nights.map((d) => (
            <li key={d} className="rounded-2xl bg-surface p-3 ring-1 ring-stone-100">
              <div className="font-medium">{dayLabel(d, today)} <span className="font-normal text-stone-500">{shortDate(d)}</span></div>
              <div role="group" aria-label={`${dayLabel(d, today)} ${shortDate(d)}`} className="mt-2 flex flex-wrap gap-1">
                {(Object.keys(nightLabels) as NightKind[]).map((k) => (
                  <Chip key={k} className="px-2.5" active={kind(d) === k} aria-pressed={kind(d) === k} onClick={() => setKinds({ ...kinds, [d]: k })}>{nightLabels[k]}</Chip>
                ))}
              </div>
              {kind(d) !== "out" && (
                <NightTags name={`${dayLabel(d, today)} ${shortDate(d)}`} dinners={dinners} chosen={tags[d] ?? []} onChange={(next) => setTags({ ...tags, [d]: next })} />
              )}
            </li>
          ))}
        </ul>
        <div className="grid shrink-0 auto-cols-fr grid-flow-col gap-2">
          <Field label="Old favourites a week">
            <Select value={options.favourites} onChange={(e) => changeOptions({ favourites: Number(e.target.value) })}>
              {[0, 1, 2, 3].map((n) => <option key={n} value={n}>{n === 0 ? "None" : n}</option>)}
            </Select>
          </Field>
          {features.freezer && (
            <Field label="Freezer portions a night">
              <Select value={options.portions} onChange={(e) => changeOptions({ portions: Number(e.target.value) })}>
                {[1, 2, 3, 4, 5, 6].map((n) => <option key={n} value={n}>{n}</option>)}
              </Select>
            </Field>
          )}
        </div>
        <ErrorText error={suggest.error} />
        <Button className="w-full shrink-0" busy={suggest.isPending} disabled={open.length === 0} onClick={() => ask(open)}>
          <Sparkles className="size-4" /> Suggest dinners
        </Button>
      </div>
    );
  }

  const unlocked = open.filter((d) => !locked.has(d));
  return (
    <div className="flex min-h-0 flex-1 flex-col gap-3">
      <ul className="min-h-0 flex-1 space-y-2 overflow-y-auto overscroll-contain">
        {nights.map((d) => {
          const s = open.includes(d) ? picks[d] : undefined;
          return (
            <li key={d} className="rounded-2xl bg-surface p-3 ring-1 ring-stone-100">
              <div className="flex items-baseline gap-2 text-sm">
                <span className="font-semibold">{dayLabel(d, today)}</span>
                <span className="text-stone-500">{shortDate(d)}</span>
                {kind(d) !== "normal" && <span className="text-stone-500">· {nightLabels[kind(d)]}</span>}
                {kind(d) !== "out" && !!tags[d]?.length && <span className="min-w-0 text-stone-500">· {tags[d].join(", ")}</span>}
              </div>
              {s ? (
                <>
                  <div className="mt-2 flex gap-3">
                    <Photo id={s.coverPhotoId} thumb className="size-14 shrink-0 rounded-xl" />
                    <div className="min-w-0 flex-1">
                      <div className="font-medium">{s.title}</div>
                      <div className="text-xs text-stone-500">{reasonText(s, today)}</div>
                      <div className="mt-0.5 flex flex-wrap gap-x-2 text-xs text-stone-500">
                        {s.stockItemId ? (
                          <span className="inline-flex items-center gap-1 text-sky-700"><Snowflake className="size-3" /> {s.servings} portions</span>
                        ) : s.totalMinutes ? (
                          <span className="inline-flex items-center gap-1"><Clock className="size-3" /> {formatMinutes(s.totalMinutes)}{s.slowCooked && ", start it earlier in the day"}</span>
                        ) : null}
                      </div>
                    </div>
                  </div>
                  <div className="mt-1 flex items-center justify-end gap-1">
                    {kind(d) === "visitors" && (
                      <label className="mr-auto flex items-center gap-2 text-sm text-stone-600">
                        Servings
                        <Input className="w-16 py-1.5" inputMode="numeric" value={servings[d] ?? ""} onChange={(e) => setServings({ ...servings, [d]: e.target.value })} />
                      </label>
                    )}
                    <Button variant="ghost" className="px-3 py-2" disabled={suggest.isPending || locked.has(d)} onClick={() => swap(s)}>
                      <RefreshCw className="size-4" /> Swap
                    </Button>
                    <IconButton aria-label={locked.has(d) ? `Unlock ${s.title}` : `Lock ${s.title}`} aria-pressed={locked.has(d)} className={cx(locked.has(d) && "bg-brand-50")} onClick={() => toggleLock(d)}>
                      {locked.has(d) ? <Lock className="size-4" /> : <LockOpen className="size-4" />}
                    </IconButton>
                    <IconButton aria-label={`Remove ${s.title}`} onClick={() => { setRemoved(new Set(removed).add(d)); setLocked((old) => new Set([...old].filter((x) => x !== d))); }}>
                      <X className="size-4" />
                    </IconButton>
                  </div>
                </>
              ) : (
                <div className="mt-1 flex items-center justify-between gap-2 text-sm text-stone-500">
                  {kind(d) === "out" ? "Eating out" : removed.has(d) ? "Left empty" : "Nothing left that fits this night"}
                  {removed.has(d) && (
                    <Button variant="ghost" className="px-3 py-1.5" onClick={() => {
                      setRemoved(new Set([...removed].filter((x) => x !== d)));
                      // Trying again while it was empty dropped its suggestion.
                      if (!picks[d]) ask([d]);
                    }}>Undo</Button>
                  )}
                </div>
              )}
            </li>
          );
        })}
      </ul>
      <ErrorText error={suggest.error ?? add.error} />
      <div className="grid shrink-0 grid-cols-2 gap-2">
        <Button variant="secondary" onClick={() => { setPicks(null); setLocked(new Set()); setRemoved(new Set()); }}>Change nights</Button>
        <Button variant="secondary" busy={suggest.isPending} disabled={unlocked.length === 0} onClick={() => ask(unlocked, avoid, 1 + Math.floor(Math.random() * 1_000_000))}>
          Try again
        </Button>
      </div>
      <Button className="w-full shrink-0" busy={add.isPending} disabled={chosen.length === 0 || suggest.isPending} onClick={accept}>
        Add {chosen.length} {chosen.length === 1 ? "dinner" : "dinners"} to the plan
      </Button>
    </div>
  );
}

/** The tags a night's dinner must have. Only offers ones that leave at least one dinner. */
function NightTags({ name, dinners, chosen, onChange }: { name: string; dinners: string[][]; chosen: string[]; onChange: (tags: string[]) => void }) {
  const choices = tagChoices(dinners, chosen);
  if (!choices.length && !chosen.length) return null;
  return (
    <div className="mt-2 flex flex-wrap items-center gap-1">
      {chosen.map((t) => (
        <Chip key={t} active className="inline-flex max-w-full items-center gap-1 px-2.5" aria-label={`Remove ${t} from ${name}`} onClick={() => onChange(chosen.filter((x) => x !== t))}>
          <span className="truncate">{t}</span> <X className="size-3.5 shrink-0" />
        </Chip>
      ))}
      {choices.length > 0 && (
        <select
          aria-label={`Add a tag to ${name}`}
          className="max-w-full rounded-full border border-dashed border-stone-300 bg-surface px-2.5 py-1 text-sm text-stone-600"
          value=""
          onChange={(e) => onChange([...chosen, e.target.value])}
        >
          <option value="" disabled>Add a tag</option>
          {choices.map(([t, n]) => <option key={t} value={t}>{t} ({n})</option>)}
        </select>
      )}
    </div>
  );
}
