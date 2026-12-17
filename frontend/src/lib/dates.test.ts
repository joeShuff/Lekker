import { describe, expect, it } from "vitest";
import { addDays, dayLabel, weekDays, weekStart } from "./dates";

describe("dates", () => {
  it("finds Monday", () => {
    expect(weekStart("2026-12-17")).toBe("2026-12-14");
    expect(weekStart("2026-12-14")).toBe("2026-12-14");
    expect(weekStart("2026-12-20")).toBe("2026-12-14");
  });
  it("adds days across months", () => {
    expect(addDays("2026-12-30", 3)).toBe("2027-01-02");
    expect(weekDays("2026-12-28").at(-1)).toBe("2027-01-03");
  });
  it("labels days", () => {
    expect(dayLabel("2026-12-17", "2026-12-17")).toBe("Today");
    expect(dayLabel("2026-12-18", "2026-12-17")).toBe("Tomorrow");
    expect(dayLabel("2026-12-21", "2026-12-17")).toBe("Monday");
  });
});
