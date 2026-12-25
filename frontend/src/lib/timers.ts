import { useSyncExternalStore } from "react";

/**
 * Kitchen timers, kept on this device. A running timer stores when it ends rather than counting down,
 * so it stays right while the screen is off and after a reload.
 */
export interface KitchenTimer {
  id: string;
  /** The page it was started from: a recipe, or a shared one. */
  page: string;
  recipeName: string;
  /** Step number, from 1. */
  step: number;
  /** The start of the step's text. */
  text: string;
  /** What it was set for. */
  seconds: number;
  /** When it ends, in ms. Null while paused. */
  endsAt: number | null;
  /** Milliseconds left while paused. */
  left: number | null;
  /** When it was noticed that the time was up, in ms. */
  rangAt: number | null;
}

const KEY = "lekker-timers";
const MINUTE = 60_000;
/** How long the alarm sounds if nobody stops it. */
const RING_FOR = MINUTE;
/** A timer found to have ended longer ago than this (the app was closed) shows as finished without sounding. */
const TOO_LATE = 10 * MINUTE;

let timers = load();
const listeners = new Set<() => void>();

function load(): KitchenTimer[] {
  try {
    const stored: unknown = JSON.parse(localStorage.getItem(KEY) ?? "[]");
    if (!Array.isArray(stored)) return [];
    // Timers from before recipes could be shared kept the recipe's id instead of its page.
    return stored.map((t) => ({ ...t, page: t.page ?? `/recipes/${t.recipeId}` }));
  } catch {
    return [];
  }
}

function set(next: KitchenTimer[]) {
  timers = next;
  try {
    localStorage.setItem(KEY, JSON.stringify(next));
  } catch {
    // Storage is full or blocked: the timer still works until the app is reloaded.
  }
  listeners.forEach((l) => l());
}

const change = (id: string, f: (t: KitchenTimer) => KitchenTimer) => set(timers.map((t) => (t.id === id ? f(t) : t)));

// Another tab changed them.
window.addEventListener("storage", (e) => {
  if (e.key !== KEY && e.key !== null) return;
  timers = load();
  listeners.forEach((l) => l());
});

export const getTimers = () => timers;

export function useTimers(): KitchenTimer[] {
  return useSyncExternalStore((l) => {
    listeners.add(l);
    return () => listeners.delete(l);
  }, getTimers);
}

export function startTimer(t: Pick<KitchenTimer, "page" | "recipeName" | "step" | "text" | "seconds">, now = Date.now()) {
  // Not crypto.randomUUID, which is missing when the app is opened over plain http.
  const id = `${now}-${Math.random().toString(36).slice(2)}`;
  set([...timers, { ...t, id, endsAt: now + t.seconds * 1000, left: null, rangAt: null }]);
}

export const msLeft = (t: KitchenTimer, now = Date.now()) => Math.max(0, t.endsAt == null ? (t.left ?? 0) : t.endsAt - now);

export const isFinished = (t: KitchenTimer, now = Date.now()) => t.endsAt != null && t.endsAt <= now;

export const pauseTimer = (id: string, now = Date.now()) => change(id, (t) => ({ ...t, left: msLeft(t, now), endsAt: null }));

export const resumeTimer = (id: string, now = Date.now()) => change(id, (t) => ({ ...t, endsAt: now + msLeft(t, now), left: null }));

/** Adds a minute. A finished timer starts again with one minute. */
export const addMinute = (id: string, now = Date.now()) =>
  change(id, (t) =>
    t.endsAt == null
      ? { ...t, left: msLeft(t, now) + MINUTE }
      : { ...t, endsAt: Math.max(t.endsAt, now) + MINUTE, rangAt: null },
  );

export const removeTimer = (id: string) => set(timers.filter((t) => t.id !== id));

/** Drops them all, once someone signs out: they show what was being cooked. */
export const clearTimers = () => set([]);

/** Marks timers whose time is up, and returns those that should alert now. */
export function takeFinished(now = Date.now()): KitchenTimer[] {
  const due = timers.filter((t) => isFinished(t, now) && t.rangAt == null);
  if (!due.length) return [];
  const ids = new Set(due.map((t) => t.id));
  set(timers.map((t) => (ids.has(t.id) ? { ...t, rangAt: now } : t)));
  return due.filter((t) => !missed(t, now));
}

const missed = (t: KitchenTimer, rangAt: number) => rangAt - t.endsAt! > TOO_LATE;

/** Whether the alarm should be sounding for this timer. */
export const isRinging = (t: KitchenTimer, now = Date.now()) =>
  isFinished(t, now) && t.rangAt != null && !missed(t, t.rangAt) && now - t.rangAt < RING_FOR;

/** "4:05" or "1:04:05". Rounded up, so it reaches 0:00 only when the time is up. */
export function clock(ms: number): string {
  const total = Math.ceil(ms / 1000);
  const h = Math.floor(total / 3600);
  const m = Math.floor((total % 3600) / 60);
  const s = String(total % 60).padStart(2, "0");
  return h ? `${h}:${String(m).padStart(2, "0")}:${s}` : `${m}:${s}`;
}
