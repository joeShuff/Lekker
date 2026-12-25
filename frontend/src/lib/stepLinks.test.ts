import { describe, expect, it } from "vitest";
import { insertLink, parseStep, toWritten } from "./stepLinks";

describe("step links", () => {
  it("splits text and links", () => {
    expect(parseStep("Fry {{ingredient:7}} in {{ingredient:9|50|g}}.")).toEqual([
      { kind: "text", text: "Fry " },
      { kind: "link", ingredientId: 7, amount: null, unit: null },
      { kind: "text", text: " in " },
      { kind: "link", ingredientId: 9, amount: 50, unit: "g" },
      { kind: "text", text: "." },
    ]);
  });

  it("shows names for editing", () => {
    const names = new Map([[7, "Onion"], [9, "Butter"]]);
    expect(toWritten("Fry {{ingredient:7}} in {{ingredient:9|50|g}} {{ingredient:9|2|}}", names)).toBe("Fry {{Onion}} in {{Butter|50 g}} {{Butter|2}}");
  });

  it("inserts at the cursor with sensible spacing", () => {
    expect(insertLink("Add the", 7, "Onion")).toEqual({ text: "Add the {{Onion}}", cursor: 17 });
    expect(insertLink("Add .", 4, "Onion")).toEqual({ text: "Add {{Onion}}.", cursor: 13 });
  });
});

it("reads text full of links that never close quickly", () => {
  const start = performance.now();
  parseStep("{{ingredient:1|1|".repeat(20_000));
  expect(performance.now() - start).toBeLessThan(1000);
});
