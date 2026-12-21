import { useEffect, useState, useSyncExternalStore } from "react";
import { onlineManager } from "@tanstack/react-query";
import { CloudOff, RefreshCw, TriangleAlert } from "lucide-react";
import { useMe } from "../api/hooks";
import { dismissFailed, flush, useOutbox } from "../api/outbox";
import { cx } from "./ui";

/** True once [value] has been true for a while, so short blips don't flash up. */
function useLasting(value: boolean, ms = 1500) {
  const [lasting, setLasting] = useState(false);
  useEffect(() => {
    if (!value) return setLasting(false);
    const timer = setTimeout(() => setLasting(true), ms);
    return () => clearTimeout(timer);
  }, [value, ms]);
  return value && lasting;
}

const changes = (n: number) => `${n} ${n === 1 ? "change" : "changes"}`;

/** A line at the top of the page while there's no connection, or while changes haven't been saved yet. */
export function SyncStatus() {
  const me = useMe().data;
  const { waiting, failed } = useOutbox();
  const online = useSyncExternalStore((l) => onlineManager.subscribe(l), () => onlineManager.isOnline());
  const offline = useLasting(!online);
  const slow = useLasting(online && waiting > 0);

  // Changes wait while signed out or in another household, so look again when that changes.
  useEffect(() => void flush(), [me?.id, me?.currentHouseholdId]);

  if (!failed.length && !offline && !slow) return null;
  const Icon = offline ? CloudOff : RefreshCw;
  return (
    <div role="status" className="lg:pl-60">
      <div className="mx-auto max-w-2xl space-y-2 px-4 pt-3 text-sm lg:max-w-3xl">
        {(offline || slow) && (
          <p className="flex items-center gap-2 rounded-xl bg-stone-100 px-3 py-2 text-stone-700">
            <Icon className={cx("size-4 shrink-0", !offline && "animate-spin")} />
            {!offline ? `Saving ${changes(waiting)}…` : waiting ? `Offline. ${changes(waiting)} waiting to sync.` : "Offline. You can carry on, and changes will sync later."}
          </p>
        )}
        {failed.length > 0 && (
          <div className="flex items-start gap-2 rounded-xl bg-red-50 px-3 py-2 text-red-700">
            <TriangleAlert className="mt-0.5 size-4 shrink-0" />
            <div className="min-w-0 flex-1">
              <p className="font-medium">{changes(failed.length)} couldn't be saved</p>
              <ul>{failed.map((f) => <li key={f.id}>{f.label}: {f.reason}</li>)}</ul>
            </div>
            <button className="shrink-0 font-semibold" onClick={dismissFailed}>OK</button>
          </div>
        )}
      </div>
    </div>
  );
}
