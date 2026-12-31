import { Trans } from "@lingui/react/macro";
import { cx } from "./ui";

/** The Lekker mark: app icon plus the lowercase wordmark. See BRANDING.md. */
export function Logo({ size = "md", className }: { size?: "md" | "lg"; className?: string }) {
  return (
    <span className={cx("inline-flex items-center gap-2.5", className)}>
      <img src="/icon.svg" alt="" className={size === "lg" ? "size-14" : "size-8"} />
      <span
        className={cx(
          "font-display font-semibold tracking-tight text-brand-600",
          size === "lg" ? "text-5xl" : "text-2xl",
        )}
      >
        <Trans>lekker</Trans>
      </span>
    </span>
  );
}
