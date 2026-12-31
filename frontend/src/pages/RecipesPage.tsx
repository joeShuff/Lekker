import { t } from "@lingui/core/macro";
import { Trans } from "@lingui/react/macro";
import { useMemo, useState } from "react";
import { Link } from "react-router";
import { BookOpen, ChefHat, ChevronRight, Clock, Download, History, Plus, Search } from "lucide-react";
import { useIngredients, useRecipes, useRecipeTags, useRecipeUses } from "../api/hooks";
import { useLastEaten } from "../api/plan";
import type { RecipeSummary } from "../api/types";
import { Photo } from "../components/Photo";
import { Chip, Empty, ErrorText, Input, PageHeader, Spinner } from "../components/ui";
import { ago, formatMinutes } from "../lib/time";

export function RecipesPage() {
  const recipes = useRecipes();
  const tags = useRecipeTags();
  const [query, setQuery] = useState("");
  const [tag, setTag] = useState<string | null>(null);
  const lastEaten = useLastEaten();
  const [sort, setSort] = useState<"name" | "eaten">("name");

  const uses = useRecipeUses();
  const ingredients = useIngredients();
  const q = query.trim().toLowerCase();

  /** The ingredients that match the search, for each recipe that uses any. */
  const found = useMemo(() => {
    const names = new Map(ingredients.data?.filter((i) => q && [i.name, i.pluralName].some((n) => n?.toLowerCase().includes(q))).map((i) => [i.id, i.name]));
    const byRecipe = new Map<number, string[]>();
    for (const u of uses.data ?? []) {
      const has = [...u.needed, ...u.optional].flatMap((id) => names.get(id) ?? []);
      if (has.length) byRecipe.set(u.recipeId, has);
    }
    return byRecipe;
  }, [q, uses.data, ingredients.data]);

  const filtered = useMemo(() => {
    const byText = (r: RecipeSummary) => r.name.toLowerCase().includes(q) || r.tags.some((t) => t.includes(q)) || !!r.description?.toLowerCase().includes(q);
    const tagged = (recipes.data ?? []).filter((r) => !tag || r.tags.includes(tag));
    // Recipes that only have it as an ingredient come after those about it.
    const matches = q ? [...tagged.filter(byText), ...tagged.filter((r) => !byText(r) && found.has(r.id))] : tagged;
    if (sort === "name") return matches;
    // Longest since eaten first; ones never eaten go at the end.
    const last = (id: number) => lastEaten.data?.get(id) ?? "9999";
    return [...matches].sort((a, b) => last(a.id).localeCompare(last(b.id)));
  }, [recipes.data, q, found, tag, sort, lastEaten.data]);

  return (
    <>
      <PageHeader
        title={t`Recipes`}
        actions={
          <>
          <Link to="/import" aria-label={t`Import`} className="inline-flex size-10 items-center justify-center rounded-full text-brand-700 hover:bg-brand-50">
            <Download className="size-5" />
          </Link>
          <Link to="/recipes/new" className="inline-flex items-center gap-1 rounded-xl bg-brand-600 px-4 py-2.5 text-sm font-medium text-white">
            <Plus className="size-4" /> <Trans>New</Trans>
          </Link>
          </>
        }
      />
      <div className="space-y-3 px-4">
        <div className="relative">
          <Search className="pointer-events-none absolute top-3 left-3 size-5 text-stone-400" />
          <Input className="pl-10" placeholder={t`Search recipes and ingredients`} value={query} onChange={(e) => setQuery(e.target.value)} />
        </div>
        <Link to="/recipes/find" className="flex items-center gap-2 rounded-xl bg-brand-50 px-3 py-2.5 text-sm font-medium text-brand-700 ring-1 ring-brand-100">
          <ChefHat className="size-5" /> <span className="flex-1"><Trans>What can I make with what I have?</Trans></span> <ChevronRight className="size-4" />
        </Link>
        {!!tags.data?.length && (
          <div className="-mx-4 flex gap-2 overflow-x-auto px-4 pb-1">
            <Chip active={!tag} onClick={() => setTag(null)}><Trans>All</Trans></Chip>
            {tags.data.map((t) => (
              <Chip key={t.tag} active={tag === t.tag} onClick={() => setTag(tag === t.tag ? null : t.tag)}>{t.tag}</Chip>
            ))}
          </div>
        )}
        <div className="flex items-center gap-2 text-sm text-stone-600">
          <Trans>Sort by</Trans>
          <Chip active={sort === "name"} onClick={() => setSort("name")}><Trans>Name</Trans></Chip>
          <Chip active={sort === "eaten"} onClick={() => setSort("eaten")}><Trans>Longest since eaten</Trans></Chip>
        </div>
        <ErrorText error={recipes.error} />
        {recipes.isPending ? (
          <Spinner />
        ) : filtered.length === 0 ? (
          <Empty icon={<BookOpen className="size-10" />} title={recipes.data?.length ? t`Nothing matches` : t`No recipes yet`}>
            <p className="text-sm"><Trans>Add your first recipe, or import them from Tandoor in household settings.</Trans></p>
          </Empty>
        ) : (
          <div className="grid grid-cols-2 gap-3 sm:grid-cols-3 lg:grid-cols-4 xl:grid-cols-5">
            {filtered.map((r) => (
              <Link key={r.id} to={`/recipes/${r.id}`} className="overflow-hidden rounded-2xl bg-surface shadow-sm ring-1 ring-stone-100">
                <Photo id={r.coverPhotoId} thumb className="aspect-[4/3] w-full" />
                <div className="p-3">
                  <div className="line-clamp-2 leading-tight font-medium">{r.name}</div>
                  {!!r.totalMinutes && (
                    <div className="mt-1 flex items-center gap-1 text-xs text-stone-500">
                      <Clock className="size-3" /> {formatMinutes(r.totalMinutes)}
                    </div>
                  )}
                  {found.has(r.id) && <div className="mt-1 line-clamp-2 text-xs text-brand-700"><Trans>Has {found.get(r.id)!.join(", ")}</Trans></div>}
                  {lastEaten.data?.has(r.id) && (
                    <div className="mt-0.5 flex items-center gap-1 text-xs text-stone-500">
                      <History className="size-3" /> <Trans>Eaten {ago(lastEaten.data.get(r.id)!)}</Trans>
                    </div>
                  )}
                </div>
              </Link>
            ))}
          </div>
        )}
      </div>
    </>
  );
}
