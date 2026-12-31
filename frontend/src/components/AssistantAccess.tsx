import { t } from "@lingui/core/macro";
import { Trans } from "@lingui/react/macro";
import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Bot, KeyRound, Trash2 } from "lucide-react";
import { api } from "../api/client";
import { dateLocale } from "../lib/i18n";
import { CopyButton } from "./CopyButton";
import { HomeAssistantSetup } from "./HomeAssistantSetup";
import { Button, Card, ErrorText, IconButton, Input } from "./ui";

export interface ApiToken {
  id: number;
  name: string;
  createdAt: string;
  lastUsedAt?: string | null;
}

interface NewApiToken extends ApiToken {
  token: string;
}

const day = (iso: string) => new Date(iso).toLocaleDateString(dateLocale(), { day: "numeric", month: "short", year: "numeric" });

/** The MCP setup command for Claude Code, with the token filled in. */
export function claudeCommand(url: string, token: string) {
  return `claude mcp add --transport http lekker ${url} --header "Authorization: Bearer ${token}"`;
}

/** Settings for what else can use Lekker: AI assistants over MCP, Home Assistant, then the API keys they sign in with. */
export function AssistantAccess({ householdName }: { householdName?: string }) {
  const url = `${window.location.origin}/api/mcp`;
  return (
    <>
      <McpSetup url={url} />
      <HomeAssistantSetup householdName={householdName} />
      <ApiKeys url={url} />
    </>
  );
}

/** Where an assistant such as Claude connects. */
export function McpSetup({ url }: { url: string }) {
  return (
    <Card className="space-y-3">
      <div className="flex items-center gap-2">
        <Bot className="size-5 text-brand-600" />
        <h2 className="font-semibold"><Trans>AI assistants</Trans></h2>
      </div>
      <p className="text-sm text-stone-600">
        <Trans>Let Claude or another assistant read and change your recipes, shopping list, meal plan and freezer. Add Lekker to it as an MCP
        server at this address, signed in with an API key from below.</Trans>
      </p>
      <div className="rounded-xl bg-stone-100 px-3 py-2 text-sm">
        <div className="text-xs text-stone-500"><Trans>MCP server address</Trans></div>
        <div className="font-mono break-all">{url}</div>
      </div>
      <CopyButton text={url} label={t`Copy address`} />
    </Card>
  );
}

/** Personal API keys, used by assistants connecting over MCP and by Home Assistant. */
export function ApiKeys({ url }: { url: string }) {
  const qc = useQueryClient();
  const [name, setName] = useState("Claude");
  const [created, setCreated] = useState<NewApiToken | null>(null);
  const tokens = useQuery({ queryKey: ["tokens"], queryFn: () => api.get<ApiToken[]>("/api/tokens") });
  const create = useMutation({
    mutationFn: () => api.post<NewApiToken>("/api/tokens", { name }),
    onSuccess: (t) => {
      setCreated(t);
      qc.invalidateQueries({ queryKey: ["tokens"] });
    },
  });
  const revoke = useMutation({
    mutationFn: (id: number) => api.delete(`/api/tokens/${id}`),
    onSuccess: () => qc.invalidateQueries({ queryKey: ["tokens"] }),
  });

  return (
    <Card className="space-y-3">
      <div className="flex items-center gap-2">
        <KeyRound className="size-5 text-brand-600" />
        <h2 className="font-semibold"><Trans>API keys</Trans></h2>
      </div>
      <p className="text-sm text-stone-600"><Trans>Keys let assistants and Home Assistant use Lekker. Each key is yours and works in this household only. Remove a key to cut off whatever uses it.</Trans></p>

      {created ? (
        <div className="space-y-2 rounded-xl bg-brand-50 p-3 text-sm">
          <p className="font-medium"><Trans>Here's the key for “{created.name}”. Copy it now: it won't be shown again.</Trans></p>
          <div className="font-mono text-xs break-all">{created.token}</div>
          <CopyButton text={created.token} label={t`Copy key`} />
          <p className="pt-1 text-xs text-stone-600"><Trans>For Claude Code, run:</Trans></p>
          <div className="font-mono text-xs break-all">{claudeCommand(url, created.token)}</div>
          <CopyButton text={claudeCommand(url, created.token)} label={t`Copy command`} />
          <Button variant="ghost" className="w-full" onClick={() => setCreated(null)}>
            <Trans>Done</Trans>
          </Button>
        </div>
      ) : (
        <form
          className="flex gap-2"
          onSubmit={(e) => {
            e.preventDefault();
            create.mutate();
          }}
        >
          <Input aria-label={t`Key name`} value={name} onChange={(e) => setName(e.target.value)} placeholder={t`e.g. Claude on my laptop`} />
          <Button type="submit" busy={create.isPending} disabled={!name.trim()}>
            <Trans>New key</Trans>
          </Button>
        </form>
      )}
      <ErrorText error={create.error ?? revoke.error ?? tokens.error} />

      {(tokens.data?.length ?? 0) > 0 && (
        <ul className="divide-y divide-stone-100">
          {tokens.data!.map((token) => (
            <li key={token.id} className="flex items-center gap-2 py-2">
              <div className="flex-1">
                <div className="font-medium">{token.name}</div>
                <div className="text-xs text-stone-500">
                  {token.lastUsedAt ? t`Made ${day(token.createdAt)} · last used ${day(token.lastUsedAt)}` : t`Made ${day(token.createdAt)} · not used yet`}
                </div>
              </div>
              <IconButton aria-label={t`Remove key ${token.name}`} onClick={() => revoke.mutate(token.id)}>
                <Trash2 className="size-4" />
              </IconButton>
            </li>
          ))}
        </ul>
      )}
    </Card>
  );
}
