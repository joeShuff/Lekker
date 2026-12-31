import { t } from "@lingui/core/macro";
import { Trans } from "@lingui/react/macro";
import { useState } from "react";
import { CreditCard, Plus } from "lucide-react";
import { useCards } from "../api/cards";
import { useShops } from "../api/shopping";
import { CardForm } from "../components/CardForm";
import { CardSheet } from "../components/CardSheet";
import { Sheet } from "../components/Sheet";
import { BackLink, Button, Empty, ErrorText, IconButton, PageHeader, Spinner } from "../components/ui";
import { cardStyle } from "../lib/cards";

/** The household's loyalty cards. Tap one to show it at the till. */
export function CardsPage() {
  const cards = useCards();
  const shops = useShops();
  const [openId, setOpenId] = useState<number | null>(null);
  const [adding, setAdding] = useState(false);

  return (
    <>
      <PageHeader
        title={t`Loyalty cards`}
        back={<BackLink to="/shopping" />}
        actions={<IconButton aria-label={t`Add a card`} onClick={() => setAdding(true)}><Plus className="size-5" /></IconButton>}
      />
      <div className="space-y-3 px-4 pb-6">
        <ErrorText error={cards.error} />
        {cards.isPending ? (
          <Spinner />
        ) : cards.data?.length === 0 ? (
          <Empty icon={<CreditCard className="size-10" />} title={t`No cards yet`}>
            <p className="text-sm"><Trans>Add your shops' loyalty cards, and anyone in the household can show them at the till.</Trans></p>
            <Button className="mt-2" onClick={() => setAdding(true)}><Plus className="size-4" /> <Trans>Add a card</Trans></Button>
          </Empty>
        ) : (
          <ul className="grid grid-cols-2 gap-3 sm:grid-cols-3">
            {cards.data?.map((c) => {
              const shop = shops.data?.find((s) => s.id === c.shopId)?.name;
              return (
                <li key={c.id}>
                  <button
                    className="flex aspect-[1.586] w-full flex-col justify-between overflow-hidden rounded-2xl p-3 text-left shadow-sm ring-1 ring-stone-500/20 ring-inset active:opacity-90"
                    style={cardStyle(c.colour)}
                    onClick={() => setOpenId(c.id)}
                  >
                    <span className="line-clamp-2 text-lg leading-tight font-semibold break-words">{c.name}</span>
                    <span className="truncate text-xs opacity-90">{shop !== c.name && shop}</span>
                  </button>
                </li>
              );
            })}
          </ul>
        )}
      </div>
      <CardSheet card={cards.data?.find((c) => c.id === openId) ?? null} onClose={() => setOpenId(null)} />
      <Sheet open={adding} onClose={() => setAdding(false)} title={t`Add a card`}>
        <CardForm onDone={() => setAdding(false)} />
      </Sheet>
    </>
  );
}
