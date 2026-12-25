import { useEffect, useState } from "react";
import { Link, useNavigate, useParams } from "react-router";
import { AlertTriangle, CheckCircle2, Loader2 } from "lucide-react";
import { useApplyImport, useChooseImportRecipe, useImportRun } from "../api/imports";
import type { ChoiceKind, ImportKind, ImportRun, Outcome, RecipeChoice, ReportItem, ReportSection } from "../api/imports";
import { shortDate } from "../lib/dates";
import { RecipePicker } from "../components/MealSheets";
import { Sheet } from "../components/Sheet";
import { BackLink, Button, Card, ErrorText, PageHeader, Spinner } from "../components/ui";

const kindWords: Record<ImportKind, { title: string; one: string; many: string }> = {
  recipes: { title: "Recipes", one: "recipe", many: "recipes" },
  meals: { title: "Meal history", one: "meal", many: "meals" },
  items: { title: "Shopping lists", one: "item", many: "items" },
  purchases: { title: "Shopping history", one: "purchase", many: "purchases" },
};

/** A kind added to the server after this copy of the app was loaded still gets a section, with a plain heading. */
const kindTitle = (kind: ImportKind) => kindWords[kind]?.title ?? "Other";

/** How each outcome reads, before (preview) and after importing. */
const outcomeWords: Record<Outcome, { preview: string; done: string }> = {
  create: { preview: "new", done: "imported" },
  update: { preview: "to replace", done: "replaced" },
  link: { preview: "already in Lekker", done: "already in Lekker" },
  skip: { preview: "imported before", done: "imported before" },
  omit: { preview: "left out", done: "left out" },
  fail: { preview: "couldn't be read", done: "failed" },
};
const outcomeOrder: Outcome[] = ["create", "update", "link", "omit", "skip", "fail"];

function summary(section: ReportSection) {
  return outcomeOrder
    .map((o) => {
      const items = section.items.filter((i) => i.outcome === o);
      if (items.length === 0) return null;
      const applied = items.every((i) => i.applied);
      return `${items.length} ${applied ? outcomeWords[o].done : outcomeWords[o].preview}`;
    })
    .filter(Boolean)
    .join(", ");
}

/** Something importing this kind would still add or change. */
function hasWork(section: ReportSection | undefined) {
  return !!section && section.items.some((i) => !i.applied && (i.outcome === "create" || i.outcome === "update"));
}

function itemLink(kind: ImportKind, item: ReportItem) {
  return kind === "recipes" && item.lekkerId ? `/recipes/${item.lekkerId}` : null;
}

/** Whether the user can still choose what happens to this item's recipe. */
function choosable(kind: ImportKind, item: ReportItem) {
  if (item.applied || !item.sourceRecipe) return false;
  // A meal that's already in Lekker keeps its recipe, whatever is chosen.
  return kind === "recipes" ? item.outcome !== "skip" && item.outcome !== "fail" : item.outcome === "create";
}

/** The item being changed, with what it's for. */
type Choosing = { item: ReportItem; kind: ImportKind };

