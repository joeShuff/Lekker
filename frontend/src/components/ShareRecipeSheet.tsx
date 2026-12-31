import { t } from "@lingui/core/macro";
import { Trans } from "@lingui/react/macro";
import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Check, Copy, Link2, Lock, Share2 } from "lucide-react";
import { api } from "../api/client";
import type { Recipe, RecipeShare, RecipeShareInput } from "../api/types";
import { sharePath } from "../lib/share";
import { Sheet } from "./Sheet";
import { Button, ErrorText, Input, Spinner, TickBox } from "./ui";

/** Makes, passes on, sets up and ends a recipe's public link. */
export function ShareRecipeSheet({ recipe, onClose }: { recipe: Pick<Recipe, "id" | "name">; onClose: () => void }) {
  const qc = useQueryClient();
  const [copied, setCopied] = useState(false);
  const path = `/api/recipes/${recipe.id}/share`;
  const queryKey = ["recipes", recipe.id, "share"];
  const share = useQuery({ queryKey, queryFn: () => api.get<RecipeShare>(path) });
  const start = useMutation({
    mutationFn: () => api.post<RecipeShare>(path),
    onSuccess: (s) => qc.setQueryData(queryKey, s),
  });
  const stop = useMutation({
    mutationFn: () => api.delete(path),
    onSuccess: () => {
      setCopied(false);
      qc.setQueryData(queryKey, { hasPassword: false, showNotes: true, showComments: false, allowPdf: true } satisfies RecipeShare);
    },
  });
  const change = useMutation({
    mutationFn: (input: RecipeShareInput) => api.patch<RecipeShare>(path, input),
    onSuccess: (s) => qc.setQueryData(queryKey, s),
  });

  const token = share.data?.token;
  const url = token ? window.location.origin + sharePath(token) : "";
  return (
    <Sheet open onClose={onClose} title={t`Share recipe`}>
      <div className="space-y-3">
        {share.isPending ? (
          <Spinner />
        ) : token ? (
          <>
            <p className="text-sm text-stone-600">
              {share.data?.hasPassword
                ? <Trans>Anyone with this link and the password can read the recipe and its photos, but not change anything. It always shows the latest version.</Trans>
                : <Trans>Anyone with this link can read the recipe and its photos, but not change anything. It always shows the latest version.</Trans>}
            </p>
            <Input aria-label={t`Link`} readOnly value={url} onFocus={(e) => e.target.select()} />
            <div className="flex gap-2">
              {/* Browsers only allow copying over https; otherwise the link above can be selected. */}
              {!!navigator.clipboard && (
                <Button
                  variant="secondary"
                  className="flex-1"
                  onClick={() => navigator.clipboard.writeText(url).then(() => setCopied(true), () => {})}
                >
                  {copied ? <Check className="size-4" /> : <Copy className="size-4" />} {copied ? t`Copied` : t`Copy link`}
                </Button>
              )}
              {!!navigator.share && (
                <Button className="flex-1" onClick={() => navigator.share({ title: recipe.name, url }).catch(() => {})}>
                  <Share2 className="size-4" /> <Trans>Send</Trans>
                </Button>
              )}
            </div>
            <ShareSettings share={share.data!} busy={change.isPending} onChange={(input) => change.mutateAsync(input)} />
            <Button
              variant="danger"
              className="w-full"
              busy={stop.isPending}
              onClick={() => confirm(t`Stop sharing? This link will stop working for good.`) && stop.mutate()}
            >
              <Trans>Stop sharing</Trans>
            </Button>
          </>
        ) : share.data ? (
          <>
            <p className="text-sm text-stone-600">
              <Trans>Make a link that anyone can open, without a Lekker account. They can read the recipe but not change it. You can add a password, choose what it shows, and stop sharing at any time.</Trans>
            </p>
            <Button className="w-full" busy={start.isPending} onClick={() => start.mutate()}>
              <Link2 className="size-4" /> <Trans>Make a public link</Trans>
            </Button>
          </>
        ) : null}
        <ErrorText error={share.error ?? start.error ?? stop.error ?? change.error} />
      </div>
    </Sheet>
  );
}

/** What the link shows, and its password. Each change saves straight away. */
function ShareSettings({ share, busy, onChange }: { share: RecipeShare; busy: boolean; onChange: (input: RecipeShareInput) => Promise<unknown> }) {
  const [password, setPassword] = useState<string | null>(null);
  const options = [
    { key: "showNotes", label: t`Show notes`, detail: t`The notes at the bottom of the recipe` },
    { key: "showComments", label: t`Show comments`, detail: t`What you wrote each time you ate it, with the date and photos` },
    { key: "allowPdf", label: t`Download PDF`, detail: t`A button to save the recipe as a PDF` },
  ] as const;
  return (
    <ul className="divide-y divide-stone-100 rounded-2xl bg-surface ring-1 ring-stone-100">
      {options.map((o) => (
        <li key={o.key}>
          <button
            type="button"
            role="checkbox"
            aria-checked={share[o.key]}
            disabled={busy}
            className="flex w-full items-center gap-3 px-3 py-2 text-left"
            onClick={() => onChange({ [o.key]: !share[o.key] }).catch(() => {})}
          >
            <TickBox on={share[o.key]} />
            <span>
              <span className="font-medium">{o.label}</span>
              <span className="block text-xs text-stone-500">{o.detail}</span>
            </span>
          </button>
        </li>
      ))}
      <li className="px-3 py-2">
        <div className="flex items-center gap-3">
          <span className="flex size-6 shrink-0 items-center justify-center text-brand-600"><Lock className="size-5" /></span>
          <span className="flex-1">
            <span className="font-medium"><Trans>Password</Trans></span>
            <span className="block text-xs text-stone-500">{share.hasPassword ? t`Needed to open the link` : t`Not needed`}</span>
          </span>
          {password === null && (
            <>
              <Button variant="ghost" className="px-2" onClick={() => setPassword("")}>{share.hasPassword ? t`Change` : t`Add`}</Button>
              {share.hasPassword && (
                <Button variant="ghost" className="px-2" disabled={busy} onClick={() => onChange({ password: "" }).catch(() => {})}><Trans>Remove</Trans></Button>
              )}
            </>
          )}
        </div>
        {password !== null && (
          <form
            className="mt-2 space-y-2"
            onSubmit={(e) => {
              e.preventDefault();
              onChange({ password }).then(() => setPassword(null), () => {});
            }}
          >
            {/* Shown as typed: it's for passing on, and Lekker can't show it again. */}
            <Input aria-label={t`New password`} autoFocus autoComplete="off" autoCapitalize="none" minLength={4} value={password} onChange={(e) => setPassword(e.target.value)} />
            <p className="text-xs text-stone-500"><Trans>Keep a note of it, as it won't be shown again. Anyone who already has the link will need it too.</Trans></p>
            <div className="flex gap-2">
              <Button type="button" variant="secondary" className="flex-1" onClick={() => setPassword(null)}><Trans>Cancel</Trans></Button>
              <Button type="submit" className="flex-1" busy={busy} disabled={password.length < 4}><Trans>Save password</Trans></Button>
            </div>
          </form>
        )}
      </li>
    </ul>
  );
}
