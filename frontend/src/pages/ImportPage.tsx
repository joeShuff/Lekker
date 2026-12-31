import { i18n, type MessageDescriptor } from "@lingui/core";
import { dateLocale } from "../lib/i18n";
import { msg, t } from "@lingui/core/macro";
import { Trans } from "@lingui/react/macro";
import { Navigate, Link, useNavigate, useParams } from "react-router";
import { useState } from "react";
import type { ReactNode } from "react";
import { ChefHat, ChevronRight, Download, FileArchive, FlaskConical, Link2, ShoppingBasket } from "lucide-react";
import { useFeatures } from "../api/hooks";
import { useConnectImport, useImportProviders, useImportRuns, useStartImport } from "../api/imports";
import type { ImportField, ImportProvider, ImportRun } from "../api/imports";
import { ImportFieldInput, initialValue, isShown, toFormData } from "../components/ImportFields";
import type { FieldValue } from "../components/ImportFields";
import { BackLink, Button, Card, Empty, ErrorText, PageHeader, Spinner } from "../components/ui";
import { serverText } from "../lib/serverText";

const icons: Record<string, ReactNode> = {
  "chef-hat": <ChefHat className="size-6" />,
  link: <Link2 className="size-6" />,
  "shopping-basket": <ShoppingBasket className="size-6" />,
  "file-archive": <FileArchive className="size-6" />,
  flask: <FlaskConical className="size-6" />,
};

export function providerIcon(name: string) {
  return icons[name] ?? <Download className="size-6" />;
}

function RowLink({ to, icon, title, children }: { to: string; icon?: ReactNode; title: string; children?: ReactNode }) {
  return (
    <Link to={to} className="flex items-center gap-3 rounded-2xl bg-surface p-4 shadow-sm ring-1 ring-stone-100 hover:bg-stone-50">
      {icon && <span className="text-brand-600">{icon}</span>}
      <span className="min-w-0 flex-1">
        <span className="block font-semibold">{title}</span>
        {children && <span className="block text-sm text-stone-600">{children}</span>}
      </span>
      <ChevronRight className="size-5 shrink-0 text-stone-400" />
    </Link>
  );
}

const statusWords: Record<ImportRun["status"], MessageDescriptor> = {
  running: msg`Running`,
  previewed: msg`Waiting for you`,
  done: msg`Done`,
  failed: msg`Failed`,
};

/** Every import source Lekker has a plugin for, and recent imports. */
export function ImportPage() {
  const { shopping } = useFeatures();
  const providers = useImportProviders();
  const runs = useImportRuns();
  return (
    <>
      <PageHeader title={t`Import`} back={<BackLink to="/household" />} />
      <div className="space-y-3 px-4 pb-6">
        <p className="text-sm text-stone-600">{shopping ? <Trans>Bring recipes, meal history and shopping in from somewhere else.</Trans> : <Trans>Bring recipes and meal history in from somewhere else.</Trans>}</p>
        {providers.isPending && <Spinner />}
        <ErrorText error={providers.error} />
        {providers.data?.filter((p) => shopping || !p.shoppingOnly).map((p) => (
          <RowLink key={p.id} to={`/import/${p.id}`} icon={providerIcon(p.icon)} title={serverText(p.name)}>{serverText(p.description)}</RowLink>
        ))}
        {runs.data && runs.data.length > 0 && (
          <section className="space-y-2 pt-4">
            <h2 className="font-semibold"><Trans>Recent imports</Trans></h2>
            {runs.data.map((r) => (
              <RowLink key={r.id} to={`/import/runs/${r.id}`} title={`${serverText(r.providerName)} · ${serverText(r.actionName)}`}>
                {i18n._(statusWords[r.status])} · {new Date(r.startedAt).toLocaleString(dateLocale(), { day: "numeric", month: "short", hour: "2-digit", minute: "2-digit" })}
              </RowLink>
            ))}
          </section>
        )}
      </div>
    </>
  );
}

function useProvider(): { provider?: ImportProvider; pending: boolean; error: unknown } {
  const { provider: id } = useParams();
  const providers = useImportProviders();
  return { provider: providers.data?.find((p) => p.id === id), pending: providers.isPending, error: providers.error };
}