function Section({ section, onChoose, choose }: {
  section: ReportSection;
  onChoose: (c: Choosing) => void;
  choose: (c: RecipeChoice) => void;
}) {
  return (
    <Card className="space-y-2">
      <h2 className="font-semibold">{kindTitle(section.kind)}</h2>
      <p className="text-sm">{summary(section)}.</p>
      {outcomeOrder.map((o) => {
        const items = section.items.filter((i) => i.outcome === o);
        if (items.length === 0) return null;
        const label = items.every((i) => i.applied) ? outcomeWords[o].done : outcomeWords[o].preview;
        return (
          <details key={o} className="rounded-xl bg-stone-50 px-3 py-2 text-sm" open={o === "fail" || (o === "create" && items.length <= 5) || (o === "create" && (section.kind === "recipes" || section.kind === "items") && !items[0].applied)}>
            <summary className="cursor-pointer font-medium">
              {items.length} {label}
            </summary>
            <ul className="mt-2 space-y-2">
              {items.map((i, n) => {
                const to = itemLink(section.kind, i);
                const canChoose = choosable(section.kind, i);
                return (
                  <li key={n} className={o === "fail" ? "text-red-700" : "flex items-start gap-2"}>
                    <div className="min-w-0 flex-1">
                      {i.date && <span className="text-stone-500">{shortDate(i.date)} · </span>}
                      {to && o !== "omit" ? <Link className="underline decoration-stone-300" to={to}>{i.name}</Link> : i.name}
                      {i.reason && <span className="block text-xs text-stone-500">{i.reason}</span>}
                      {canChoose && i.suggestion && (
                        <span className="mt-1 block text-xs">
                          Already in Lekker as "{i.suggestion.name}"?{" "}
                          <button
                            type="button"
                            className="font-medium text-brand-700 underline"
                            onClick={() => choose({ sourceRecipe: i.sourceRecipe!, kind: "link", recipeId: i.suggestion!.id })}
                          >
                            Use that
                          </button>
                        </span>
                      )}
                    </div>
                    {canChoose && (
                      <button type="button" className="shrink-0 rounded-lg px-2 py-0.5 text-xs font-medium text-brand-700 ring-1 ring-brand-200" onClick={() => onChoose({ item: i, kind: section.kind })}>
                        Change
                      </button>
                    )}
                  </li>
                );
              })}
            </ul>
          </details>
        );
      })}
    </Card>
  );
}

/** Lets the user leave a recipe out, or point it (and its meals) at a recipe already in Lekker. */
function ChooseRecipeSheet({ choosing, run, onClose, choose }: {
  choosing: Choosing | null;
  run: ImportRun | undefined;
  onClose: () => void;
  choose: (c: RecipeChoice) => void;
}) {
  const [picking, setPicking] = useState(false);
  const close = () => {
    setPicking(false);
    onClose();
  };
  const source = choosing?.item.sourceRecipe;
  const sections = run?.report?.sections ?? [];
  const recipe = sections.find((s) => s.kind === "recipes")?.items.find((i) => i.sourceRecipe === source);
  const meals = sections.find((s) => s.kind === "meals")?.items.filter((i) => i.sourceRecipe === source && !i.applied).length ?? 0;
  const pick = (c: ChoiceKind) => {
    if (source) choose({ ...c, sourceRecipe: source });
    close();
  };
  const option = "block w-full rounded-xl bg-surface p-3 text-left ring-1 ring-stone-100 hover:bg-brand-50";
  const title = recipe?.name ?? choosing?.item.name ?? "";

  return (
    <Sheet open={!!choosing} onClose={close} title={picking ? "Which recipe is it?" : title} tall={picking}>
      {picking ? (
        <div className="flex min-h-0 flex-1 flex-col gap-3">
          <RecipePicker onPick={(r) => pick({ kind: "link", recipeId: r.id })} />
        </div>
      ) : (
        <div className="space-y-2">
          {meals > 0 && (
            <p className="text-sm text-stone-600">
              {choosing?.kind === "meals" && recipe == null ? `The recipe "${title}". ` : ""}
              This changes the {meals === 1 ? "meal" : `${meals} meals`} that use it too.
            </p>
          )}
          <button type="button" className={option} onClick={() => setPicking(true)}>
            <span className="font-medium">It's a recipe already in Lekker</span>
            <span className="block text-xs text-stone-500">Don't import it. Its meals use the Lekker recipe you pick.</span>
          </button>
          <button type="button" className={option} onClick={() => pick({ kind: "omit" })}>
            <span className="font-medium">Don't import it</span>
            <span className="block text-xs text-stone-500">Its meals are saved with just their title.</span>
          </button>
          {(choosing?.item.chosen || recipe?.chosen) && (
            <button type="button" className={option} onClick={() => pick({ kind: "auto" })}>
              <span className="font-medium">Undo my choice</span>
              <span className="block text-xs text-stone-500">Import it as the import would have.</span>
            </button>
          )}
        </div>
      )}
    </Sheet>
  );
}

