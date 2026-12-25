import { useState } from "react";
import { useMutation } from "@tanstack/react-query";
import { api } from "../api/client";
import { Button, Card, ErrorText, Field, Input } from "./ui";

/** Changing your password, which also signs out everywhere else. */
export function ChangePassword({ email }: { email: string }) {
  const [open, setOpen] = useState(false);
  const [currentPassword, setCurrent] = useState("");
  const [newPassword, setNew] = useState("");
  const change = useMutation({
    mutationFn: () => api.post<void>("/api/auth/password", { currentPassword, newPassword }),
    onSuccess: () => {
      setCurrent("");
      setNew("");
      setOpen(false);
    },
  });

  return (
    <Card className="space-y-3">
      <h2 className="font-semibold">Password</h2>
      <p className="text-sm text-stone-600">
        Changing it signs you out on every other device. API keys keep working until you remove them below.
      </p>
      {open ? (
        <form
          className="space-y-3"
          onSubmit={(e) => {
            e.preventDefault();
            change.mutate();
          }}
        >
          {/* Tells password managers whose password this is. */}
          <input type="email" value={email} autoComplete="username" readOnly hidden />
          <Field label="Current password">
            <Input type="password" value={currentPassword} onChange={(e) => setCurrent(e.target.value)} autoComplete="current-password" required />
          </Field>
          <Field label="New password" hint="At least 8 characters">
            <Input type="password" value={newPassword} onChange={(e) => setNew(e.target.value)} autoComplete="new-password" minLength={8} required />
          </Field>
          <ErrorText error={change.error} />
          <Button type="submit" className="w-full" busy={change.isPending}>
            Change password
          </Button>
        </form>
      ) : (
        <>
          {change.isSuccess && <p role="status" className="text-sm font-medium text-brand-700">Your password has been changed.</p>}
          <Button variant="secondary" className="w-full" onClick={() => setOpen(true)}>
            Change password
          </Button>
        </>
      )}
    </Card>
  );
}
