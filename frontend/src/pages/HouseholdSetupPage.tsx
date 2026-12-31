import { t } from "@lingui/core/macro";
import { Trans } from "@lingui/react/macro";
import { useLogout } from "../api/hooks";
import type { Me } from "../api/types";
import { HouseholdForms } from "../components/HouseholdForms";

export function HouseholdSetupPage({ me }: { me: Me }) {
  const logout = useLogout();
  const invite = new URLSearchParams(window.location.search).get("invite") ?? "";

  return (
    <div className="mx-auto flex min-h-dvh max-w-sm flex-col justify-center gap-4 p-6">
      <h1 className="text-2xl font-semibold"><Trans>Hi {me.displayName}</Trans></h1>
      <p className="text-stone-600"><Trans>Recipes, lists and the freezer belong to a household. Start one, or join someone else's.</Trans></p>
      <HouseholdForms defaultName={t`${me.displayName}'s home`} initialCode={invite} />
      <button className="text-sm text-stone-500 underline" onClick={() => logout.mutate()}>
        <Trans>Sign out</Trans>
      </button>
    </div>
  );
}
