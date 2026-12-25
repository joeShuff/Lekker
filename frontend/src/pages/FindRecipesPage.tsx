import { useMemo, useRef, useState, type FormEvent } from "react";
import { Link, useSearchParams } from "react-router";
import { ChefHat, Clock, Plus, Search, X } from "lucide-react";
import { useFeatures, useIngredients, useRecipes, useRecipeUses } from "../api/hooks";
import { useStock } from "../api/stock";
import { Photo } from "../components/Photo";
import { BackLink, Empty, ErrorText, Input, PageHeader, Spinner } from "../components/ui";
import { coveredBy, matchRecipes, readHaves, writeHaves, type Have, type Match } from "../lib/haves";
import { matchSuggestions, nameForms } from "../lib/quickAdd";
import { formatMinutes } from "../lib/time";

/** "cream, thyme, stock and 3 more" */
function shortList(names: string[], max = 4) {
  if (names.length <= max + 1) return names.join(", ");
  return `${names.slice(0, max).join(", ")} and ${names.length - max} more`;
}

/** Say what's in the kitchen, and see which recipes use the most of it. */
export function FindRecipesPage() {
  const recipes = useRecipes();
  const uses = useRecipeUses();
  const library = useIngredients();
  const features = useFeatures();
  const stock = useStock();
  const [params, setParams] = useSearchParams();
  const haves = useMemo(() => readHaves(params), [params]);
  const [text, setText] = useState("");
  const input = useRef<HTMLInputElement>(null);

  // Only what a recipe uses can find one.
  const usable = useMemo(() => {
    const ids = new Set(uses.data?.flatMap((u) => [...u.needed, ...u.optional]));
    return (library.data ?? []).filter((i) => ids.has(i.id)).map((i) => ({ ...i, score: i.usageCount }));
  }, [library.data, uses.data]);
  const matches = useMemo(
    () => matchRecipes(haves, recipes.data ?? [], uses.data ?? [], library.data ?? []),
    [haves, recipes.data, uses.data, library.data],
  );

  const typed = text.trim().toLowerCase();
  const options = useMemo(() => {
    if (!typed) return [];
    const single = matchSuggestions(usable, typed).matches
      .filter((i) => !haves.includes(i.id))
      .map((i) => ({ have: i.id as Have, label: i.name, detail: "" }));
    const kinds = haves.includes(typed) ? [] : coveredBy(typed, usable);
    if (kinds.length < 2) return single;
    const any = { have: typed as Have, label: `Any ${typed}`, detail: shortList(kinds.map((k) => k.name), 3) };
    // An ingredient with exactly this name is the likelier pick.
    const forms = nameForms(typed);
    const exact = single.filter((o) => forms.includes(o.label.toLowerCase()));
    return [...exact, any, ...single.filter((o) => !exact.includes(o))];
  }, [typed, usable, haves]);
  const stored = useMemo(() => {
    const ids = new Set(stock.data?.map((s) => s.ingredientId));
    return usable.filter((i) => ids.has(i.id) && !haves.includes(i.id));
  }, [stock.data, usable, haves]);

  // Replaces the address, so Back leaves the page rather than undoing each pick.
  const change = (next: Have[]) => setParams(writeHaves(next), { replace: true });
  const pick = (have: Have) => {
    change([...haves, have]);
    setText("");
    input.current?.focus();
  };
  const submit = (e: FormEvent) => {
    e.preventDefault();
    if (options.length) pick(options[0].have);
  };
  const nameOf = (have: Have) => (typeof have === "string" ? `Any ${have}` : library.data?.find((i) => i.id === have)?.name ?? "…");

  const pending = recipes.isPending || uses.isPending || library.isPending;
  const error = recipes.error ?? uses.error ?? library.error;
  const groups = haves.map((_, i) => haves.length - i).map((n) => [n, matches.filter((m) => m.uses === n)] as const).filter(([, m]) => m.length);

  return (
    <>
      <PageHeader title="What can I make?" back={<BackLink to="/recipes" />} />
      <div className="space-y-3 px-4 pb-4">
        <form className="relative" onSubmit={submit}>
          <Search className="pointer-events-none absolute top-3 left-3 size-5 text-stone-400" />
          <Input ref={input} className="pl-10" placeholder="Add something you have" aria-label="Add something you have" autoComplete="off" value={text} onChange={(e) => setText(e.target.value)} />
        </form>

        {typed && !pending && (
          options.length ? (
            <ul className="divide-y divide-stone-100 overflow-hidden rounded-2xl bg-surface ring-1 ring-stone-100">
              {options.map((o) => (
                <li key={o.have}>
                  {/* preventDefault on pointer down keeps the input focused, so the keyboard stays up. */}
                  <button type="button" onPointerDown={(e) => e.preventDefault()} onClick={() => pick(o.have)} className="flex w-full items-center gap-3 px-4 py-2.5 text-left active:bg-stone-50">
                    <Plus className="size-4 shrink-0 text-brand-600" />
                    <span className="min-w-0">
                      <span className="block truncate">{o.label}</span>
                      {o.detail && <span className="block truncate text-xs text-stone-500">{o.detail}</span>}
                    </span>
                  </button>
                </li>
              ))}
            </ul>
          ) : (
            <p className="px-1 text-sm text-stone-500">{haves.length ? "No other ingredient in your recipes matches that." : "None of your recipes use that."}</p>
          )
        )}

        {haves.length > 0 && (
          <div className="flex flex-wrap items-center gap-2">
            {haves.map((h) => (
              <button key={h} type="button" aria-label={`Remove ${nameOf(h)}`} onClick={() => change(haves.filter((x) => x !== h))} className="inline-flex items-center gap-1 rounded-full bg-brand-600 py-1.5 pr-2 pl-3 text-sm text-white">
                {nameOf(h)} <X className="size-4" />
              </button>
            ))}
            {haves.length > 1 && <button type="button" className="px-1 text-sm text-stone-500 underline" onClick={() => change([])}>Clear</button>}
          </div>
        )}

        {features.freezer && !typed && stored.length > 0 && (
          <section className="space-y-1.5">
            <h2 className="px-1 text-xs font-semibold tracking-wide text-stone-500 uppercase">In your storage</h2>
            <div className="flex flex-wrap gap-2">
              {stored.map((i) => (
                <button key={i.id} type="button" onClick={() => change([...haves, i.id])} className="inline-flex items-center gap-1 rounded-full bg-brand-50 px-3 py-1.5 text-sm text-brand-700 ring-1 ring-brand-100">
                  <Plus className="size-3.5" /> {i.name}
                </button>
              ))}
            </div>
          </section>
        )}

        <ErrorText error={error} />
        {pending ? !error && <Spinner /> : haves.length === 0 ? !typed && (
          <Empty icon={<ChefHat className="size-10" />} title="What needs using up?">
            <p className="text-sm">Add a few things you have, and the recipes that use the most of them come first.</p>
          </Empty>
        ) : matches.length === 0 ? (
          <Empty icon={<ChefHat className="size-10" />} title="No recipes use that" />
        ) : (
          groups.map(([n, found]) => (
            <section key={n} className="space-y-2">
              {haves.length > 1 && (
                <h2 className="px-1 text-xs font-semibold tracking-wide text-stone-500 uppercase">
                  {n === haves.length ? `Uses ${n === 2 ? "both" : `all ${n}`}` : `Uses ${n} of ${haves.length}`}
                </h2>
              )}
              <ul className="space-y-2">
                {found.map((m) => <li key={m.recipe.id}><MatchRow match={m} /></li>)}
              </ul>
            </section>
          ))
        )}
        {matches.length > 0 && library.data?.some((i) => i.bulkStored) && (
          <p className="px-1 text-xs text-stone-500">Optional ingredients and ones you store in bulk aren't listed as needed.</p>
        )}
      </div>
    </>
  );
}

function MatchRow({ match: { recipe, used, missing } }: { match: Match }) {
  return (
    <Link to={`/recipes/${recipe.id}`} className="flex overflow-hidden rounded-2xl bg-surface shadow-sm ring-1 ring-stone-100">
      <Photo id={recipe.coverPhotoId} thumb className="w-24 shrink-0 self-stretch" />
      <div className="min-w-0 flex-1 space-y-1 p-3">
        <div className="flex items-start gap-2">
          <span className="line-clamp-2 flex-1 leading-tight font-medium">{recipe.name}</span>
          {!!recipe.totalMinutes && (
            <span className="flex shrink-0 items-center gap-1 text-xs text-stone-500"><Clock className="size-3" /> {formatMinutes(recipe.totalMinutes)}</span>
          )}
        </div>
        <p className="text-sm text-brand-700">Uses {shortList(used)}</p>
        <p className="text-sm text-stone-500">{missing.length ? `Also needs ${shortList(missing)}` : "Needs nothing else"}</p>
      </div>
    </Link>
  );
}