function Progress({ run }: { run: ImportRun }) {
  const p = run.progress;
  const pct = p?.total ? Math.round((p.done / p.total) * 100) : null;
  return (
    <Card className="space-y-3">
      <p className="flex items-center gap-2 font-medium">
        <Loader2 className="size-5 animate-spin text-brand-600" />
        {p?.label ?? "Starting"}
        {p?.total ? ` · ${p.done} of ${p.total}` : ""}
      </p>
      <div className="h-2 overflow-hidden rounded-full bg-stone-100">
        <div
          className={pct == null ? "h-full w-1/3 animate-pulse rounded-full bg-brand-500" : "h-full rounded-full bg-brand-600 transition-all"}
          style={pct == null ? undefined : { width: `${pct}%` }}
        />
      </div>
      <p className="text-xs text-stone-500">It carries on if you leave this page.</p>
    </Card>
  );
}

/** One import: its progress while it runs, then what it found or did. */
export function ImportRunPage() {
  const id = Number(useParams().id);
  const run = useImportRun(id);
  const apply = useApplyImport(id);
  const choose = useChooseImportRecipe(id);
  const [choosing, setChoosing] = useState<Choosing | null>(null);
  const navigate = useNavigate();
  const r = run.data;

  // A single recipe brought in from a link opens straight away, as it always has.
  const single = r?.status === "done" && !r.preview ? r.report?.sections.find((s) => s.kind === "recipes") : undefined;
  const onlyRecipe = single && r?.report?.sections.length === 1 && single.items.length === 1 ? single.items[0] : undefined;
  useEffect(() => {
    if (onlyRecipe?.lekkerId && onlyRecipe.outcome !== "fail") navigate(`/recipes/${onlyRecipe.lekkerId}`, { replace: true });
  }, [onlyRecipe, navigate]);

  if (run.isPending) return <Spinner />;
  const sections = r?.report?.sections ?? [];
  const byKind = (k: ImportKind) => sections.find((s) => s.kind === k);
  const pendingKinds = (Object.keys(kindWords) as ImportKind[]).filter((k) => hasWork(byKind(k)));

  return (
    <>
      <PageHeader title={r ? `${r.providerName} import` : "Import"} back={<BackLink to="/import" />} />
      <div className="space-y-4 px-4 pb-6">
        <ErrorText error={run.error} />
        {r && <p className="text-sm text-stone-600">{r.actionName}</p>}
        {r?.status === "running" && <Progress run={r} />}
        {r?.status === "failed" && (
          <Card className="space-y-2">
            <p className="flex items-center gap-2 font-medium text-red-700"><AlertTriangle className="size-5" /> The import stopped</p>
            <p className="text-sm">{r.error}</p>
          </Card>
        )}
        {r?.status === "done" && (
          <p className="flex items-center gap-2 font-medium text-brand-700"><CheckCircle2 className="size-5" /> Import finished</p>
        )}
        {r?.status === "previewed" && (
          <Card className="space-y-3 bg-brand-50">
            <p className="text-sm">
              {pendingKinds.length > 0
                ? "Here's what would be imported. Nothing has changed yet."
                : "Nothing new to import: everything here is already in Lekker."}
            </p>
            {pendingKinds.length > 0 && (
              <div className="grid gap-2">
                {pendingKinds.map((k) => (
                  <Button key={k} variant="secondary" busy={apply.isPending && apply.variables?.length === 1 && apply.variables[0] === k} onClick={() => apply.mutate([k])}>
                    Import {kindWords[k].title.toLowerCase()}
                  </Button>
                ))}
                {pendingKinds.length > 1 && (
                  <Button busy={apply.isPending && (apply.variables?.length ?? 0) > 1} onClick={() => apply.mutate(pendingKinds)}>Import all</Button>
                )}
              </div>
            )}
            <ErrorText error={apply.error} />
          </Card>
        )}
        {r?.report?.warnings.map((w) => (
          <p key={w} className="rounded-xl bg-amber-50 px-3 py-2 text-sm text-amber-800">{w}</p>
        ))}
        <ErrorText error={choose.error} />
        {r?.status !== "running" && sections.map((s) => (
          <Section key={s.kind} section={s} onChoose={setChoosing} choose={(c) => choose.mutate(c)} />
        ))}
        <ChooseRecipeSheet choosing={choosing} run={r} onClose={() => setChoosing(null)} choose={(c) => choose.mutate(c)} />
        {r?.status !== "running" && r?.status !== "failed" && sections.length === 0 && (
          <p className="text-sm text-stone-600">Nothing was found to import.</p>
        )}
      </div>
    </>
  );
}
