import { useSyncExternalStore } from "react";
import { onlineManager, type QueryClient } from "@tanstack/react-query";
import { ApiError, OfflineError, reach, readResponse } from "./http";
import { applyChange, describe, kindOf, likelyAnswer, realIds, renameRows, viewOfKey, viewOfPath, type Change, type Row } from "./offline";
import type { Me, ShoppingListDetail } from "./types";

/**
 * Changes on their way to the server. Each one is written to the phone's storage and shown on screen
 * first, then sent, strictly in order. Without signal it stays here, through reloads and restarts,
 * until Lekker can be reached. The server applies each change once, however often it's sent.
 */
interface Outbox {
  waiting: Change[];
  /** Changes the server turned down after the user had moved on. */
  failed: { id: string; userId: number; householdId: number; label: string; reason: string }[];
  /** Real ids by temporary id, for changes to things that were added offline. */
  ids: Record<string, number>;
}

const STORAGE_KEY = "lekker.outbox";
/** Which waiting changes the cached data already shows. Saved with the cache, so after a restart the two agree. */
const SHOWN_KEY = ["outbox-shown"];
const TOPICS = ["shopping", "stock", "plan"];

/** After this long without an answer the screen carries on, and the change is sent in the background. */
const PATIENCE_MS = 4_000;
const SEND_TIMEOUT_MS = 20_000;
const MAX_ATTEMPTS = 3;
const FIRST_PROBE_MS = 3_000;
const LAST_PROBE_MS = 30_000;

let client: QueryClient | undefined;
let box = load();
const listeners = new Set<() => void>();
/** The screens waiting for an answer, by change id. */
const callers = new Map<string, { resolve: (answer: any) => void; reject: (error: unknown) => void; timer: ReturnType<typeof setTimeout> }>();
const attempts = new Map<string, number>();

function load(): Outbox {
  try {
    const saved = JSON.parse(localStorage.getItem(STORAGE_KEY) ?? "null");
    if (Array.isArray(saved?.waiting)) return { failed: [], ids: {}, ...saved };
  } catch {
    /* unreadable: start again */
  }
  return { waiting: [], failed: [], ids: {} };
}

/** Changes the outbox from what's stored, not from memory, because another tab may have changed it too. */
function update(change: (box: Outbox) => Outbox) {
  const next = change(load());
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(next));
  } catch {
    /* storage is full or off: it still works until the app is closed */
  }
  box = next;
  listeners.forEach((l) => l());
}

const me = () => client?.getQueryData<Me | null>(["me"]);
const isMine = (c: { userId: number; householdId: number }) => c.userId === me()?.id && c.householdId === me()?.currentHouseholdId;
const mine = () => box.waiting.filter(isMine);

export function canQueue(method: string, path: string): boolean {
  return !!me()?.currentHouseholdId && kindOf(method, path) !== null;
}

/**
 * Makes a change now and sends it when it can be. Resolves with the server's answer, or with what the
 * answer will probably be when Lekker can't be reached. Rejects only if the server turns it down straight away.
 */
export function queueChange<T>(method: string, path: string, body?: unknown): Promise<T> {
  const { id: userId, currentHouseholdId } = me()!;
  const at = Date.now();
  // A screen may still have the temporary id of something that has since been saved.
  path = swapIds(path);
  body = swapIds(body);
  const change: Change = {
    id: newId(),
    method,
    path,
    body,
    at,
    userId,
    householdId: currentHouseholdId!,
    ...describe(method, path, body, at, (key) => client?.getQueryData(key), findRow),
  };
  update((b) => ({ ...b, waiting: [...b.waiting, change] }));
  show([change]);
  return new Promise<T>((resolve, reject) => {
    callers.set(change.id, { resolve, reject, timer: setTimeout(() => carryOn(change), PATIENCE_MS) });
    if (onlineManager.isOnline()) void flush();
    else carryOn(change);
  });
}

/** Fresh data from the server with the changes it doesn't know about yet put back on top. */
export function withWaiting<T>(path: string, data: T): T {
  const view = viewOfPath(path);
  return view ? mine().reduce((d, change) => applyChange(view, d, change), data) : data;
}

function newId(): string {
  // randomUUID only exists on https, and Lekker can be run on plain http at home.
  return [...crypto.getRandomValues(new Uint8Array(16))].map((b) => b.toString(16).padStart(2, "0")).join("");
}

