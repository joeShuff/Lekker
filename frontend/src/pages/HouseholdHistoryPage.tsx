import { useMemo, useState } from "react";
import { useHouseholdHistory } from "../api/history";
import { useFeatures } from "../api/hooks";
import type { Features, HistoryArea } from "../api/types";
import { HistoryList } from "../components/HistoryRow";
import { BackLink, Chip, PageHeader } from "../components/ui";

const areas: { area: HistoryArea; label: string; about: string }[] = [
  { area: "plan", label: "Plan", about: "on your meal plan" },
  { area: "shopping", label: "Shopping", about: "with your shopping" },
  { area: "freezer", label: "Freezer", about: "in the freezer, fridge and cupboard" },
  { area: "recipes", label: "Recipes", about: "to your recipes" },
  { area: "household", label: "People & settings", about: "with people, settings and imports" },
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
      <PageHeader title="Household history" back={<BackLink to="/household" />} />
      <div className="space-y-3 px-4 pb-6">
        <div className="-mx-4 flex gap-2 overflow-x-auto px-4 pb-1">
          <Chip active={!area} aria-pressed={!area} onClick={() => setPicked(null)}>Everything</Chip>
          {shown.map((a) => <Chip key={a.area} active={a === area} aria-pressed={a === area} onClick={() => setPicked(a.area)}>{a.label}</Chip>)}
        </div>
        <HistoryList entries={entries} error={history.error} about={area?.about ?? "in your household"} />
      </div>
    </>
  );
}
