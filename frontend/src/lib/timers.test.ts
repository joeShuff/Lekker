import { beforeEach, describe, expect, it, vi } from "vitest";

const MIN = 60_000;
const step = { page: "/recipes/1", recipeName: "Pasta", step: 2, text: "Boil the pasta", seconds: 600 };

/** Loads the module afresh, as a page reload would. */
async function load() {
  vi.resetModules();
  return import("./timers");
}

describe("timers", () => {
  beforeEach(() => localStorage.clear());

  it("keeps running through a reload", async () => {
    (await load()).startTimer(step, 0);
    const { getTimers, msLeft } = await load();
    expect(msLeft(getTimers()[0], 4 * MIN)).toBe(6 * MIN);
  });

  it("finds the recipe of a timer started before timers kept their page", async () => {
    localStorage.setItem("lekker-timers", JSON.stringify([{ id: "a", recipeId: 7, recipeName: "Pasta", step: 2, text: "", seconds: 60, endsAt: 1, left: null, rangAt: null }]));
    expect((await load()).getTimers()[0].page).toBe("/recipes/7");
  });

  it("stands still while paused", async () => {
    const t = await load();
    t.startTimer(step, 0);
    const { id } = t.getTimers()[0];
    t.pauseTimer(id, 3 * MIN);
    expect(t.msLeft(t.getTimers()[0], 60 * MIN)).toBe(7 * MIN);
    t.addMinute(id, 60 * MIN);
    t.resumeTimer(id, 60 * MIN);
    expect(t.getTimers()[0].endsAt).toBe(68 * MIN);
  });

  it("alerts once, then rings for a minute", async () => {
    const t = await load();
    t.startTimer(step, 0);
    expect(t.takeFinished(10 * MIN - 1)).toEqual([]);
    expect(t.takeFinished(10 * MIN)).toHaveLength(1);
    expect(t.takeFinished(10 * MIN + 1)).toEqual([]);
    expect(t.isRinging(t.getTimers()[0], 10 * MIN + 1)).toBe(true);
    expect(t.isRinging(t.getTimers()[0], 11 * MIN)).toBe(false);
  });

  it("starts a finished timer again with one more minute", async () => {
    const t = await load();
    t.startTimer(step, 0);
    t.takeFinished(10 * MIN);
    t.addMinute(t.getTimers()[0].id, 12 * MIN);
    expect(t.msLeft(t.getTimers()[0], 12 * MIN)).toBe(MIN);
    expect(t.takeFinished(13 * MIN)).toHaveLength(1);
  });

  it("shows a timer that ended long ago without ringing", async () => {
    const t = await load();
    t.startTimer(step, 0);
    expect(t.takeFinished(60 * MIN)).toEqual([]);
    expect(t.isFinished(t.getTimers()[0], 60 * MIN)).toBe(true);
    expect(t.isRinging(t.getTimers()[0], 60 * MIN)).toBe(false);
  });

  it("ignores broken storage", async () => {
    localStorage.setItem("lekker-timers", "{oops");
    expect((await load()).getTimers()).toEqual([]);
  });

  it("shows the time left", async () => {
    const { clock } = await load();
    expect(clock(245_000)).toBe("4:05");
    expect(clock(3_845_000)).toBe("1:04:05");
    expect(clock(1)).toBe("0:01");
  });
});
