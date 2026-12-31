import { expect, it } from "vitest";
import type { RebuyItem } from "../api/types";
import { everyText, lengthText, rebuySummary } from "./rebuy";

const item = (name: string, everyDays = 28, daysSince = 28): RebuyItem => ({ name, everyDays, daysSince, lastBought: "2026-12-01", snoozeDays: 7 });

it("says how often in the words people use", () => {
  expect([5, 7, 8, 10, 14, 26, 28, 60, 91].map(everyText)).toEqual([
    "every 5 days", "every week", "every week", "every 10 days", "every 2 weeks", "every 4 weeks", "every 4 weeks", "every 2 months", "every 3 months",
  ]);
  expect([7, 29].map(lengthText)).toEqual(["a week", "4 weeks"]);
});

it("sums up what's due", () => {
  expect(rebuySummary([item("Coffee")])).toBe("It's been 4 weeks since you bought coffee, and you usually buy it every 4 weeks.");
  expect(rebuySummary([item("Coffee"), item("Milk")])).toBe("You usually buy coffee and milk about now.");
});
