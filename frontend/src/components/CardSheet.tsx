import { t } from "@lingui/core/macro";
import { Trans } from "@lingui/react/macro";
import { useState } from "react";
import { Pencil } from "lucide-react";
import type { LoyaltyCard } from "../api/types";
import { barsPath, readableNumber } from "../lib/cards";
import { useWakeLock } from "../lib/wakeLock";
import { CardForm } from "./CardForm";
import { Sheet } from "./Sheet";
import { Button } from "./ui";

/** A barcode as big as it fits. Always black on white, with the white edge scanners need, whatever the theme. */
export function Barcode({ bars, label }: { bars: string[]; label: string }) {
  const striped = bars.length === 1;
  const edge = striped ? 10 : 4;
  const width = bars[0].length;
  return (
    <svg
      role="img"
      aria-label={label}
      viewBox={`${-edge} ${striped ? 0 : -edge} ${width + 2 * edge} ${striped ? 1 : bars.length + 2 * edge}`}
      preserveAspectRatio={striped ? "none" : "xMidYMid meet"}
      shapeRendering="crispEdges"
      className={striped ? "h-36 w-full" : "mx-auto max-h-[50dvh] w-full max-w-xs"}
    >
      <path d={barsPath(bars)} fill="#000" />
    </svg>
  );
}

/** One card, ready for the till. */
export function CardSheet({ card, onClose }: { card: LoyaltyCard | null; onClose: () => void }) {
  return (
    <Sheet open={!!card} onClose={onClose} title={card?.name ?? ""}>
      {card && <CardView key={card.id} card={card} onClose={onClose} />}
    </Sheet>
  );
}

function CardView({ card, onClose }: { card: LoyaltyCard; onClose: () => void }) {
  const [editing, setEditing] = useState(false);
  useWakeLock();
  if (editing) return <CardForm card={card} onDone={() => setEditing(false)} onDeleted={onClose} />;
  return (
    <div className="space-y-4">
      <div className="space-y-3 rounded-2xl border-t-8 bg-white px-2 py-5 text-center text-black" style={{ borderColor: card.colour }}>
        {card.bars.length > 0 && <Barcode bars={card.bars} label={t`Barcode for ${card.name}`} />}
        <p className={card.number.length > 30 ? "px-2 text-xs break-all" : "text-xl font-semibold tracking-wide break-words"}>{readableNumber(card.number)}</p>
      </div>
      {card.note && <p className="px-1 text-sm whitespace-pre-line text-stone-600">{card.note}</p>}
      <Button variant="secondary" className="w-full" onClick={() => setEditing(true)}><Pencil className="size-4" /> <Trans>Edit</Trans></Button>
    </div>
  );
}