/** A provider's ways of importing. With only one, goes straight to it. */
export function ImportProviderPage() {
  const { provider, pending, error } = useProvider();
  if (pending) return <Spinner />;
  if (!provider) return <><PageHeader title={t`Import`} back={<BackLink to="/import" />} /><ErrorText error={error} /><Empty title={t`Not found`} /></>;
  if (provider.actions.length === 1) return <Navigate replace to={`/import/${provider.id}/${provider.actions[0].id}`} />;
  return (
    <>
      <PageHeader title={serverText(provider.name)} back={<BackLink to="/import" />} />
      <div className="space-y-3 px-4 pb-6">
        <p className="text-sm text-stone-600">{serverText(provider.description)}</p>
        {provider.actions.map((a) => (
          <RowLink key={a.id} to={`/import/${provider.id}/${a.id}`} title={serverText(a.name)}>{serverText(a.description)}</RowLink>
        ))}
      </div>
    </>
  );
}

/** The form for one import action, drawn from the fields its plugin declares. */
export function ImportActionPage() {
  const { provider, pending, error } = useProvider();
  const { action: actionId } = useParams();
  const action = provider?.actions.find((a) => a.id === actionId);
  if (pending) return <Spinner />;
  if (!provider || !action) return <><PageHeader title={t`Import`} back={<BackLink to="/import" />} /><ErrorText error={error} /><Empty title={t`Not found`} /></>;
  return <ActionForm key={`${provider.id}/${action.id}`} provider={provider} actionId={action.id} />;
}

function ActionForm({ provider, actionId }: { provider: ImportProvider; actionId: string }) {
  const action = provider.actions.find((a) => a.id === actionId)!;
  const navigate = useNavigate();
  const [values, setValues] = useState<Record<string, FieldValue>>(() =>
    Object.fromEntries(action.fields.map((f) => [f.id, initialValue(f)])),
  );
  // Fields that only exist once connected, such as Tandoor's meal types.
  const [connected, setConnected] = useState<ImportField[] | null>(null);
  const start = useStartImport(provider.id, action.id);
  const connect = useConnectImport(provider.id, action.id);
  const back = provider.actions.length > 1 ? `/import/${provider.id}` : "/import";

  const base = action.fields.filter((f) => f.id !== "preview");
  const preview = action.fields.filter((f) => f.id === "preview");
  const fields = [...base, ...(connected ?? []), ...preview];
  const needsConnect = !!action.connect && connected == null;
  const shown = (needsConnect ? base : fields).filter((f) => isShown(f, fields, values));

  const set = (f: ImportField, v: FieldValue) => {
    setValues((old) => ({ ...old, [f.id]: v }));
    start.reset();
    // Connecting again is needed once what it used has changed.
    if (base.some((b) => b.id === f.id) && f.type === "text") {
      setConnected(null);
      connect.reset();
    }
  };

  return (
    <>
      <PageHeader title={serverText(action.name)} back={<BackLink to={back} />} />
      <form
        className="space-y-4 px-4 pb-6"
        onSubmit={(e) => {
          e.preventDefault();
          if (needsConnect) {
            connect.mutate(toFormData(base, values), {
              onSuccess: (extra) => {
                setConnected(extra);
                setValues((old) => ({ ...Object.fromEntries(extra.map((f) => [f.id, initialValue(f)])), ...old }));
              },
            });
          } else {
            start.mutate(toFormData(fields, values), { onSuccess: (run) => navigate(`/import/runs/${run.id}`) });
          }
        }}
      >
        <p className="flex items-center gap-2 text-sm text-stone-600">
          <span className="text-brand-600">{providerIcon(provider.icon)}</span>
          {serverText(action.description)}
        </p>
        <Card className="space-y-4">
          {shown.map((f) => (
            <ImportFieldInput key={f.id} field={f} value={values[f.id]} onChange={(v) => set(f, v)} />
          ))}
        </Card>
        {connected != null && connected.length > 0 && (
          <p className="text-sm text-brand-700"><Trans>Connected. Check the settings above, then carry on.</Trans></p>
        )}
        <ErrorText error={needsConnect ? connect.error : start.error} />
        <Button type="submit" className="w-full" busy={start.isPending || connect.isPending}>
          {needsConnect ? t`Connect` : values.preview === true ? t`Preview` : t`Import`}
        </Button>
      </form>
    </>
  );
}
