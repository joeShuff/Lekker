import { useState } from "react";
import { useMutation } from "@tanstack/react-query";
import { Check, Copy, LogOut } from "lucide-react";
import { api } from "../api/client";
import { useLogout, useMe, useServerVersion } from "../api/hooks";
import type { Invite } from "../api/types";
import { VERSION } from "../lib/version";
import { useTheme, type ThemeChoice } from "../lib/theme";
import { AssistantAccess } from "../components/AssistantAccess";
import { ChangePassword } from "../components/ChangePassword";
import { Button, Card, ErrorText, PageHeader } from "../components/ui";

/** Your own settings: appearance, inviting people, assistant keys, signing out. */
export function AccountPage() {
  const me = useMe().data!;
  const serverVersion = useServerVersion();
  const logout = useLogout();
  const [theme, setTheme] = useTheme();
  const [invite, setInvite] = useState<Invite | null>(null);
  const [singleUse, setSingleUse] = useState(true);
  const [copied, setCopied] = useState(false);
  const createInvite = useMutation({ mutationFn: () => api.post<Invite>("/api/household/invites", { singleUse }), onSuccess: (i) => { setInvite(i); setCopied(false); } });
  const inviteLink = invite ? `${window.location.origin}/?invite=${invite.code}` : "";
  const householdName = me.households.find((h) => h.id === me.currentHouseholdId)?.name;

  return (
    <>
      <PageHeader title="Account" />
      <div className="space-y-4 px-4">
        <Card>
          <div className="font-medium">{me.displayName}</div>
          <div className="text-sm text-stone-500">{me.email}</div>
        </Card>

        <ChangePassword email={me.email} />

        <Card className="space-y-2">
          <h2 className="font-semibold">Appearance</h2>
          <div role="radiogroup" aria-label="Theme" className="grid grid-cols-3 gap-1 rounded-xl bg-stone-100 p-1">
            {(["system", "light", "dark"] as ThemeChoice[]).map((t) => (
              <button
                key={t}
                role="radio"
                aria-checked={theme === t}
                onClick={() => setTheme(t)}
                className={theme === t ? "rounded-lg bg-surface py-1.5 text-sm font-medium shadow-sm" : "rounded-lg py-1.5 text-sm text-stone-600"}
              >
                {{ system: "Match phone", light: "Light", dark: "Dark" }[t]}
              </button>
            ))}
          </div>
          <p className="text-xs text-stone-500">Saved on this device only.</p>
        </Card>

        <Card className="space-y-2">
          <h2 className="font-semibold">Invite someone</h2>
          <p className="text-sm text-stone-500">They join {householdName ?? "your household"} and share everything in it.</p>
          {invite && (
            <div className="space-y-2 rounded-xl bg-brand-50 p-3 text-sm">
              <p>
                Invite code <span className="font-mono font-semibold">{invite.code}</span>, valid for 7 days, for {invite.singleUse ? "one person" : "any number of people"}.
              </p>
              <Button
                variant="secondary"
                className="w-full"
                onClick={async () => {
                  await navigator.clipboard?.writeText(inviteLink);
                  setCopied(true);
                }}
              >
                {copied ? <Check className="size-4" /> : <Copy className="size-4" />} Copy invite link
              </Button>
            </div>
          )}
          <div role="radiogroup" aria-label="How many people can use the invite" className="grid grid-cols-2 gap-1 rounded-xl bg-stone-100 p-1">
            {[true, false].map((single) => (
              <button
                key={String(single)}
                role="radio"
                aria-checked={singleUse === single}
                onClick={() => setSingleUse(single)}
                className={singleUse === single ? "rounded-lg bg-surface py-1.5 text-sm font-medium shadow-sm" : "rounded-lg py-1.5 text-sm text-stone-600"}
              >
                {single ? "One use" : "Unlimited"}
              </button>
            ))}
          </div>
          <Button variant="secondary" className="w-full" busy={createInvite.isPending} onClick={() => createInvite.mutate()}>
            {invite ? "Create another invite" : "Create invite"}
          </Button>
          <ErrorText error={createInvite.error} />
        </Card>

        <AssistantAccess householdName={householdName} />

        <div className="pb-4">
          <Button variant="secondary" className="w-full" onClick={() => logout.mutate()}>
            <LogOut className="size-4" /> Sign out
          </Button>
          <p className="mt-4 text-center text-xs text-stone-500">
            Lekker {VERSION}
            {serverVersion && serverVersion !== VERSION && ` · server ${serverVersion}`}
          </p>
        </div>
      </div>
    </>
  );
}
