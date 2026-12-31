import { t } from "@lingui/core/macro";
import { Trans } from "@lingui/react/macro";
import { useState } from "react";
import { useMutation } from "@tanstack/react-query";
import { api } from "../api/client";
import { useSetMe } from "../api/hooks";
import type { Me } from "../api/types";
import { forgetInvite } from "../lib/invite";
import { RestoreFromFile } from "./RestoreFromFile";
import { Button, Card, ErrorText, Field, Input } from "./ui";

/** Start a household, join one with an invite code or bring one back from a backup. Either way it becomes the current household. */
export function HouseholdForms({ defaultName, initialCode = "", onDone }: { defaultName: string; initialCode?: string; onDone?: () => void }) {
  const [name, setName] = useState(defaultName);
  const [code, setCode] = useState(initialCode.toUpperCase());
  const setMe = useSetMe();
  const done = (me: Me) => {
    setMe(me);
    onDone?.();
  };
  const create = useMutation({ mutationFn: () => api.post<Me>("/api/households", { name }), onSuccess: done });
  const join = useMutation({ mutationFn: () => api.post<Me>("/api/households/join", { code }), onSuccess: (me) => { forgetInvite(); done(me); } });

  return (
    <>
      <Card className="space-y-3">
        <Field label={t`Household name`}>
          <Input value={name} onChange={(e) => setName(e.target.value)} />
        </Field>
        <ErrorText error={create.error} />
        <Button className="w-full" busy={create.isPending} onClick={() => create.mutate()} disabled={!name.trim()}>
          <Trans>Create household</Trans>
        </Button>
      </Card>
      <Card className="space-y-3">
        <Field label={t`Invite code`}>
          <Input value={code} onChange={(e) => setCode(e.target.value.toUpperCase())} placeholder={t`e.g. 7KQ2XA9B`} />
        </Field>
        {initialCode && (
          <p className="text-sm text-stone-500"><Trans>Joining shows you that household instead of your own. Only join if you know who sent you the link.</Trans></p>
        )}
        <ErrorText error={join.error} />
        <Button variant="secondary" className="w-full" busy={join.isPending} onClick={() => join.mutate()} disabled={!code.trim()}>
          <Trans>Join household</Trans>
        </Button>
      </Card>
      <Card className="space-y-3">
        <p className="text-sm text-stone-600"><Trans>Got a backup from Lekker, here or on another server? It comes back as a household of its own.</Trans></p>
        <RestoreFromFile onDone={onDone} />
      </Card>
    </>
  );
}
