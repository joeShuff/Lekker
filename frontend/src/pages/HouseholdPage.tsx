import { useEffect, useState } from "react";
import { useMutation, useQueryClient } from "@tanstack/react-query";
import { Archive, CalendarDays, Carrot, Download, ChevronRight, History, LayoutList, ShoppingCart, Snowflake, UserMinus } from "lucide-react";
import { Link, useSearchParams } from "react-router";
import type { ReactNode } from "react";
import { api } from "../api/client";
import { useHousehold, useMe, useSetMe } from "../api/hooks";
import type { Feature, Features, HouseholdDetail, Me, UnitSystem } from "../api/types";
import type { OvenScale } from "../lib/temperatures";
import { HouseholdForms } from "../components/HouseholdForms";
import { Button, Card, ErrorText, Field, IconButton, Input, PageHeader, Select, Spinner } from "../components/ui";

const featureRows: { feature: Feature; icon: ReactNode; label: string; detail: string }[] = [
  { feature: "plan", icon: <CalendarDays className="size-5" />, label: "Plan", detail: "The meal plan, Fill my week and Use soon" },
  { feature: "shopping", icon: <ShoppingCart className="size-5" />, label: "Shopping", detail: "Shopping lists, shops, aisles and loyalty cards" },
  { feature: "freezer", icon: <Snowflake className="size-5" />, label: "Freezer", detail: "What's in the freezer, fridge and cupboard" },
];

/** The current household: name, units, features, library, people, switching and leaving. */
export function HouseholdPage() {
  const me = useMe().data!;
  const household = useHousehold();
  const qc = useQueryClient();
  const setMe = useSetMe();
  const [name, setName] = useState("");
  const [params, setParams] = useSearchParams();
  const inviteCode = params.get("invite") ?? "";
  const [addingHousehold, setAddingHousehold] = useState(!!inviteCode);

  useEffect(() => {
    if (household.data) setName(household.data.name);
  }, [household.data]);

  const update = useMutation({
    mutationFn: (body: Partial<{ name: string; unitSystem: UnitSystem; ovenScale: OvenScale; features: Partial<Features> }>) => api.patch<HouseholdDetail>("/api/household", body),
    onSuccess: (d) => {
      qc.setQueryData(["household"], d);
      qc.invalidateQueries({ queryKey: ["me"] });
    },
  });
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
          <Field label="Oven temperatures" hint="How recipes show them first. Tap one in a recipe to switch.">
            <Select value={h.ovenScale ?? "celsius"} onChange={(e) => update.mutate({ ovenScale: e.target.value as OvenScale })}>
              <option value="celsius">Celsius (°C)</option>
              <option value="fan">Celsius in a fan oven (°C fan)</option>
              <option value="fahrenheit">Fahrenheit (°F)</option>
              <option value="gas">Gas mark</option>
            </Select>
          </Field>
          <ErrorText error={update.error} />
        </Card>

        <Card className="space-y-2">
          <h2 className="font-semibold">Features</h2>
          <p className="text-sm text-stone-500">Turn off what you don't use to hide it for everyone in {h.name}. Nothing is deleted, so it's all still there if you turn it back on.</p>
          <ul className="divide-y divide-stone-100">
            {featureRows.map(({ feature, icon, label, detail }) => (
              <li key={feature}>
                <label className="flex items-center gap-3 py-2.5">
                  <span className="text-brand-600">{icon}</span>
                  <span className="min-w-0 flex-1">
                    <span className="block font-medium">{label}</span>
                    <span className="block text-xs text-stone-500">{detail}</span>
                  </span>
                  <input
                    type="checkbox"
                    aria-label={label}
                    className="size-5 shrink-0 accent-brand-600"
                    checked={h.features?.[feature] ?? true}
                    disabled={update.isPending}
                    onChange={(e) => update.mutate({ features: { [feature]: e.target.checked } })}
                  />
                </label>
              </li>
            ))}
          </ul>
        </Card>

        <Card>
          <LibraryLink to="/household/history" icon={<History className="size-5" />} label="History" />
        </Card>

        <Card className="space-y-1">
          <h2 className="font-semibold">Library</h2>
          <LibraryLink to="/ingredients" icon={<Carrot className="size-5" />} label="Ingredients" />
          {h.features?.shopping !== false && <LibraryLink to="/aisles" icon={<LayoutList className="size-5" />} label="Aisles" />}
          <LibraryLink to="/import" icon={<Download className="size-5" />} label="Import" />
          <LibraryLink to="/household/backups" icon={<Archive className="size-5" />} label="Backups" />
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
          <Link to="/account" className="block text-sm text-brand-700">
            Invite someone from your account
          </Link>
        </Card>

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

        <div className="pb-4">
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
