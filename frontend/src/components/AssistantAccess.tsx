import { useState } from "react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { Bot, Check, Copy, KeyRound, Trash2 } from "lucide-react";
import { api } from "../api/client";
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

const day = (iso: string) => new Date(iso).toLocaleDateString("en-GB", { day: "numeric", month: "short", year: "numeric" });

/** The MCP setup command for Claude Code, with the token filled in. */
export function claudeCommand(url: string, token: string) {
  return `claude mcp add --transport http lekker ${url} --header "Authorization: Bearer ${token}"`;
}

function CopyButton({ text, label }: { text: string; label: string }) {
  const [copied, setCopied] = useState(false);
  return (
    <Button
      variant="secondary"
      className="w-full"
      onClick={async () => {
        await navigator.clipboard?.writeText(text);
        setCopied(true);
      }}
    >
      {copied ? <Check className="size-4" /> : <Copy className="size-4" />} {label}
    </Button>
  );
}

/** Settings for AI assistants: how to connect over MCP, then the API keys they sign in with, as two cards. */
export function AssistantAccess() {
  const url = `${window.location.origin}/api/mcp`;
  return (
    <>
      <McpSetup url={url} />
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
        <h2 className="font-semibold">AI assistants</h2>
      </div>
      <p className="text-sm text-stone-600">
        Let Claude or another assistant read and change your recipes, shopping list, meal plan and freezer. Add Lekker to it as an MCP
        server at this address, signed in with an API key from below.
      </p>
      <div className="rounded-xl bg-stone-100 px-3 py-2 text-sm">
        <div className="text-xs text-stone-500">MCP server address</div>
        <div className="font-mono break-all">{url}</div>
      </div>
      <CopyButton text={url} label="Copy address" />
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
        <h2 className="font-semibold">API keys</h2>
      </div>
      <p className="text-sm text-stone-600">Keys let assistants and Home Assistant use Lekker. Each key is yours and works in this household only. Remove a key to cut off whatever uses it.</p>

      {created ? (
        <div className="space-y-2 rounded-xl bg-brand-50 p-3 text-sm">
          <p className="font-medium">Here's the key for “{created.name}”. Copy it now: it won't be shown again.</p>
          <div className="font-mono text-xs break-all">{created.token}</div>
          <CopyButton text={created.token} label="Copy key" />
          <p className="pt-1 text-xs text-stone-600">For Claude Code, run:</p>
          <div className="font-mono text-xs break-all">{claudeCommand(url, created.token)}</div>
          <CopyButton text={claudeCommand(url, created.token)} label="Copy command" />
          <Button variant="ghost" className="w-full" onClick={() => setCreated(null)}>
            Done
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
          <Input aria-label="Key name" value={name} onChange={(e) => setName(e.target.value)} placeholder="e.g. Claude on my laptop" />
          <Button type="submit" busy={create.isPending} disabled={!name.trim()}>
            New key
          </Button>
        </form>
      )}
      <ErrorText error={create.error ?? revoke.error ?? tokens.error} />

      {(tokens.data?.length ?? 0) > 0 && (
        <ul className="divide-y divide-stone-100">
          {tokens.data!.map((t) => (
            <li key={t.id} className="flex items-center gap-2 py-2">
              <div className="flex-1">
                <div className="font-medium">{t.name}</div>
                <div className="text-xs text-stone-500">
                  Made {day(t.createdAt)} · {t.lastUsedAt ? `last used ${day(t.lastUsedAt)}` : "not used yet"}
                </div>
              </div>
              <IconButton aria-label={`Remove key ${t.name}`} onClick={() => revoke.mutate(t.id)}>
                <Trash2 className="size-4" />
              </IconButton>
            </li>
          ))}
        </ul>
      )}
    </Card>
  );
}
