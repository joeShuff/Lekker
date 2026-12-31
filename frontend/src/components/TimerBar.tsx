import { t } from "@lingui/core/macro";
import { Trans } from "@lingui/react/macro";
import { useEffect, useState } from "react";
import { Link, useLocation } from "react-router";
import { BellRing, Pause, Play, X } from "lucide-react";
import { canNotify, notifyFinished, soundAlarm, unlockAlarm } from "../lib/alarm";
import { formatSeconds } from "../lib/durations";
import { addMinute, clock, isFinished, isRinging, msLeft, pauseTimer, removeTimer, resumeTimer, takeFinished, useTimers, type KitchenTimer } from "../lib/timers";
import { cx, IconButton } from "./ui";

/**
 * Running timers, above the tab bar on every page, so an alarm is heard wherever you are in the app.
 * Shared recipes have no tab bar, and their visitors may not know what Lekker is.
 */
export function TimerBar({ shared }: { shared?: boolean }) {
  const timers = useTimers();
  const [now, setNow] = useState(Date.now);
  const any = timers.length > 0;

  useEffect(() => {
    if (!any) return;
    const tick = () => {
      takeFinished().forEach(notifyFinished);
      setNow(Date.now());
    };
    tick();
    const interval = setInterval(tick, 250);
    // Catches up straight away when the phone wakes. After a reload, sound needs a tap before it's allowed.
    document.addEventListener("visibilitychange", tick);
    document.addEventListener("pointerdown", unlockAlarm);
    return () => {
      clearInterval(interval);
      document.removeEventListener("visibilitychange", tick);
      document.removeEventListener("pointerdown", unlockAlarm);
    };
  }, [any]);

  const ringing = timers.some((t) => isRinging(t, now));
  useEffect(() => (ringing ? soundAlarm() : undefined), [ringing]);

  if (!any) return null;
  // Whatever needs attention first goes on top.
  const sorted = [...timers].sort((a, b) => msLeft(a, now) - msLeft(b, now));
  return (
    <>
      {/* Room to scroll the end of the page clear of the bar. */}
      <div style={{ height: `${Math.min(timers.length, 3) * 3.75 + 2.5}rem` }} />
      <section
        aria-label={t`Timers`}
        className={cx(
          "fixed inset-x-2 z-20 mx-auto max-w-lg overflow-hidden rounded-2xl bg-surface shadow-lg ring-1 ring-stone-200 lg:right-6 lg:bottom-6 lg:left-auto lg:w-md",
          shared ? "bottom-[calc(env(safe-area-inset-bottom)+0.5rem)]" : "bottom-[calc(env(safe-area-inset-bottom)+4rem)]",
        )}
      >
        {/* Three fit; the rest scroll. */}
        <ul className="max-h-[11.25rem] divide-y divide-stone-100 overflow-y-auto">
          {sorted.map((t) => <TimerRow key={t.id} timer={t} now={now} />)}
        </ul>
        <AlertNote shared={shared} />
      </section>
    </>
  );
}

function TimerRow({ timer, now }: { timer: KitchenTimer; now: number }) {
  const { pathname } = useLocation();
  const finished = isFinished(timer, now);
  const paused = timer.endsAt == null;
  return (
    <li className={cx("flex h-15 items-center gap-1 pr-1 pl-3", finished && "bg-brand-600 text-white")}>
      <Link to={`${timer.page}#step-${timer.step}`} replace={pathname === timer.page} className="flex min-w-0 flex-1 items-center gap-3">
        <span role={finished ? "alert" : undefined} className={cx("shrink-0 text-xl font-semibold tabular-nums", paused && "text-stone-400")}>
          {finished ? <><BellRing aria-hidden className="inline size-5" /> <span className="text-base"><Trans>Time's up</Trans></span></> : clock(msLeft(timer, now))}
        </span>
        <span className="min-w-0 text-sm">
          <span className="block truncate font-medium"><Trans>Step {timer.step} · {timer.recipeName}</Trans></span>
          <span className={cx("block truncate text-xs", finished ? "text-white/80" : "text-stone-500")}>{formatSeconds(timer.seconds)}: {timer.text}</span>
        </span>
      </Link>
      <button aria-label={t`Add a minute`} className={cx("size-10 shrink-0 rounded-full text-sm font-semibold", finished ? "hover:bg-white/15" : "text-brand-700 hover:bg-brand-50")} onClick={() => addMinute(timer.id)}>
        +1
      </button>
      {!finished && (
        <IconButton className="shrink-0" aria-label={paused ? t`Resume timer` : t`Pause timer`} onClick={() => (paused ? resumeTimer(timer.id) : pauseTimer(timer.id))}>
          {paused ? <Play className="size-5" /> : <Pause className="size-5" />}
        </IconButton>
      )}
      <IconButton className={cx("shrink-0", finished && "text-white hover:bg-white/15")} aria-label={finished ? t`Stop alarm` : t`Cancel timer`} onClick={() => removeTimer(timer.id)}>
        <X className="size-5" />
      </IconButton>
    </li>
  );
}

/** Web apps can't set an alarm with the phone, so say plainly when a timer won't be heard. */
function AlertNote({ shared }: { shared?: boolean }) {
  const [permission, setPermission] = useState(() => (canNotify() ? Notification.permission : "denied"));
  return (
    <p className="border-t border-stone-100 px-3 py-2 text-xs text-stone-500">
      {shared
        ? <Trans>Keep this page open: timers can't ring if it's closed or the phone is locked.</Trans>
        : <Trans>Keep Lekker open: timers can't ring if it's closed or the phone is locked.</Trans>}
      {permission === "default" && (
        <>
          {" "}
          <button className="text-brand-700 underline" onClick={() => Notification.requestPermission().then(setPermission)}>
            <Trans>Notify me in other apps</Trans>
          </button>
        </>
      )}
    </p>
  );
}
