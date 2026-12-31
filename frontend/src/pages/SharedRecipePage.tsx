import { t } from "@lingui/core/macro";
import { Trans } from "@lingui/react/macro";
import { useState } from "react";
import { useMutation, useQuery } from "@tanstack/react-query";
import { Clock, ExternalLink, FileDown, Lock, Minus, Plus, Users } from "lucide-react";
import { api, ApiError } from "../api/client";
import type { SharedRecipe } from "../api/types";
import { Logo } from "../components/Logo";
import { sharePath } from "../lib/share";
import { TimerBar } from "../components/TimerBar";
import { RichText } from "../components/RichText";
import { Button, Card, Empty, ErrorText, IconButton, Input, Spinner } from "../components/ui";
import { formatDate, formatMinutes } from "../lib/time";
import { formatQuantity } from "../lib/units";
import { useWakeLock } from "../lib/wakeLock";
import { StepText, TimeChip, groupBySection, ingredientName, useStepTimers } from "./RecipePage";

/** A recipe opened from its public link: read only, and needs no sign-in. */
export function SharedRecipePage({ token }: { token: string }) {
  const recipe = useQuery({
    queryKey: ["shared", token],
    queryFn: () => api.get<SharedRecipe>(`/api/shared/${token}`),
    // Always asks the server, even with a recent copy, as sharing may have stopped since.
    staleTime: 0,
    // A wrong link or a missing password won't get better by trying again.
    retry: (failures, e) => failures < 1 && !(e instanceof ApiError && e.status < 500),
  });
  // Checked before the data, which may be a copy kept from before sharing stopped or a password was added.
  const status = recipe.error instanceof ApiError ? recipe.error.status : null;
  return (
    <div className="mx-auto max-w-5xl px-4 pt-4 pb-10">
      <meta name="robots" content="noindex" />
      <header className="mb-4"><Logo /></header>
      {status === 401 ? (
        <UnlockForm token={token} onUnlocked={() => recipe.refetch()} />
      ) : status === 404 ? (
        <Empty title={t`This recipe isn't shared any more`}>
          <p><Trans>Ask whoever sent you the link for a new one.</Trans></p>
        </Empty>
      ) : recipe.data ? (
        <SharedRecipeView token={token} recipe={recipe.data} />
      ) : recipe.isPending ? (
        <Spinner />
      ) : (
        <ErrorText error={recipe.error} />
      )}
      <TimerBar shared />
    </div>
  );
}

/** Asks for the link's password. The server answers with a cookie that opens the recipe and its photos. */
function UnlockForm({ token, onUnlocked }: { token: string; onUnlocked: () => Promise<unknown> }) {
  const [password, setPassword] = useState("");
  const unlock = useMutation({
    mutationFn: async () => {
      await api.post(`/api/shared/${token}/unlock`, { password });
      await onUnlocked();
    },
  });
  return (
    <Card className="mx-auto mt-10 max-w-sm">
      <form
        className="space-y-3"
        onSubmit={(e) => {
          e.preventDefault();
          unlock.mutate();
        }}
      >
        <h1 className="flex items-center gap-2 text-lg font-semibold"><Lock className="size-5 text-brand-600" /> <Trans>This recipe needs a password</Trans></h1>
        <p className="text-sm text-stone-600"><Trans>Ask whoever sent you the link if you don't have it.</Trans></p>
        <Input aria-label={t`Password`} type="password" autoFocus autoComplete="off" value={password} onChange={(e) => setPassword(e.target.value)} />
        <ErrorText error={unlock.error} />
        <Button type="submit" className="w-full" busy={unlock.isPending} disabled={!password}><Trans>Open recipe</Trans></Button>
      </form>
    </Card>
  );
}

