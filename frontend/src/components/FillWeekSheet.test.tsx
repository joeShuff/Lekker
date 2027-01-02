import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { api } from "../api/client";
import type { Meal, SuggestRequest, SuggestedMeal } from "../api/types";
import { addDays } from "../lib/dates";
import { todayIso } from "../lib/time";
import { FillWeekSheet, reasonText, tagChoices } from "./FillWeekSheet";

const today = todayIso();
const day = (n: number) => addDays(today, n);
const pick = (date: string, id: number, extra = {}): SuggestedMeal =>
  ({ date, title: `Dish ${id}`, reason: "new", recipeId: id, servings: 4, slowCooked: false, timesEaten: 0, ...extra });

describe("filling the week", () => {
  const asked: SuggestRequest[] = [];
  let added: unknown;
  let next: number;
  const onClose = vi.fn();

  beforeEach(() => {
    asked.length = 0;
    added = undefined;
    next = 1;
    localStorage.clear();
    onClose.mockClear();
    vi.spyOn(api, "post").mockImplementation(async (path: string, body: unknown) => {
      if (path.endsWith("/bulk")) {
        added = body;
        return [] as never;
      }
      asked.push(body as SuggestRequest);
      return (body as SuggestRequest).nights.map((n) => pick(n.date, next++)) as never;
    });
    vi.spyOn(api, "get").mockImplementation(async (path: string) => {
      if (path !== "/api/recipes") throw new Error(`Not mocked: ${path}`);
      return [{ id: 1, tags: ["dinner", "pasta", "vegetarian"] }, { id: 2, tags: ["cake"] }] as never;
    });
    render(
      <QueryClientProvider client={new QueryClient()}>
        {/* Yesterday has gone and tomorrow is planned, which leaves three nights. */}
        <FillWeekSheet open onClose={onClose} start={day(-1)} days={5} meals={[{ id: 1, date: day(1), slot: "dinner", title: "Takeaway" } as Meal]} />
      </QueryClientProvider>,
    );
  });
  afterEach(() => {
    cleanup();
    vi.restoreAllMocks();
  });

  const click = (name: string | RegExp) => fireEvent.click(screen.getByRole("button", { name }));

  it("only asks about empty nights, and leaves out the ones you're out", async () => {
    expect(screen.getAllByRole("group")).toHaveLength(3);
    fireEvent.click(screen.getAllByRole("button", { name: "Quick" })[0]);
    fireEvent.click(screen.getAllByRole("button", { name: "Out" })[2]);
    click("Suggest dinners");
    await screen.findByText("Dish 1");
    expect(asked[0].nights).toEqual([{ date: today, kind: "quick" }, { date: day(2), kind: "normal" }]);
    expect(screen.getByText("Eating out")).toBeTruthy();
    expect(added).toBeUndefined();
  });

  it("asks for dinners with the tags a night was given", async () => {
    const [first] = await screen.findAllByRole("combobox", { name: /^Add a tag to/ });
    fireEvent.change(first, { target: { value: "pasta" } });
    fireEvent.change(first, { target: { value: "vegetarian" } });
    click(/^Remove pasta from/);
    click("Suggest dinners");
    await screen.findByText("Dish 1");
    expect(asked[0].nights.map((n) => n.tags)).toEqual([["vegetarian"], undefined, undefined]);
    expect(screen.getByText("· vegetarian")).toBeTruthy();
  });

  it("swaps one night, keeps locked ones and only adds what's left", async () => {
    click("Suggest dinners");
    await screen.findByText("Dish 3");

    fireEvent.click(screen.getAllByRole("button", { name: "Swap" })[0]);
    await screen.findByText("Dish 4");
    expect(asked[1].nights.map((n) => n.date)).toEqual([today]);
    expect(asked[1].avoidRecipes).toEqual([1]);
    expect(asked[1].keep.map((k) => k.recipeId)).toEqual([2, 3]);

    click("Lock Dish 4");
    click("Try again");
    await screen.findByText("Dish 6");
    expect(asked[2].keep.map((k) => k.recipeId)).toEqual([4]);
    expect(asked[2].seed).toBeGreaterThan(0);

    click("Remove Dish 6");
    click("Add 2 dinners to the plan");
    await waitFor(() => expect(onClose).toHaveBeenCalled());
    expect((added as { meals: { date: string; recipeId: number }[] }).meals.map((m) => [m.date, m.recipeId])).toEqual([[today, 4], [day(2), 5]]);
  });

  it("finds a new dinner for a night that's put back after trying again", async () => {
    click("Suggest dinners");
    await screen.findByText("Dish 3");
    click("Remove Dish 1");
    click("Try again");
    await screen.findByText("Dish 5");
    click("Undo");
    await screen.findByText("Dish 6");
    expect(asked[2].nights.map((n) => n.date)).toEqual([today]);
    expect(asked[2].keep.map((k) => k.recipeId)).toEqual([4, 5]);
  });
});

it("only offers tags that leave a dinner to suggest", () => {
  const dinners = [["dinner", "pasta", "vegetarian"], ["dinner", "pasta"], ["dinner", "curry"]];
  expect(tagChoices(dinners, [])).toEqual([["curry", 1], ["pasta", 2], ["vegetarian", 1]]);
  expect(tagChoices(dinners, ["pasta"])).toEqual([["vegetarian", 1]]);
});

it("says why a dinner was suggested", () => {
  const on = "2026-12-23";
  expect(reasonText(pick(on, 1, { reason: "favourite", timesEaten: 9, lastEaten: "2026-01-10" }), on)).toBe("Old favourite: had 9 times, last in January 2026");
  expect(reasonText(pick(on, 1, { reason: "regular", lastEaten: "2026-12-14" }), on)).toBe("Regular, last had 14 December");
  expect(reasonText(pick(on, 1, { reason: "regular", lastEaten: "2025-12-14" }), on)).toBe("Regular, last had December 2025");
  expect(reasonText(pick(on, 1, { reason: "freezer", frozenOn: "2026-10-03" }), on)).toBe("From the freezer, put away 3 October");
});
