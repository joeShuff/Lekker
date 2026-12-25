import { describe, expect, it } from "vitest";
import { findDurations, formatSeconds, rangeStep } from "./durations";

const MIN = 60;
const HOUR = 3600;
/** Each time found, as [text, low, high]. */
const times = (text: string) => findDurations(text).map((d) => [d.text, d.low, d.high]);

describe("findDurations", () => {
  it.each([
    ["bake for 25 minutes until golden", "25 minutes", 25 * MIN],
    ["rest 10 mins.", "10 mins", 10 * MIN],
    ["rest 1 min", "1 min", MIN],
    ["boil 5m", "5m", 5 * MIN],
    ["blitz for 30 seconds", "30 seconds", 30],
    ["blitz 45 secs", "45 secs", 45],
    ["blitz 20 sec", "20 sec", 20],
    ["blitz 20s", "20s", 20],
    ["roast 2 hrs", "2 hrs", 2 * HOUR],
    ["roast 1 hr", "1 hr", HOUR],
    ["prove 3h", "3h", 3 * HOUR],
    ["a 30-minute rest", "30-minute", 30 * MIN],
    ["Simmer 20 MINUTES", "20 MINUTES", 20 * MIN],
    ["cook for five minutes", "five minutes", 5 * MIN],
  ])("single time: %s", (text, match, low) => expect(times(text)).toEqual([[match, low, null]]));

  it.each([
    ["simmer for 1 hr 30 mins", "1 hr 30 mins", 90 * MIN],
    ["1 hour 15 minutes", "1 hour 15 minutes", 75 * MIN],
    ["1 hour and 15 minutes", "1 hour and 15 minutes", 75 * MIN],
    ["1h 5m", "1h 5m", 65 * MIN],
    ["1h30", "1h30", 90 * MIN],
    ["2 minutes 30 seconds", "2 minutes 30 seconds", 150],
  ])("combined units: %s", (text, match, low) => expect(times(text)).toEqual([[match, low, null]]));

  it.each([
    ["1½ hours", 90 * MIN],
    ["1 ½ hours", 90 * MIN],
    ["1 1/2 hours", 90 * MIN],
    ["1-1/2 hours", 90 * MIN],
    ["1.5 hours", 90 * MIN],
    ["½ hour", 30 * MIN],
    ["3/4 hour", 45 * MIN],
    ["half an hour", 30 * MIN],
    ["an hour", HOUR],
    ["an hour and a half", 90 * MIN],
    ["2 and a half hours", 150 * MIN],
  ])("fractions: %s", (text, low) => expect(times(`cook for ${text}, then stir`)).toEqual([[text, low, null]]));

  it.each([
    ["10–15 minutes", 10 * MIN, 15 * MIN],
    ["10 to 15 mins", 10 * MIN, 15 * MIN],
    ["20-25 min", 20 * MIN, 25 * MIN],
    ["3 or 4 minutes", 3 * MIN, 4 * MIN],
    ["1–1½ hours", HOUR, 90 * MIN],
    ["45 minutes to 1 hour", 45 * MIN, HOUR],
    ["30 secs - 1 min", 30, MIN],
    ["1 hour to 1 hour 15 minutes", HOUR, 75 * MIN],
    ["24-48 hours", 24 * HOUR, 48 * HOUR],
  ])("ranges: %s", (text, low, high) => expect(times(`Cook for ${text} until done.`)).toEqual([[text, low, high]]));

  it("finds several times in one step", () => {
    expect(times("Fry 3 to 4 minutes a side, simmer 1 hr 15 mins, rest for 10 minutes")).toEqual([
      ["3 to 4 minutes", 3 * MIN, 4 * MIN],
      ["1 hr 15 mins", 75 * MIN, null],
      ["10 minutes", 10 * MIN, null],
    ]);
    expect(times("5 minutes or 1 minute in a microwave")).toEqual([["5 minutes", 5 * MIN, null], ["1 minute", MIN, null]]);
  });

  it("keeps the position in the text", () => {
    const [d] = findDurations("Heat to 180 - 20 minutes");
    expect(d).toEqual({ index: 14, text: "20 minutes", low: 20 * MIN, high: null });
  });

  it.each([
    "Heat the oven to 180°C (350°F), 160C fan/gas 4",
    "Cut into 2 cm cubes, or 5mm slices",
    "Roll out to 1-1.5 cm thick",
    "Add 200 ml milk, 50 g sugar, 2 tbsp honey and 1 lb mince",
    "Halve the 2 small shallots and 3 mushrooms",
    "Serves 4 to 6",
    "Add 2 handfuls of spinach and 10 mint leaves",
    "Take a second pan and stir for a few minutes",
    "Spread over 2 m² of tray",
    "Rest for 0 minutes",
  ])("not a time: %s", (text) => expect(times(text)).toEqual([]));
});

it("formats seconds", () => {
  expect(formatSeconds(75 * MIN)).toBe("1 h 15 min");
  expect(formatSeconds(90)).toBe("1 min 30 sec");
  expect(formatSeconds(45)).toBe("45 sec");
});

it("picks slider steps that reach both ends", () => {
  expect(rangeStep(10 * MIN, 15 * MIN)).toBe(30);
  expect(rangeStep(45 * MIN, 75 * MIN)).toBe(60);
  expect(rangeStep(24 * HOUR, 48 * HOUR)).toBe(300);
  expect(rangeStep(10, 12)).toBe(1);
});

it("searches text full of numbers and gaps quickly", () => {
  const start = performance.now();
  for (const text of ["1".repeat(20_000), "1 ".repeat(10_000), "1" + " ".repeat(20_000), "1 - ".repeat(5_000)]) findDurations(text);
  expect(performance.now() - start).toBeLessThan(1500);
});
