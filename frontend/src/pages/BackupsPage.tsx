import { plural, t } from "@lingui/core/macro";
import { Plural, Trans } from "@lingui/react/macro";
import { useState } from "react";
import { Archive, Download, RotateCcw } from "lucide-react";
import { useNavigate } from "react-router";
import { backupFileUrl, useBackups, useBackUpNow, useRestore, useSaveBackupSettings } from "../api/backups";
import type { Backup, BackupSettings } from "../api/backups";
import { useHousehold } from "../api/hooks";
import { RestoreFromFile } from "../components/RestoreFromFile";
import { Sheet } from "../components/Sheet";
import { BackLink, Button, Card, Empty, ErrorText, Field, IconButton, PageHeader, Select, Spinner } from "../components/ui";
import { dateLocale } from "../lib/i18n";
import { formatDate } from "../lib/time";

const keepChoices = [3, 7, 14, 30];

const when = (iso: string) => formatDate(iso, { weekday: "short", day: "numeric", month: "short", hour: "2-digit", minute: "2-digit" });

function size(bytes: number): string {
  const mb = bytes / 1024 / 1024;
  return mb < 1 ? t`under 1 MB` : `${mb.toLocaleString(dateLocale(), { maximumFractionDigits: mb < 10 ? 1 : 0 })} MB`;
}

/** The household's backups: how often, how many, and getting one back. */
export function BackupsPage() {
  const backups = useBackups();
  const name = useHousehold().data?.name ?? t`this household`;
  const save = useSaveBackupSettings();
  const backUp = useBackUpNow();
  const [restoring, setRestoring] = useState<Backup>();
  const navigate = useNavigate();

  const header = <PageHeader title={t`Backups`} back={<BackLink to="/household" />} />;
  if (backups.isPending) return <>{header}<Spinner /></>;
  if (!backups.data) return <>{header}<div className="px-4"><ErrorText error={backups.error} /></div></>;
  const { settings, failedAt, backups: list } = backups.data;
  // What's being saved shows straight away, and goes back if it couldn't be.
  const shown = save.isPending ? save.variables : settings;
  const change = (c: Partial<BackupSettings>) => {
    const next = { ...settings, ...c };
    const extra = list.filter((b) => b.automatic).length - next.keep;
    if (extra > 0 && !confirm(plural(extra, {
      one: `Keep only ${next.keep}? This deletes the oldest automatic backup.`,
      other: `Keep only ${next.keep}? This deletes the oldest # automatic backups.`,
    }))) return;
    save.mutate(next);
  };

  return (
    <>
      {header}
      <div className="space-y-4 px-4 pb-6">
        {failedAt && (
          <p role="alert" className="rounded-xl bg-red-50 px-3 py-2 text-sm text-red-700">
            <Trans>The automatic backup on {when(failedAt)} didn't work. Lekker tries again every hour.</Trans>
          </p>
        )}
        <Card className="space-y-3">
          <p className="text-sm text-stone-600">
            <Trans>A backup has all of {name}'s recipes, photos, plans, lists and stock. Lekker checks that each one can be restored before keeping it.</Trans>
          </p>
          <div className="grid grid-cols-2 gap-3">
            <Field label={t`Back up`}>
              <Select value={shown.every} disabled={save.isPending} onChange={(e) => change({ every: e.target.value as BackupSettings["every"] })}>
                <option value="daily"><Trans>Every night</Trans></option>
                <option value="weekly"><Trans>Every week</Trans></option>
                <option value="off"><Trans>Only when I ask</Trans></option>
              </Select>
            </Field>
            {shown.every !== "off" && (
              <Field label={t`Keep`}>
                <Select value={shown.keep} disabled={save.isPending} onChange={(e) => change({ keep: Number(e.target.value) })}>
                  {[...new Set([...keepChoices, settings.keep])].sort((a, b) => a - b).map((n) => <option key={n} value={n}><Trans>The last {n}</Trans></option>)}
                </Select>
              </Field>
            )}
          </div>
          <ErrorText error={save.error ?? backUp.error} />
          <Button className="w-full" busy={backUp.isPending} onClick={() => backUp.mutate()}>
            {backUp.isPending ? t`Backing up…` : t`Back up now`}
          </Button>
        </Card>

        {list.length === 0 ? (
          <Empty icon={<Archive className="size-8" />} title={t`No backups yet`}>
            {settings.every !== "off" && <p className="text-sm"><Trans>The first one is made by tomorrow morning.</Trans></p>}
          </Empty>
        ) : (
          <Card className="space-y-2">
            <h2 className="font-semibold"><Trans>Your backups</Trans></h2>
            <p className="text-sm text-stone-500"><Trans>These are on the same server as Lekker. Download one now and then, so you have a copy if the server breaks.</Trans></p>
            <ul className="divide-y divide-stone-100">
              {list.map((b) => (
                <li key={b.id} className="flex items-center gap-1 py-2">
                  <div className="min-w-0 flex-1">
                    <div className="font-medium">{when(b.madeAt)}</div>
                    <div className="text-xs text-stone-500">
                      <Plural value={b.recipes} one="# recipe" other="# recipes" />, <Plural value={b.photos} one="# photo" other="# photos" />, {size(b.sizeBytes)}
                      {!b.automatic && (b.madeBy ? t`, made by ${b.madeBy}` : t`, made by someone who left`)}
                    </div>
                  </div>
                  <a
                    href={backupFileUrl(b.id)}
                    download
                    aria-label={t`Download the backup from ${when(b.madeAt)}`}
                    className="inline-flex size-10 items-center justify-center rounded-full text-brand-700 hover:bg-brand-50"
                  >
                    <Download className="size-5" />
                  </a>
                  <IconButton aria-label={t`Restore the backup from ${when(b.madeAt)}`} onClick={() => setRestoring(b)}>
                    <RotateCcw className="size-5" />
                  </IconButton>
                </li>
              ))}
            </ul>
          </Card>
        )}

        <Card className="space-y-3">
          <h2 className="font-semibold"><Trans>Restore a downloaded backup</Trans></h2>
          <p className="text-sm text-stone-500"><Trans>It comes back as a new household, so nothing in {name} changes.</Trans></p>
          <RestoreFromFile onDone={() => navigate("/household")} />
        </Card>
      </div>
      {restoring && <RestoreSheet backup={restoring} name={name} onClose={() => setRestoring(undefined)} />}
    </>
  );
}

function RestoreSheet({ backup, name, onClose }: { backup: Backup; name: string; onClose: () => void }) {
  const restore = useRestore();
  const navigate = useNavigate();
  return (
    <Sheet open onClose={onClose} title={t`Restore this backup?`}>
      <div className="space-y-3">
        <p className="text-sm text-stone-600">
          <Trans>{name} as it was on {when(backup.madeAt)} comes back as a new household, next to the one you have now. Nothing in {name} changes, and you can switch between them.</Trans>
        </p>
        <p className="text-sm text-stone-600"><Trans>You'll be its only member, so invite the others again. Shared recipe links and API keys, such as Home Assistant's, stay with {name}.</Trans></p>
        <ErrorText error={restore.error} />
        <Button className="w-full" busy={restore.isPending} onClick={() => restore.mutate(backup.id, { onSuccess: () => navigate("/household") })}>
          {restore.isPending ? t`Restoring…` : t`Restore as a new household`}
        </Button>
      </div>
    </Sheet>
  );
}
