import { useState } from "react";
import { useMutation } from "@tanstack/react-query";
import { api } from "../api/client";
import { useJoinedHousehold, useLogout } from "../api/hooks";
import type { JoinedHousehold, Me } from "../api/types";
import { Button, Card, ErrorText, Field, Input } from "../components/ui";

export function HouseholdSetupPage({ me }: { me: Me }) {
  const [name, setName] = useState(`${me.displayName}'s home`);
  const [code, setCode] = useState("");
  const joined = useJoinedHousehold();
  const logout = useLogout();
  const create = useMutation({ mutationFn: () => api.post<JoinedHousehold>("/api/households", { name }), onSuccess: joined });
  const join = useMutation({ mutationFn: () => api.post<JoinedHousehold>("/api/households/join", { code }), onSuccess: joined });

  return (
    <div className="mx-auto flex min-h-dvh max-w-sm flex-col justify-center gap-4 p-6">
      <h1 className="text-2xl font-semibold">Hi {me.displayName}</h1>
      <p className="text-stone-600">Recipes, lists and the freezer belong to a household. Start one, or join someone else's.</p>
      <Card className="space-y-3">
        <Field label="Household name">
          <Input value={name} onChange={(e) => setName(e.target.value)} />
        </Field>
        <ErrorText error={create.error} />
        <Button className="w-full" busy={create.isPending} onClick={() => create.mutate()} disabled={!name.trim()}>
          Create household
        </Button>
      </Card>
      <Card className="space-y-3">
        <Field label="Invite code">
          <Input value={code} onChange={(e) => setCode(e.target.value.toUpperCase())} placeholder="e.g. 7KQ2XA9B" />
        </Field>
        <ErrorText error={join.error} />
        <Button variant="secondary" className="w-full" busy={join.isPending} onClick={() => join.mutate()} disabled={!code.trim()}>
          Join household
        </Button>
      </Card>
      <button className="text-sm text-stone-500 underline" onClick={() => logout.mutate()}>
        Sign out
      </button>
    </div>
  );
}
