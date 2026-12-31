import { t } from "@lingui/core/macro";
import { Trans } from "@lingui/react/macro";
import { useState } from "react";
import { useMutation } from "@tanstack/react-query";
import { Check, Copy, LogOut } from "lucide-react";
import { api } from "../api/client";
import { useLogout, useMe, useServerVersion } from "../api/hooks";
import type { Invite } from "../api/types";
import { VERSION } from "../lib/version";
import { phoneLanguage, useLanguage, type LanguageChoice } from "../lib/i18n";
import { languages } from "../locales/languages";
import { useTheme, type ThemeChoice } from "../lib/theme";
import { AssistantAccess } from "../components/AssistantAccess";
import { ChangePassword } from "../components/ChangePassword";
import { Button, Card, ErrorText, PageHeader, Select } from "../components/ui";

/** Your own settings: appearance, inviting people, assistant keys, signing out. */
export function AccountPage() {
  const me = useMe().data!;
  const serverVersion = useServerVersion();
  const logout = useLogout();
  const [theme, setTheme] = useTheme();
  const language = useLanguage();
  const [invite, setInvite] = useState<Invite | null>(null);
  const [singleUse, setSingleUse] = useState(true);
  const [copied, setCopied] = useState(false);
  const createInvite = useMutation({ mutationFn: () => api.post<Invite>("/api/household/invites", { singleUse }), onSuccess: (i) => { setInvite(i); setCopied(false); } });
  const inviteLink = invite ? `${window.location.origin}/?invite=${invite.code}` : "";
  const householdName = me.households.find((h) => h.id === me.currentHouseholdId)?.name;

  return (
    <>
      <PageHeader title={t`Account`} />
      <div className="space-y-4 px-4">
        <Card>
          <div className="font-medium">{me.displayName}</div>
          <div className="text-sm text-stone-500">{me.email}</div>
        </Card>

        <ChangePassword email={me.email} />

        <Card className="space-y-2">
          <h2 className="font-semibold"><Trans>Appearance</Trans></h2>
          <div role="radiogroup" aria-label={t`Theme`} className="grid grid-cols-3 gap-1 rounded-xl bg-stone-100 p-1">
            {(["system", "light", "dark"] as ThemeChoice[]).map((c) => (
              <button
                key={c}
                role="radio"
                aria-checked={theme === c}
                onClick={() => setTheme(c)}
                className={theme === c ? "rounded-lg bg-surface py-1.5 text-sm font-medium shadow-sm" : "rounded-lg py-1.5 text-sm text-stone-600"}
              >
                {{ system: t`Match phone`, light: t`Light`, dark: t`Dark` }[c]}
              </button>
            ))}
          </div>
          <p className="text-xs text-stone-500"><Trans>Saved on this device only.</Trans></p>
        </Card>

        {languages.length > 1 && (
          <Card className="space-y-2">
            <h2 className="font-semibold"><Trans>Language</Trans></h2>
            <Select aria-label={t`Language`} value={language.choice} onChange={(e) => language.set(e.target.value as LanguageChoice)}>
              <option value="system">{t`Match phone`} ({languages.find((l) => l.code === phoneLanguage())!.name})</option>
              {languages.map((l) => <option key={l.code} value={l.code} lang={l.code}>{l.name}</option>)}
            </Select>
            <ErrorText error={language.error} />
            <p className="text-xs text-stone-500"><Trans>Saved on this device only. Your recipes and lists stay as they were written.</Trans></p>
          </Card>
        )}

        <Card className="space-y-2">
          <h2 className="font-semibold"><Trans>Invite someone</Trans></h2>
          <p className="text-sm text-stone-500">{householdName ? <Trans>They join {householdName} and share everything in it.</Trans> : <Trans>They join your household and share everything in it.</Trans>}</p>
          {invite && (
            <div className="space-y-2 rounded-xl bg-brand-50 p-3 text-sm">
              <p>
                {invite.singleUse
                  ? <Trans>Invite code <span className="font-mono font-semibold">{invite.code}</span>, valid for 7 days, for one person.</Trans>
                  : <Trans>Invite code <span className="font-mono font-semibold">{invite.code}</span>, valid for 7 days, for any number of people.</Trans>}
              </p>
              <Button
                variant="secondary"
                className="w-full"
                onClick={async () => {
                  await navigator.clipboard?.writeText(inviteLink);
                  setCopied(true);
                }}
              >
                {copied ? <Check className="size-4" /> : <Copy className="size-4" />} <Trans>Copy invite link</Trans>
              </Button>
            </div>
          )}
          <div role="radiogroup" aria-label={t`How many people can use the invite`} className="grid grid-cols-2 gap-1 rounded-xl bg-stone-100 p-1">
            {[true, false].map((single) => (
              <button
                key={String(single)}
                role="radio"
                aria-checked={singleUse === single}
                onClick={() => setSingleUse(single)}
                className={singleUse === single ? "rounded-lg bg-surface py-1.5 text-sm font-medium shadow-sm" : "rounded-lg py-1.5 text-sm text-stone-600"}
              >
                {single ? t`One use` : t`Unlimited`}
              </button>
            ))}
          </div>
          <Button variant="secondary" className="w-full" busy={createInvite.isPending} onClick={() => createInvite.mutate()}>
            {invite ? t`Create another invite` : t`Create invite`}
          </Button>
          <ErrorText error={createInvite.error} />
        </Card>

        <AssistantAccess householdName={householdName} />

        <div className="pb-4">
          <Button variant="secondary" className="w-full" onClick={() => logout.mutate()}>
            <LogOut className="size-4" /> <Trans>Sign out</Trans>
          </Button>
          <p className="mt-4 text-center text-xs text-stone-500">
            Lekker {VERSION}
            {serverVersion && serverVersion !== VERSION && <Trans> · server {serverVersion}</Trans>}
          </p>
        </div>
      </div>
    </>
  );
}
