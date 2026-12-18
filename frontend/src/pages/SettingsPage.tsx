import { useEffect, useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { Carrot, Check, Download, ChevronRight, Copy, LayoutList, LogOut, UserMinus } from "lucide-react";
import { Link, useSearchParams } from "react-router";
import type { ReactNode } from "react";
import { api } from "../api/client";
import { useHousehold, useLogout, useMe, useSetMe } from "../api/hooks";
import type { HouseholdDetail, Invite, Me, UnitSystem } from "../api/types";
import { useTheme, type ThemeChoice } from "../lib/theme";
import { AssistantAccess } from "../components/AssistantAccess";
import { HouseholdForms } from "../components/HouseholdForms";
import { Button, Card, ErrorText, Field, IconButton, Input, PageHeader, Select, Spinner } from "../components/ui";

export function SettingsPage() {
  const me = useMe().data!;
  const household = useHousehold();
  const qc = useQueryClient();
  const setMe = useSetMe();
  const logout = useLogout();
  const [name, setName] = useState("");
  const [invite, setInvite] = useState<Invite | null>(null);
  const [copied, setCopied] = useState(false);
  const [theme, setTheme] = useTheme();
  const [params, setParams] = useSearchParams();
  const inviteCode = params.get("invite") ?? "";
  const [addingHousehold, setAddingHousehold] = useState(!!inviteCode);

  useEffect(() => {
    if (household.data) setName(household.data.name);
  }, [household.data]);

  const update = useMutation({
    mutationFn: (body: Partial<{ name: string; unitSystem: UnitSystem }>) => api.patch<HouseholdDetail>("/api/household", body),
    onSuccess: (d) => {
      qc.setQueryData(["household"], d);
      qc.invalidateQueries({ queryKey: ["me"] });
    },
  });
  const createInvite = useMutation({ mutationFn: () => api.post<Invite>("/api/household/invites"), onSuccess: setInvite });
  const removeMember = useMutation({
    mutationFn: (userId: number) => api.delete(`/api/household/members/${userId}`),
    onSuccess: (_, userId) => (userId === me.id ? qc.invalidateQueries({ queryKey: ["me"] }) : household.refetch()),
  });
  const switchTo = useMutation({
    mutationFn: (householdId: number) => api.put<Me>("/api/households/current", { householdId }),
    onSuccess: setMe,
  });

  if (household.isPending) return <Spinner />;
  const h = household.data;
  if (!h) return <ErrorText error={household.error} />;
  const isOwner = h.members.find((m) => m.userId === me.id)?.role === "owner";
  const inviteLink = invite ? `${window.location.origin}/?invite=${invite.code}` : "";

  return (
    <>
      <PageHeader title="Household" />
      <div className="space-y-4 px-4">
        <Card className="space-y-3">
          <Field label="Name">
            <div className="flex gap-2">
              <Input value={name} onChange={(e) => setName(e.target.value)} />
              <Button variant="secondary" onClick={() => update.mutate({ name })} disabled={name === h.name || !name.trim()}>
                Save
              </Button>
            </div>
          </Field>
          <Field label="Units" hint="Recipes are stored as written and converted when shown.">
            <Select value={h.unitSystem} onChange={(e) => update.mutate({ unitSystem: e.target.value as UnitSystem })}>
              <option value="metric">Metric (g, kg, ml, l)</option>
              <option value="imperial">UK imperial (oz, lb, fl oz, pints)</option>
              <option value="us">US (oz, lb, cups)</option>
            </Select>
          </Field>
          <ErrorText error={update.error} />
        </Card>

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

        <Card className="space-y-1">
          <h2 className="font-semibold">Library</h2>
          <LibraryLink to="/ingredients" icon={<Carrot className="size-5" />} label="Ingredients" />
          <LibraryLink to="/aisles" icon={<LayoutList className="size-5" />} label="Aisles" />
          <LibraryLink to="/import" icon={<Download className="size-5" />} label="Import recipes" />
        </Card>

        <Card className="space-y-3">
          <h2 className="font-semibold">People</h2>
          <ul className="divide-y divide-stone-100">
            {h.members.map((m) => (
              <li key={m.userId} className="flex items-center gap-2 py-2">
                <div className="flex-1">
                  <div className="font-medium">
                    {m.displayName} {m.userId === me.id && <span className="text-stone-400">(you)</span>}
                  </div>
                  <div className="text-xs text-stone-500">
                    {m.email} · {m.role}
                  </div>
                </div>
                {isOwner && m.userId !== me.id && (
                  <IconButton aria-label={`Remove ${m.displayName}`} onClick={() => removeMember.mutate(m.userId)}>
                    <UserMinus className="size-4" />
                  </IconButton>
                )}
              </li>
            ))}
          </ul>
          {invite ? (
            <div className="space-y-2 rounded-xl bg-brand-50 p-3 text-sm">
              <p>
                Invite code <span className="font-mono font-semibold">{invite.code}</span>, valid for 7 days.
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
          ) : (
            <Button variant="secondary" className="w-full" busy={createInvite.isPending} onClick={() => createInvite.mutate()}>
              Invite someone
            </Button>
          )}
        </Card>

        <AssistantAccess />

        {(me.households.length > 1 || !addingHousehold) && (
          <Card className="space-y-2">
            {me.households.length > 1 && <h2 className="font-semibold">Switch household</h2>}
            {me.households.length > 1 &&
              me.households.map((x) => (
                <Button
                  key={x.id}
                  variant={x.id === me.currentHouseholdId ? "primary" : "secondary"}
                  className="w-full"
                  onClick={() => switchTo.mutate(x.id)}
                >
                  {x.name}
                </Button>
              ))}
            {!addingHousehold && (
              <Button variant="secondary" className="w-full" onClick={() => setAddingHousehold(true)}>
                Join or start another household
              </Button>
            )}
          </Card>
        )}
        {addingHousehold && (
          <HouseholdForms
            defaultName={`${me.displayName}'s other home`}
            initialCode={inviteCode}
            onDone={() => {
              setAddingHousehold(false);
              setParams({}, { replace: true });
            }}
          />
        )}

        <div className="space-y-2 pb-4">
          <p className="text-center text-sm text-stone-500">Signed in as {me.email}</p>
          <Button variant="secondary" className="w-full" onClick={() => logout.mutate()}>
            <LogOut className="size-4" /> Sign out
          </Button>
          {!isOwner && (
            <Button variant="danger" className="w-full" onClick={() => removeMember.mutate(me.id)}>
              Leave household
            </Button>
          )}
        </div>
      </div>
    </>
  );
}

export function LibraryLink({ to, icon, label }: { to: string; icon: ReactNode; label: string }) {
  return (
    <Link to={to} className="-mx-2 flex items-center gap-3 rounded-xl px-2 py-2.5 hover:bg-stone-50">
      <span className="text-brand-600">{icon}</span>
      <span className="flex-1">{label}</span>
      <ChevronRight className="size-4 text-stone-400" />
    </Link>
  );
}