/** Swaps temporary ids for real ones, wherever they are in [value]. */
function swapIds<T>(value: T, ids = box.ids): T {
  if (value === undefined) return value;
  return JSON.parse(JSON.stringify(value).replace(/\d{16}/g, (id) => String(ids[id] ?? id)));
}

/** Lets the screen go on as if the change was saved. */
function carryOn(change: Change) {
  settle(change.id, (c) => c.resolve(likelyAnswer(change)));
}

function settle(id: string, how: (caller: { resolve: (answer: any) => void; reject: (error: unknown) => void }) => void): boolean {
  const caller = callers.get(id);
  if (!caller) return false;
  callers.delete(id);
  clearTimeout(caller.timer);
  how(caller);
  return true;
}

// On screen

/** Every cached query that changes are shown in. */
function views() {
  return (client?.getQueryCache().getAll() ?? []).flatMap((q) => {
    const view = viewOfKey(q.queryKey);
    return view && q.state.data !== undefined ? [{ key: q.queryKey, view }] : [];
  });
}

function show(changes: Change[]) {
  if (!client) return;
  for (const { key, view } of views()) client.setQueryData(key, (data: unknown) => changes.reduce((d, c) => applyChange(view, d, c), data));
  client.setQueryData(SHOWN_KEY, mine().map((c) => c.id));
}

function findRow(id: number, kind: string): Row | undefined {
  for (const { key, view } of views()) {
    if (view.kind !== kind) continue;
    const data = client!.getQueryData(key);
    const rows = kind === "list" ? [...(data as ShoppingListDetail).items, ...(data as ShoppingListDetail).recent] : (data as Row[]);
    const row = rows.find((r) => r.id === id);
    if (row) return row;
  }
}

function refresh() {
  for (const topic of TOPICS) void client?.invalidateQueries({ queryKey: [topic] });
}

// Sending

let sending = false;
let askedAgain = false;

/** Sends what's waiting, oldest first, until it's all gone or Lekker can't be reached. */
export async function flush(): Promise<void> {
  if (sending) {
    askedAgain = true;
    return;
  }
  if (!onlineManager.isOnline() || !mine().length) return;
  sending = true;
  askedAgain = false;
  try {
    // Only one tab sends at a time. Where locks don't exist (plain http) the change ids still keep it right.
    await (navigator.locks ? navigator.locks.request("lekker.outbox", sendAll) : sendAll());
  } finally {
    sending = false;
  }
  // Something may have been added just as it was finishing.
  if (askedAgain) void flush();
}

async function sendAll(): Promise<void> {
  box = load();
  let refreshAfter = false;
  try {
    for (let change = mine()[0]; change; change = mine()[0]) {
      const result = await send(change);
      if (result === "stop") {
        // Everything still waiting will go later, so nobody needs to wait for it.
        mine().forEach(carryOn);
        return;
      }
      // A screen that got its answer refreshes itself. Nobody else will for the others.
      if (result === "unseen") refreshAfter = true;
    }
  } finally {
    if (refreshAfter) refresh();
  }
}

async function send(change: Change): Promise<"seen" | "unseen" | "stop"> {
  const age = Date.now() - change.at;
  let answer: unknown;
  try {
    const res = await reach(change.path, {
      method: change.method,
      credentials: "same-origin",
      headers: {
        "Content-Type": "application/json",
        "Idempotency-Key": change.id,
        "Lekker-Household": String(change.householdId),
        // So a tick made in the shop is recorded then, not when the phone found signal again.
        ...(age > 2_000 && { "Lekker-Change-Age": String(age) }),
      },
      body: change.body === undefined ? undefined : JSON.stringify(change.body),
      signal: AbortSignal.timeout(SEND_TIMEOUT_MS),
    });
    // Lekker always answers in JSON. Anything else is a wifi login page or a proxy talking.
    if (res.status !== 204 && !res.headers.get("Content-Type")?.includes("json")) {
      onlineManager.setOnline(false);
      return "stop";
    }
    answer = await readResponse(res);
  } catch (e) {
    return turnedDown(change, e);
  }
  attempts.delete(change.id);
  const ids = realIds(change, answer);
  const added = Object.keys(ids).length > 0;
  finish(change, (b) =>
    !added
      ? b
      : {
          ...b,
          // Later changes to what was just added need its real id too.
          waiting: b.waiting.map((c) => swapIds(c, ids)),
          ids: Object.fromEntries([...Object.entries(b.ids), ...Object.entries(ids)].slice(-200)),
        },
  );
  if (added) {
    for (const { key, view } of views()) client!.setQueryData(key, (data: unknown) => renameRows(view, data, ids));
  }
  return settle(change.id, (c) => c.resolve(answer)) ? "seen" : "unseen";
}

