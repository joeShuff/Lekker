import { i18n, type MessageDescriptor } from "@lingui/core";
import { msg, t } from "@lingui/core/macro";
import { Trans } from "@lingui/react/macro";
import { useMemo, useState } from "react";
import { useHouseholdHistory } from "../api/history";
import { useFeatures } from "../api/hooks";
import type { Features, HistoryArea } from "../api/types";
import { HistoryList } from "../components/HistoryRow";
import { BackLink, Chip, PageHeader } from "../components/ui";

const areas: { area: HistoryArea; label: MessageDescriptor; about: MessageDescriptor }[] = [
  { area: "plan", label: msg`Plan`, about: msg`What happened on your meal plan in the last two weeks, newest first.` },
  { area: "shopping", label: msg`Shopping`, about: msg`What happened with your shopping in the last two weeks, newest first.` },
  { area: "freezer", label: msg`Freezer`, about: msg`What happened in the freezer, fridge and cupboard in the last two weeks, newest first.` },
  { area: "recipes", label: msg`Recipes`, about: msg`What happened to your recipes in the last two weeks, newest first.` },
  { area: "household", label: msg`People & settings`, about: msg`What happened with people, settings and imports in the last two weeks, newest first.` },
];

/** Everything that happened in the household lately: the plan, shopping, freezer, recipes, people and settings together. */
export function HouseholdHistoryPage() {
  const features = useFeatures();
  const history = useHouseholdHistory();
  const [picked, setPicked] = useState<HistoryArea | null>(null);
  // What the household has turned off stays out of sight here too.
  const shown = areas.filter(({ area }) => features[area as keyof Features] !== false);
  const area = shown.find((a) => a.area === picked);
  const showing = (area ? [area] : shown).map((a) => a.area).join();
  const entries = useMemo(() => history.data?.filter((e) => showing.split(",").includes(e.area)), [history.data, showing]);
  return (
    <>
      <PageHeader title={t`Household history`} back={<BackLink to="/household" />} />
      <div className="space-y-3 px-4 pb-6">
        <div className="-mx-4 flex gap-2 overflow-x-auto px-4 pb-1">
          <Chip active={!area} aria-pressed={!area} onClick={() => setPicked(null)}><Trans>Everything</Trans></Chip>
          {shown.map((a) => <Chip key={a.area} active={a === area} aria-pressed={a === area} onClick={() => setPicked(a.area)}>{i18n._(a.label)}</Chip>)}
        </div>
        <HistoryList entries={entries} error={history.error} about={area ? i18n._(area.about) : t`What happened in your household in the last two weeks, newest first.`} />
      </div>
    </>
  );
}
