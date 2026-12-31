import { t } from "@lingui/core/macro";
import { useMemo } from "react";
import { usePlanHistory } from "../api/plan";
import { HistoryList } from "../components/HistoryRow";
import { BackLink, PageHeader } from "../components/ui";

/** Everything that happened on the meal plan lately, and who did it. */
export function PlanHistoryPage() {
  const history = usePlanHistory();
  const entries = useMemo(() => history.data?.map((meal) => ({ area: "plan" as const, at: meal.at, meal })), [history.data]);
  return (
    <>
      <PageHeader title={t`Plan history`} back={<BackLink to="/plan" />} />
      <div className="space-y-3 px-4 pb-6">
        <HistoryList entries={entries} error={history.error} about={t`What happened on your meal plan in the last two weeks, newest first.`} />
      </div>
    </>
  );
}