function finish(change: Change, and: (b: Outbox) => Outbox = (b) => b) {
  update((b) => and({ ...b, waiting: b.waiting.filter((c) => c.id !== change.id) }));
  client?.setQueryData(SHOWN_KEY, mine().map((c) => c.id));
}

function turnedDown(change: Change, error: unknown): "seen" | "unseen" | "stop" {
  const status = error instanceof ApiError ? error.status : 0;
  if (error instanceof OfflineError || !status) {
    onlineManager.setOnline(false);
    return "stop";
  }
  // Signed out, or in another household since: it waits until that's put right.
  if (status === 401 || status === 412) {
    void client?.invalidateQueries({ queryKey: ["me"] });
    return "stop";
  }
  if (status === 408 || status === 429 || (status >= 500 && !callers.has(change.id))) {
    const tried = (attempts.get(change.id) ?? 0) + 1;
    attempts.set(change.id, tried);
    if (tried < MAX_ATTEMPTS) {
      onlineManager.setOnline(false);
      return "stop";
    }
  }
  attempts.delete(change.id);
  const temporary = (change.rows ?? []).map((r) => String(r.id));
  const depends = (c: Change) => temporary.some((id) => c.path.includes(id) || JSON.stringify(c.body ?? null).includes(id));
  const dropped = box.waiting.filter((c) => c.id !== change.id && depends(c));
  const seen = settle(change.id, (c) => c.reject(error));
  // Someone else deleted it first, which settles it: there's nothing left to change.
  const gone = status === 404 && !change.rows;
  finish(change, (b) => ({
    ...b,
    waiting: b.waiting.filter((c) => !dropped.some((d) => d.id === c.id)),
    failed: seen || gone ? b.failed : [...b.failed, { id: change.id, userId: change.userId, householdId: change.householdId, label: change.label, reason: (error as Error).message }],
  }));
  dropped.forEach((c) => settle(c.id, (caller) => caller.reject(error)));
  // The change was already on screen, so take it off again.
  refresh();
  return seen ? "seen" : "unseen";
}

// Finding out when Lekker is back

let probeDelay = FIRST_PROBE_MS;
let probeTimer: ReturnType<typeof setTimeout> | undefined;

async function probe() {
  clearTimeout(probeTimer);
  try {
    const res = await fetch("/api/health", { cache: "no-store", signal: AbortSignal.timeout(5_000) });
    if (res.ok && (await res.json()).status === "ok") return onlineManager.setOnline(true);
  } catch {
    /* still out of reach */
  }
  if (onlineManager.isOnline()) return;
  clearTimeout(probeTimer);
  probeTimer = setTimeout(probe, probeDelay);
  probeDelay = Math.min(probeDelay * 2, LAST_PROBE_MS);
}

let started = false;

/** Starts sending. Call it once the cached data is back, so waiting changes can be shown on it. */
export function startOutbox(queryClient: QueryClient) {
  client = queryClient;
  if (started) return;
  started = true;
  const shown = new Set(client.getQueryData<string[]>(SHOWN_KEY));
  show(mine().filter((c) => !shown.has(c.id)));

  onlineManager.subscribe((online) => {
    clearTimeout(probeTimer);
    if (online) {
      probeDelay = FIRST_PROBE_MS;
      void flush();
    } else {
      probeTimer = setTimeout(probe, probeDelay);
    }
  });
  document.addEventListener("visibilitychange", () => {
    if (document.visibilityState !== "visible") return;
    if (onlineManager.isOnline()) void flush();
    else void probe();
  });
  window.addEventListener("storage", (e) => {
    if (e.key !== STORAGE_KEY) return;
    box = load();
    listeners.forEach((l) => l());
  });
  void flush();
}

// For the status bar

const subscribe = (listener: () => void) => {
  listeners.add(listener);
  return () => listeners.delete(listener);
};

/** What's waiting to be sent, and what the server turned down, for the household on screen. */
export function useOutbox() {
  const current = useSyncExternalStore(subscribe, () => box);
  return { waiting: current.waiting.filter(isMine).length, failed: current.failed.filter(isMine) };
}

export function dismissFailed() {
  update((b) => ({ ...b, failed: b.failed.filter((f) => !isMine(f)) }));
}
