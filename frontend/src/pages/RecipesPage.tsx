import { useMemo, useState } from "react";
import { Link } from "react-router";
import { BookOpen, Clock, Download, History, Plus, Search } from "lucide-react";
import { useRecipes, useRecipeTags } from "../api/hooks";
import { useLastEaten } from "../api/plan";
import { Photo } from "../components/Photo";
import { RecipeTabs } from "../components/RecipeTabs";
import { Chip, Empty, ErrorText, Input, PageHeader, Spinner } from "../components/ui";
import { ago, formatMinutes } from "../lib/time";

export function RecipesPage() {
  const recipes = useRecipes();
  const tags = useRecipeTags();
  const [query, setQuery] = useState("");
  const [tag, setTag] = useState<string | null>(null);
  const lastEaten = useLastEaten();
  const [sort, setSort] = useState<"name" | "eaten">("name");

  const filtered = useMemo(() => {
    const q = query.trim().toLowerCase();
    const matches = (recipes.data ?? []).filter(
      (r) =>
        (!q || r.name.toLowerCase().includes(q) || r.tags.some((t) => t.includes(q)) || r.description?.toLowerCase().includes(q)) &&
        (!tag || r.tags.includes(tag)),
    );
    if (sort === "name") return matches;
    // Longest since eaten first; ones never eaten go at the end.
    const last = (id: number) => lastEaten.data?.get(id) ?? "9999";
    return [...matches].sort((a, b) => last(a.id).localeCompare(last(b.id)));
  }, [recipes.data, query, tag, sort, lastEaten.data]);

  return (
    <>
      <PageHeader
        title="Recipes"
        actions={
          <>
          <Link to="/import" aria-label="Import" className="inline-flex size-10 items-center justify-center rounded-full text-brand-700 hover:bg-brand-50">
            <Download className="size-5" />
          </Link>
          <Link to="/recipes/new" className="inline-flex items-center gap-1 rounded-xl bg-brand-600 px-4 py-2.5 text-sm font-medium text-white">
            <Plus className="size-4" /> New
          </Link>
          </>
        }
      />
      <div className="space-y-3 px-4">
        <RecipeTabs />
        <div className="relative">
          <Search className="pointer-events-none absolute top-3 left-3 size-5 text-stone-400" />
          <Input className="pl-10" placeholder="Search recipes" value={query} onChange={(e) => setQuery(e.target.value)} />
        </div>
        {!!tags.data?.length && (
          <div className="-mx-4 flex gap-2 overflow-x-auto px-4 pb-1">
            <Chip active={!tag} onClick={() => setTag(null)}>All</Chip>
            {tags.data.map((t) => (
              <Chip key={t.tag} active={tag === t.tag} onClick={() => setTag(tag === t.tag ? null : t.tag)}>{t.tag}</Chip>
            ))}
          </div>
        )}
        <div className="flex items-center gap-2 text-sm text-stone-600">
          Sort by
          <Chip active={sort === "name"} onClick={() => setSort("name")}>Name</Chip>
          <Chip active={sort === "eaten"} onClick={() => setSort("eaten")}>Longest since eaten</Chip>
        </div>
        <ErrorText error={recipes.error} />
        {recipes.isPending ? (
          <Spinner />
        ) : filtered.length === 0 ? (
          <Empty icon={<BookOpen className="size-10" />} title={recipes.data?.length ? "Nothing matches" : "No recipes yet"}>
            <p className="text-sm">Add your first recipe, or import them from Tandoor in household settings.</p>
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
                  {lastEaten.data?.has(r.id) && (
                    <div className="mt-0.5 flex items-center gap-1 text-xs text-stone-500">
                      <History className="size-3" /> Eaten {ago(lastEaten.data.get(r.id)!)}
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
