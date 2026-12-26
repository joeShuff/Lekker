import { describe, expect, it } from "vitest";
import type { UseSoonItem } from "../api/types";
import { groupByDay, joinNames, summary, whyText } from "./useSoon";

const today = "2026-12-24"; // a Thursday
const item = (name: string, bestBy: string, extra: Partial<UseSoonItem> = {}): UseSoonItem => ({
  source: "shopping", id: 1, name, since: "2026-12-19", keepDays: 5, keepName: name, bestBy, covered: false, ...extra,
});

describe("use soon", () => {
  it("joins names", () => {
    expect(joinNames(["eggs"])).toBe("eggs");
    expect(joinNames(["eggs", "ham", "milk"])).toBe("eggs, ham and milk");
    expect(joinNames(["eggs", "ham", "milk", "leeks"], 3)).toBe("eggs, ham and 2 more");
  });

  it("says why something is listed", () => {
    expect(whyText(item("Broccoli", today), today)).toBe("Bought Saturday, keeps about 5 days");
    expect(whyText(item("Broccoli", today, { since: "2026-12-10", keepDays: 1 }), today)).toBe("Bought 10 Dec, keeps about 1 day");
    expect(whyText(item("Lasagne", today, { source: "stock", recipeId: 3, since: "2026-12-23", keepDays: 2 }), today)).toBe(
      "In the fridge since yesterday, leftovers keep about 2 days",
    );
  });

  it("groups by day and sums up the most pressing", () => {
    const quiche = item("Quiche", "2026-12-22");
    const broccoli = item("Broccoli", today);
    const grapes = item("Grapes", "2026-12-26");
    const milk = item("Milk", "2026-12-25");
    expect(groupByDay([quiche, broccoli, milk, grapes], today).map((g) => g.title)).toEqual(["Check it first", "Today", "By tomorrow", "By Saturday"]);
    expect(summary([quiche, broccoli, grapes], today)).toBe("Check the quiche. Eat the broccoli today.");
    expect(summary([grapes], today)).toBe("Eat the grapes by Saturday.");
    expect(summary([milk, grapes], today)).toBe("Eat the milk by tomorrow.");
    expect(summary([item("Brussels sprouts", today)], today)).toBe("Eat the Brussels sprouts today.");
    expect(summary([], today)).toBe("");
  });
});
