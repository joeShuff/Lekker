import { t } from "@lingui/core/macro";
import { Trans } from "@lingui/react/macro";
import { useState } from "react";
import { Timer } from "lucide-react";
import { formatSeconds, rangeStep } from "../lib/durations";
import { Sheet } from "./Sheet";
import { Button, Chip } from "./ui";

/** Asks how long to set for a step that says "10 to 15 minutes". Starts at the low end, so it's easy to check early. */
export function TimerRangeSheet({ low, high, onClose, onStart }: { low: number; high: number; onClose: () => void; onStart: (seconds: number) => void }) {
  const [seconds, setSeconds] = useState(low);
  return (
    <Sheet open onClose={onClose} title={t`How long?`}>
      <p className="text-center text-3xl font-semibold tabular-nums">{formatSeconds(seconds)}</p>
      <div className="my-4 flex items-center gap-3">
        <Chip active={seconds === low} onClick={() => setSeconds(low)}>{formatSeconds(low)}</Chip>
        <input
          type="range"
          aria-label={t`Timer length`}
          aria-valuetext={formatSeconds(seconds)}
          className="min-w-0 flex-1 accent-brand-600"
          min={low}
          max={high}
          step={rangeStep(low, high)}
          value={seconds}
          onChange={(e) => setSeconds(Number(e.target.value))}
        />
        <Chip active={seconds === high} onClick={() => setSeconds(high)}>{formatSeconds(high)}</Chip>
      </div>
      <Button className="w-full" onClick={() => onStart(seconds)}>
        <Timer className="size-4" /> <Trans>Start timer</Trans>
      </Button>
    </Sheet>
  );
}
