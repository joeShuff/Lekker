import { useLogout } from "../api/hooks";
import type { Me } from "../api/types";
import { HouseholdForms } from "../components/HouseholdForms";

export function HouseholdSetupPage({ me }: { me: Me }) {
  const logout = useLogout();
  const invite = new URLSearchParams(window.location.search).get("invite") ?? "";

  return (
    <div className="mx-auto flex min-h-dvh max-w-sm flex-col justify-center gap-4 p-6">
      <h1 className="text-2xl font-semibold">Hi {me.displayName}</h1>
      <p className="text-stone-600">Recipes, lists and the freezer belong to a household. Start one, or join someone else's.</p>
      <HouseholdForms defaultName={`${me.displayName}'s home`} initialCode={invite} />
      <button className="text-sm text-stone-500 underline" onClick={() => logout.mutate()}>
        Sign out
      </button>
    </div>
  );
}
