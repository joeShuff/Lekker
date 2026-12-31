import { i18n } from "@lingui/core";
import { TransNoContext, type TransProps } from "@lingui/react/server";

/** What the <Trans> macro becomes: text in the app's language. Import the macro from "@lingui/react/macro", not this. */
export const Trans = (props: TransProps) => <TransNoContext {...props} lingui={{ i18n }} />;
