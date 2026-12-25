import { useState, type FormEvent } from "react";
import { useMutation, useQuery } from "@tanstack/react-query";
import { api } from "../api/client";
import { useSetMe } from "../api/hooks";
import type { Me } from "../api/types";
import { Button, ErrorText, Field, Input } from "../components/ui";
import { Logo } from "../components/Logo";
import { forgetInvite } from "../lib/invite";

export function AuthPage() {
  const invite = new URLSearchParams(window.location.search).get("invite") ?? "";
  const status = useQuery({
    queryKey: ["auth-status"],
    queryFn: () => api.get<{ registrationOpen: boolean }>("/api/auth/status"),
  });
  const [mode, setMode] = useState<"login" | "register">(invite ? "register" : "login");
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [displayName, setDisplayName] = useState("");
  const [inviteCode, setInviteCode] = useState(invite);
  const setMe = useSetMe();

  const submit = useMutation({
    mutationFn: () =>
      mode === "login"
        ? api.post<Me>("/api/auth/login", { email, password })
        : api.post<Me>("/api/auth/register", { email, password, displayName, inviteCode: inviteCode || null }),
    onSuccess: (me) => {
      if (mode === "register" && inviteCode) forgetInvite();
      setMe(me);
    },
  });

  const onSubmit = (e: FormEvent) => {
    e.preventDefault();
    submit.mutate();
  };

  const needsInvite = mode === "register" && status.data && !status.data.registrationOpen;

  return (
    <div className="mx-auto flex min-h-dvh max-w-sm flex-col justify-center gap-6 p-6">
      <div className="text-center">
        <h1 className="sr-only">Lekker</h1>
        <Logo size="lg" />
        <p className="mt-3 font-display text-lg text-ink">Cook it, shop it, freeze it.</p>
        <p className="text-sm text-stone-500">Recipes, shopping lists and the freezer for your whole household.</p>
      </div>
      <form onSubmit={onSubmit} className="space-y-4">
        {mode === "register" && (
          <Field label="Your name">
            <Input value={displayName} onChange={(e) => setDisplayName(e.target.value)} autoComplete="name" required />
          </Field>
        )}
        <Field label="Email">
          <Input type="email" value={email} onChange={(e) => setEmail(e.target.value)} autoComplete="email" required />
        </Field>
        <Field label="Password" hint={mode === "register" ? "At least 8 characters" : undefined}>
          <Input
            type="password"
            value={password}
            onChange={(e) => setPassword(e.target.value)}
            autoComplete={mode === "login" ? "current-password" : "new-password"}
            required
          />
        </Field>
        {mode === "register" && (
          <Field label={needsInvite ? "Invite code" : "Invite code (optional)"} hint="Ask someone in your household for one">
            <Input value={inviteCode} onChange={(e) => setInviteCode(e.target.value.toUpperCase())} required={!!needsInvite} />
          </Field>
        )}
        <ErrorText error={submit.error} />
        <Button type="submit" className="w-full" busy={submit.isPending}>
          {mode === "login" ? "Sign in" : "Create account"}
        </Button>
      </form>
      <button
        className="text-sm text-brand-700 underline"
        onClick={() => {
          submit.reset();
          setMode(mode === "login" ? "register" : "login");
        }}
      >
        {mode === "login" ? "New here? Create an account" : "Already have an account? Sign in"}
      </button>
    </div>
  );
}
