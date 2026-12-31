import { Fragment, type ReactNode } from "react";
import { useLocale } from "../lib/i18n";

/** Draws everything inside it afresh when the language changes, so nothing is left in the old one. */
export function Localised({ children }: { children: ReactNode }) {
  return <Fragment key={useLocale()}>{children}</Fragment>;
}
