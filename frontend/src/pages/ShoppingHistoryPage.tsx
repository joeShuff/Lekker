import { t } from "@lingui/core/macro";
import { useMemo } from "react";
import { useShoppingHistory, useShoppingLists } from "../api/shopping";
import { HistoryList } from "../components/HistoryRow";
import { BackLink, PageHeader } from "../components/ui";

/** Everything that happened on the shopping lists lately, so a slip of the finger can be found and put right. */
export function ShoppingHistoryPage() {
  const history = useShoppingHistory();
  const lists = useShoppingLists();
  const entries = useMemo(() => history.data?.map((item) => ({ area: "shopping" as const, at: item.at, item })), [history.data]);
  return (
    <>
      <PageHeader title={t`Shopping history`} back={<BackLink to="/shopping" />} />
      <div className="space-y-3 px-4 pb-6">
        <HistoryList entries={entries} error={history.error} about={(lists.data?.length ?? 0) > 1
          ? t`What happened on your lists in the last two weeks, newest first.`
          : t`What happened on your list in the last two weeks, newest first.`} />
      </div>
    </>
  );
}
