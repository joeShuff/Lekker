import { describe, expect, it } from "vitest";
import type { ItemChange, ItemEvent } from "../api/types";
import { describeEvent, eventTime } from "./itemHistory";

const event = (kind: ItemEvent["kind"], details: Partial<ItemEvent["details"]> = {}, by: string | null = "Joe"): ItemEvent =>
  ({ id: 1, kind, by, at: "2026-12-24T10:33:00Z", details: { wantedFor: [], changes: [], ...details } });
const change = (c: ItemChange) => describeEvent(event("changed", { changes: [c] }), "metric").lines[0];

describe("describeEvent", () => {
  it("says who added it, how much and for which meals", () => {
    const wantedFor = [{ name: "Chilli", date: "2026-12-26" }, { name: "Tacos", date: "2026-12-28" }];
    expect(describeEvent(event("added", { amount: 500, unit: "g", wantedFor }), "metric")).toEqual({
      title: "Added by Joe",
      lines: ["Amount: 500g", "From the meal plan, for Chilli on Sat 26 Dec and Tacos on Mon 28 Dec"],
    });
    expect(describeEvent(event("added_more", { wantedFor: [{ name: "Chilli" }] }), "metric").lines).toEqual(["For Chilli"]);
  });

  it("names the assistant and the shop, and copes with someone who left", () => {
    expect(describeEvent(event("added", { via: "Home Assistant" }), "metric").title).toBe("Added by Joe through Home Assistant");
    expect(describeEvent(event("ticked", { shopName: "Lidl" }, null), "metric")).toEqual({ title: "Ticked off", lines: ["At Lidl"] });
  });

  it("says what an undo undid", () => {
    const at = new Date(2026, 0, 5, 9, 6).toISOString();
    expect(describeEvent(event("unticked", { undoes: { id: 1, kind: "ticked", at } }), "metric")).toEqual({
      title: "Put back on the list by Joe",
      lines: [expect.stringMatching(/^Undid “Ticked off” \(.*09:06\)$/)],
    });
  });

  it("puts changes into words", () => {
    expect(change({ field: "amount", from: "1.0", to: "1500.0", fromUnit: "kg", toUnit: "g" })).toBe("Amount changed from 1kg to 1500g");
    expect(change({ field: "note", to: "ripe" })).toBe("Details set to ripe");
    expect(change({ field: "tags", from: "aldi" })).toBe("Tags removed (was aldi)");
    expect(change({ field: "priority", from: "normal", to: "optional" })).toBe("Priority changed from normal to if seen");
    expect(change({ field: "aisle", from: "Bakery" })).toBe("Aisle changed from Bakery to Other");
    expect(change({ field: "checkIfNeeded", from: "true", to: "false" })).toBe("Checked, and it is needed");
  });
});

it("eventTime names today and yesterday", () => {
  const at = new Date(2026, 11, 24, 9, 5).toISOString();
  expect(eventTime(at, "2026-12-24")).toBe("Today, 09:05");
  expect(eventTime(at, "2026-12-25")).toBe("Yesterday, 09:05");
  expect(eventTime(at, "2026-12-30")).toBe("24 Dec, 09:05");
});