function SharedRecipeView({ token, recipe }: { token: string; recipe: SharedRecipe }) {
  useWakeLock();
  const timers = useStepTimers(sharePath(token), recipe);
  const [servings, setServings] = useState(recipe.servings);
  const scale = servings / recipe.servings;
  const [ovenScale, setOvenScale] = useState(recipe.ovenScale ?? "celsius");
  const photo = (id: number) => `/api/shared/${token}/photos/${id}`;
  return (
    <main className="space-y-4">
      <title>{t`${recipe.name} · Lekker`}</title>
      {recipe.photoIds.length > 0 && (
        <div className="-mx-4 flex snap-x snap-mandatory gap-2 overflow-x-auto px-4 lg:mx-0 lg:px-0">
          {recipe.photoIds.map((p) => (
            <img key={p} src={photo(p)} alt={recipe.name} className="aspect-[4/3] w-full shrink-0 snap-center rounded-2xl object-cover lg:aspect-[21/9]" />
          ))}
        </div>
      )}
      <div>
        <h1 className="text-2xl font-semibold lg:text-4xl">{recipe.name}</h1>
        {recipe.description && <p className="mt-1 text-stone-600">{recipe.description}</p>}
        <div className="mt-2 flex flex-wrap gap-x-4 gap-y-1 text-sm text-stone-600">
          {!!recipe.prepMinutes && <span><Trans>Prep {formatMinutes(recipe.prepMinutes)}</Trans></span>}
          {!!recipe.cookMinutes && <span><Trans>Cook {formatMinutes(recipe.cookMinutes)}</Trans></span>}
          {!!recipe.totalMinutes && (
            <span className="inline-flex items-center gap-1 font-medium"><Clock className="size-4" /> {formatMinutes(recipe.totalMinutes)}</span>
          )}
        </div>
        {recipe.allowPdf && (
          <a
            href={`/api/shared/${token}/pdf?servings=${servings}`}
            download
            className="mt-3 inline-flex items-center justify-center gap-2 rounded-xl border border-brand-100 bg-surface px-4 py-2.5 text-sm font-medium text-brand-700 transition-colors hover:bg-brand-50"
          >
            <FileDown className="size-4" /> <Trans>Download PDF</Trans>
          </a>
        )}
      </div>

      <div className="space-y-4 lg:grid lg:grid-cols-[minmax(0,2fr)_minmax(0,3fr)] lg:items-start lg:gap-6 lg:space-y-0">
        <Card>
          <div className="mb-2 flex items-center">
            <h2 className="flex-1 text-lg font-semibold"><Trans>Ingredients</Trans></h2>
            <div className="flex items-center gap-1 rounded-full bg-stone-100 p-1">
              <IconButton className="size-8" aria-label={t`Fewer servings`} onClick={() => setServings(Math.max(1, servings - 1))}><Minus className="size-4" /></IconButton>
              <span className="inline-flex min-w-16 items-center justify-center gap-1 text-sm font-medium"><Users className="size-4" /> {servings}</span>
              <IconButton className="size-8" aria-label={t`More servings`} onClick={() => setServings(servings + 1)}><Plus className="size-4" /></IconButton>
            </div>
          </div>
          {groupBySection(recipe.ingredients).map(([section, items]) => (
            <div key={section ?? ""} className="mt-2">
              {section && <h3 className="mt-3 mb-1 text-sm font-semibold text-stone-500">{section}</h3>}
              <ul>
                {items.map((i) => (
                  <li key={i.id} className="flex gap-3 py-1.5">
                    <span className="w-20 shrink-0 text-right font-medium tabular-nums">{formatQuantity(i.amount, i.unit, recipe.unitSystem, scale)}</span>
                    <span>
                      {ingredientName(i, i.amount == null ? null : i.amount * scale, i.unit)}
                      {i.note && <span className="text-stone-500">, {i.note}</span>}
                      {i.optional && <span className="text-stone-400"> <Trans>(optional)</Trans></span>}
                    </span>
                  </li>
                ))}
              </ul>
            </div>
          ))}
        </Card>

        <div className="space-y-4">
          {recipe.steps.length > 0 && (
            <Card>
              <h2 className="mb-2 text-lg font-semibold"><Trans>Method</Trans></h2>
              <ol className="space-y-3">
                {recipe.steps.map((s, idx) => (
                  <li key={s.id} id={`step-${idx + 1}`}>
                    <div className="flex gap-3">
                      <span className="flex size-7 shrink-0 items-center justify-center rounded-full bg-brand-600 text-sm font-semibold text-white">{idx + 1}</span>
                      <span className="flex-1">
                        <StepText text={s.text} ingredients={recipe.ingredients} system={recipe.unitSystem} scale={scale} ovenScale={ovenScale} onOvenScale={setOvenScale} onTime={(d) => timers.pickTime(idx + 1, d)} />
                        {!!s.minutes && (
                          <span className="ml-2 text-xs">
                            <TimeChip onClick={() => timers.start(idx + 1, s.minutes! * 60)}>{formatMinutes(s.minutes)}</TimeChip>
                          </span>
                        )}
                      </span>
                    </div>
                    {s.photoId && <img src={photo(s.photoId)} alt="" loading="lazy" className="mt-2 ml-10 aspect-video w-[calc(100%-2.5rem)] rounded-xl object-cover" />}
                  </li>
                ))}
              </ol>
            </Card>
          )}
          {recipe.notes && (
            <Card>
              <h2 className="mb-1 text-lg font-semibold"><Trans>Notes</Trans></h2>
              <p className="text-stone-700"><RichText text={recipe.notes} /></p>
            </Card>
          )}
          {!!recipe.comments?.length && (
            <Card>
              <h2 className="mb-1 text-lg font-semibold"><Trans>Comments</Trans></h2>
              <ul className="divide-y divide-stone-100">
                {recipe.comments.map((c, i) => (
                  <li key={i} className="py-2">
                    <div className="text-xs text-stone-500">{formatDate(c.date, { day: "numeric", month: "short", year: "numeric" })}</div>
                    {c.text && <p className="whitespace-pre-line text-stone-700">{c.text}</p>}
                    {c.photoIds.length > 0 && (
                      <div className="mt-2 flex gap-2 overflow-x-auto">
                        {c.photoIds.map((p) => (
                          <a key={p} href={photo(p)} target="_blank" rel="noreferrer">
                            <img src={`${photo(p)}?size=thumb`} alt={t`Photo of this meal`} loading="lazy" className="size-20 shrink-0 rounded-xl object-cover" />
                          </a>
                        ))}
                      </div>
                    )}
                  </li>
                ))}
              </ul>
            </Card>
          )}
          {recipe.sourceUrl && /^https?:\/\//i.test(recipe.sourceUrl) && (
            <a href={recipe.sourceUrl} target="_blank" rel="noreferrer" className="inline-flex items-center gap-1 text-sm text-brand-700 underline">
              <ExternalLink className="size-4" /> <Trans>Original recipe</Trans>
            </a>
          )}
        </div>
      </div>
      {timers.sheet}
    </main>
  );
}
