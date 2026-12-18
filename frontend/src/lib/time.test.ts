import { describe, expect, it } from "vitest";
import { ago, formatMinutes, todayIso } from "./time";

describe("time", () => {
  const now = new Date(2026, 11, 17, 20, 0);
  it("says how long ago", () => {
    expect(ago(new Date(2026, 11, 17, 8).toISOString(), now)).toBe("today");
    expect(ago(new Date(2026, 11, 16, 23).toISOString(), now)).toBe("yesterday");
    expect(ago(new Date(2026, 11, 10).toISOString(), now)).toBe("7 days ago");
    expect(ago(new Date(2026, 10, 19).toISOString(), now)).toBe("4 weeks ago");
    expect(ago(new Date(2026, 6, 1).toISOString(), now)).toBe("6 months ago");
  });
  it("formats minutes and dates", () => {
    expect(formatMinutes(75)).toBe("1 h 15 min");
    expect(formatMinutes(120)).toBe("2 h");
    expect(todayIso(now)).toBe("2026-12-17");
  });
});
