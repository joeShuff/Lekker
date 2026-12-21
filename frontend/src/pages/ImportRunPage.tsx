import { useEffect } from "react";
import { Link, useNavigate, useParams } from "react-router";
import { AlertTriangle, CheckCircle2, Loader2 } from "lucide-react";
import { useApplyImport, useImportRun } from "../api/imports";
import type { ImportKind, ImportRun, Outcome, ReportItem, ReportSection } from "../api/imports";
import { shortDate } from "../lib/dates";
import { BackLink, Button, Card, ErrorText, PageHeader, Spinner } from "../components/ui";

const kindWords: Record<ImportKind, { title: string; one: string; many: string }> = {
  recipes: { title: "Recipes", one: "recipe", many: "recipes" },
  meals: { title: "Meal history", one: "meal", many: "meals" },
};

/** How each outcome reads, before (preview) and after importing. */
const outcomeWords: Record<Outcome, { preview: string; done: string }> = {
  create: { preview: "new", done: "imported" },
  update: { preview: "to replace", done: "replaced" },
  link: { preview: "already in Lekker", done: "already in Lekker" },
  skip: { preview: "imported before", done: "imported before" },
  fail: { preview: "couldn't be read", done: "failed" },
};
const outcomeOrder: Outcome[] = ["create", "update", "link", "skip", "fail"];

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

function Section({ section }: { section: ReportSection }) {
  const words = kindWords[section.kind];
  return (
    <Card className="space-y-2">
      <h2 className="font-semibold">{words.title}</h2>
      <p className="text-sm">{summary(section)}.</p>
      {outcomeOrder.map((o) => {
        const items = section.items.filter((i) => i.outcome === o);
        if (items.length === 0) return null;
        const label = items.every((i) => i.applied) ? outcomeWords[o].done : outcomeWords[o].preview;
        return (
          <details key={o} className="rounded-xl bg-stone-50 px-3 py-2 text-sm" open={o === "fail" || (o === "create" && items.length <= 5)}>
            <summary className="cursor-pointer font-medium">
              {items.length} {label}
            </summary>
            <ul className="mt-2 space-y-1">
              {items.map((i, n) => {
                const to = itemLink(section.kind, i);
                return (
                  <li key={n} className={o === "fail" ? "text-red-700" : undefined}>
                    {i.date && <span className="text-stone-500">{shortDate(i.date)} · </span>}
                    {to ? <Link className="underline decoration-stone-300" to={to}>{i.name}</Link> : i.name}
                    {i.reason && <span className="block text-xs text-stone-500">{i.reason}</span>}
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
  const pendingKinds = (["recipes", "meals"] as ImportKind[]).filter((k) => hasWork(byKind(k)));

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
                  <Button busy={apply.isPending && apply.variables?.length === 2} onClick={() => apply.mutate(pendingKinds)}>Import all</Button>
                )}
              </div>
            )}
            <ErrorText error={apply.error} />
          </Card>
        )}
        {r?.report?.warnings.map((w) => (
          <p key={w} className="rounded-xl bg-amber-50 px-3 py-2 text-sm text-amber-800">{w}</p>
        ))}
        {r?.status !== "running" && sections.map((s) => <Section key={s.kind} section={s} />)}
        {r?.status !== "running" && r?.status !== "failed" && sections.length === 0 && (
          <p className="text-sm text-stone-600">Nothing was found to import.</p>
        )}
      </div>
    </>
  );
}
