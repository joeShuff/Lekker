import { t } from "@lingui/core/macro";
import { twMerge } from "tailwind-merge";
import type { ButtonHTMLAttributes, ComponentProps, ReactNode, SelectHTMLAttributes } from "react";
import { ArrowLeft, Check, Loader2 } from "lucide-react";
import { Link, useNavigate } from "react-router";
import { serverText } from "../lib/serverText";

/** Joins class names. Later Tailwind classes win over earlier ones ("w-24" beats the field's "w-full"). */
export function cx(...parts: (string | false | null | undefined)[]) {
  return twMerge(parts.filter(Boolean).join(" "));
}

type Variant = "primary" | "secondary" | "ghost" | "danger";

export function Button({
  variant = "primary",
  className,
  busy,
  disabled,
  children,
  ...props
}: ButtonHTMLAttributes<HTMLButtonElement> & { variant?: Variant; busy?: boolean }) {
  const styles: Record<Variant, string> = {
    primary: "bg-brand-600 text-white hover:bg-brand-700 dark:hover:bg-brand-500 disabled:bg-brand-600/50",
    secondary: "bg-surface text-brand-700 border border-brand-100 hover:bg-brand-50",
    ghost: "text-brand-700 hover:bg-brand-50",
    danger: "bg-surface text-red-700 border border-red-200 hover:bg-red-50",
  };
  return (
    <button
      className={cx(
        "inline-flex items-center justify-center gap-2 rounded-xl px-4 py-2.5 text-sm font-medium transition-colors disabled:cursor-not-allowed",
        styles[variant],
        className,
      )}
      disabled={busy || disabled}
      {...props}
    >
      {busy && <Loader2 className="size-4 animate-spin" />}
      {children}
    </button>
  );
}

export function IconButton({ className, ...props }: ButtonHTMLAttributes<HTMLButtonElement>) {
  return (
    <button
      className={cx("inline-flex size-10 items-center justify-center rounded-full text-brand-700 hover:bg-brand-50", className)}
      {...props}
    />
  );
}

const fieldClass =
  "w-full rounded-xl border border-stone-200 bg-surface px-3 py-2.5 text-base outline-none focus:border-brand-500 focus:ring-2 focus:ring-brand-100";

export function Input({ className, ...props }: ComponentProps<"input">) {
  return <input className={cx(fieldClass, className)} {...props} />;
}

export function Textarea({ className, ...props }: ComponentProps<"textarea">) {
  return <textarea className={cx(fieldClass, className)} {...props} />;
}

/** Browsers ignore line height on selects, so the minimum height keeps them level with an Input beside them. */
export function Select({ className, ...props }: SelectHTMLAttributes<HTMLSelectElement>) {
  return <select className={cx(fieldClass, "min-h-[calc(2.75rem+2px)]", className)} {...props} />;
}

export function Field({ label, hint, children }: { label: string; hint?: string; children: ReactNode }) {
  return (
    <label className="block space-y-1">
      <span className="block text-sm font-medium text-stone-700">{label}</span>
      {children}
      {hint && <span className="block text-xs text-stone-500">{hint}</span>}
    </label>
  );
}

export function Card({ className, children }: { className?: string; children: ReactNode }) {
  return <div className={cx("rounded-2xl bg-surface p-4 shadow-sm ring-1 ring-stone-100", className)}>{children}</div>;
}

export function PageHeader({ title, actions, back }: { title: ReactNode; actions?: ReactNode; back?: ReactNode }) {
  return (
    <header className="sticky top-0 z-10 flex items-center gap-2 bg-cream/95 px-4 py-3 backdrop-blur">
      {back}
      <h1 className="flex-1 truncate text-xl font-semibold">{title}</h1>
      {actions}
    </header>
  );
}

/** The box of a tickable row. The row's button does the ticking. */
export function TickBox({ on }: { on: boolean }) {
  return (
    <span className={cx("flex size-6 shrink-0 items-center justify-center rounded-md border", on ? "border-brand-600 bg-brand-600 text-white" : "border-stone-300")}>
      {on && <Check className="size-4" />}
    </span>
  );
}

export function Spinner() {
  return (
    <div className="flex justify-center p-8 text-brand-600">
      <Loader2 className="size-6 animate-spin" />
    </div>
  );
}

export function ErrorText({ error }: { error: unknown }) {
  if (!error) return null;
  const message = serverText(error instanceof Error ? error.message : String(error));
  return <p className="rounded-lg bg-red-50 px-3 py-2 text-sm text-red-700">{message}</p>;
}

export function Empty({ icon, title, children }: { icon?: ReactNode; title: string; children?: ReactNode }) {
  return (
    <div className="flex flex-col items-center gap-2 px-6 py-12 text-center text-stone-500">
      {icon && <div className="text-brand-500">{icon}</div>}
      <p className="font-medium text-stone-700">{title}</p>
      {children}
    </div>
  );
}

export function Chip({ active, className, ...props }: ButtonHTMLAttributes<HTMLButtonElement> & { active?: boolean }) {
  return (
    <button
      type="button"
      className={cx(
        "rounded-full border px-3 py-1 text-sm whitespace-nowrap",
        active ? "border-brand-600 bg-brand-600 text-white" : "border-stone-200 bg-surface text-stone-700",
        className,
      )}
      {...props}
    />
  );
}

/** Goes back to the previous page in the app, or to [to] when the page was opened directly. */
export function BackLink({ to }: { to: string }) {
  const navigate = useNavigate();
  const canGoBack = ((window.history.state as { idx?: number } | null)?.idx ?? 0) > 0;
  return (
    <Link
      to={to}
      onClick={(e) => {
        if (!canGoBack) return;
        e.preventDefault();
        navigate(-1);
      }}
      aria-label={t`Back`}
      className="inline-flex size-10 items-center justify-center rounded-full text-brand-700 hover:bg-brand-50">
      <ArrowLeft className="size-5" />
    </Link>
  );
}
