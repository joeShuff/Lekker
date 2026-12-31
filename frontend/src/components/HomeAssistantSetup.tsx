import { t } from "@lingui/core/macro";
import { Trans } from "@lingui/react/macro";
import type { ReactNode } from "react";
import { ExternalLink, HousePlug } from "lucide-react";
import { CopyButton } from "./CopyButton";
import { Card } from "./ui";

// "My Home Assistant" links: they open the right page in the reader's own Home Assistant.
export const MARKETPLACE_LINK =
  "https://my.home-assistant.io/redirect/marketplace_repository/?owner=joeShuff&repository=lekker-homeassistant&category=integration";
export const ADD_INTEGRATION_LINK = "https://my.home-assistant.io/redirect/config_flow_start/?domain=lekker";

/** How to connect this household to Home Assistant: download the integration, make a key, then add the integration. */
export function HomeAssistantSetup({ householdName }: { householdName?: string }) {
  return (
    <Card className="space-y-3">
      <div className="flex items-center gap-2">
        <HousePlug className="size-5 text-brand-600" />
        <h2 className="font-semibold"><Trans>Home Assistant</Trans></h2>
      </div>
      <p className="text-sm text-stone-600">
        {householdName
          ? <Trans>See {householdName}'s meal plan, shopping lists and freezer in Home Assistant, and change the lists from there.</Trans>
          : <Trans>See your household's meal plan, shopping lists and freezer in Home Assistant, and change the lists from there.</Trans>}
      </p>
      <ol className="list-decimal space-y-4 pl-5 text-sm marker:font-medium marker:text-stone-500">
        <li className="space-y-2">
          <p><Trans>Download Lekker from the Marketplace. Restart Home Assistant if it asks you to.</Trans></p>
          <HomeAssistantLink href={MARKETPLACE_LINK}><Trans>Open in the Marketplace</Trans></HomeAssistantLink>
        </li>
        <li><Trans>Make an API key below, named Home Assistant so you'll recognise it, and copy it.</Trans></li>
        <li className="space-y-2">
          <p>
            <Trans>Add the integration, with the key and this address: <span className="font-mono break-all">{window.location.origin}</span></Trans>
          </p>
          <CopyButton text={window.location.origin} label={t`Copy Lekker's address`} />
          <HomeAssistantLink href={ADD_INTEGRATION_LINK}><Trans>Add the integration</Trans></HomeAssistantLink>
        </li>
      </ol>
      <p className="text-xs text-stone-500">
        <Trans>Needs Home Assistant 2026.11 or later. On 2026.10, which has no Marketplace, the first link opens HACS if you have it.{" "}
        <a href="https://github.com/joeShuff/lekker-homeassistant" target="_blank" rel="noreferrer" className="text-brand-700 underline">
          More about the integration
        </a></Trans>
      </p>
    </Card>
  );
}

function HomeAssistantLink({ href, children }: { href: string; children: ReactNode }) {
  return (
    <a
      href={href}
      target="_blank"
      rel="noreferrer"
      className="flex w-full items-center justify-center gap-2 rounded-xl border border-brand-100 bg-surface px-4 py-2.5 text-sm font-medium text-brand-700 transition-colors hover:bg-brand-50"
    >
      <ExternalLink className="size-4" /> {children}
    </a>
  );
}
