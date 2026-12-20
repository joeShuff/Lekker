import { describe, expect, it } from "vitest";
import { addDays, dayLabel, dayRange } from "./dates";

describe("dates", () => {
  it("adds days across months", () => {
    expect(addDays("2026-12-30", 3)).toBe("2027-01-02");
    expect(dayRange("2026-12-28", 7).at(-1)).toBe("2027-01-03");
    expect(dayRange("2026-12-19", 14)).toHaveLength(14);
  });
  it("labels days", () => {
    expect(dayLabel("2026-12-17", "2026-12-17")).toBe("Today");
    expect(dayLabel("2026-12-18", "2026-12-17")).toBe("Tomorrow");
    expect(dayLabel("2026-12-21", "2026-12-17")).toBe("Monday");
  });
});
