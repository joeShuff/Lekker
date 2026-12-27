import { History } from "lucide-react";
import { useUnitSystem } from "../api/hooks";
import { useShoppingHistory, useShoppingLists } from "../api/shopping";
import { EventRow } from "../components/ItemHistory";
import { BackLink, Card, Empty, ErrorText, PageHeader, Spinner } from "../components/ui";

/** Everything that happened on the shopping lists lately, so a slip of the finger can be found and put right. */
export function ShoppingHistoryPage() {
  const history = useShoppingHistory();
  const lists = useShoppingLists();
  const system = useUnitSystem();
  const severalLists = (lists.data?.length ?? 0) > 1;

  return (
    <>
      <PageHeader title="Shopping history" back={<BackLink to="/shopping" />} />
      <div className="space-y-3 px-4 pb-6">
        <ErrorText error={history.error} />
        {!history.data ? history.isPending && <Spinner /> : history.data.length === 0 ? (
          <Empty icon={<History className="size-10" />} title="Nothing in the last two weeks" />
        ) : (
          <>
            <p className="px-1 text-sm text-stone-500">What happened on your {severalLists ? "lists" : "list"} in the last two weeks, newest first.</p>
            <Card>
              <ol className="space-y-4">
                {history.data.map((e) => (
                  <EventRow key={e.id} event={e} system={system} heading={[e.name, severalLists && e.details.listName].filter(Boolean).join(" · ")} />
                ))}
              </ol>
            </Card>
          </>
        )}
      </div>
    </>
  );
}
