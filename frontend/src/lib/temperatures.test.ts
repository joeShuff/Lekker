import { describe, expect, it } from "vitest";
import { findTemperatures, formatTemperature, nextScale } from "./temperatures";

/** Each temperature found, as [text, °C, fan, °F]. */
const temps = (text: string, before?: string) =>
  findTemperatures(text, before).map((t) => [t.text, formatTemperature(t, "celsius"), formatTemperature(t, "fan"), formatTemperature(t, "fahrenheit")]);

describe("findTemperatures", () => {
  it.each([
    ["190C/170C fan/gas 5. Tip the flour", "190C/170C fan", "190°C", "170°C fan", "375°F"],
    ["200C (180C fan). Use a dish", "200C (180C fan)", "200°C", "180°C fan", "400°F"],
    ["170C (155C fan)/gas 3½.", "170C (155C fan)", "170°C", "155°C fan", "350°F"],
    ["200C (400F) and line a tray", "200C (400F)", "200°C", "180°C fan", "400°F"],
    ["180C/350F.", "180C/350F", "180°C", "160°C fan", "350°F"],
    ["190°C (375°F).", "190°C (375°F)", "190°C", "170°C fan", "375°F"],
    ["160C/320F.", "160C/320F", "160°C", "140°C fan", "320°F"],
    ["180°C/350°F (160°C fan-forced)", "180°C/350°F (160°C fan-forced)", "180°C", "160°C fan", "350°F"],
    ["200C/fan180C/gas 6", "200C/fan180C", "200°C", "180°C fan", "400°F"],
    ["200C fan 180C", "200C fan 180C", "200°C", "180°C fan", "400°F"],
    ["200/180C fan", "200/180C fan", "200°C", "180°C fan", "400°F"],
    ["180C/160 fan", "180C/160 fan", "180°C", "160°C fan", "350°F"],
    ["180C (160C in a fan oven)", "180C (160C in a fan oven)", "180°C", "160°C fan", "350°F"],
    ["180 degrees Celsius", "180 degrees Celsius", "180°C", "160°C fan", "350°F"],
    ["425 F", "425 F", "220°C", "200°C fan", "425°F"],
    ["160C fan", "160C fan", "180°C", "160°C fan", "350°F"],
    ["200C/390F fan", "200C/390F fan", "220°C", "200°C fan", "425°F"],
    ["180-200C", "180-200C", "180-200°C", "160-180°C fan", "350-400°F"],
    ["200C - 180C fan", "200C - 180C fan", "200°C", "180°C fan", "400°F"],
  ])("oven: %s", (text, ...expected) => expect(temps(`Heat the oven to ${text}`)).toEqual([expected]));

  it("reads a fan oven named first", () => {
    expect(temps("Preheat a fan oven to 180C.")).toEqual([["180C", "200°C", "180°C fan", "400°F"]]);
  });

  it("keeps a gas mark written in the middle", () => {
    const [middle] = findTemperatures("Heat oven to 200C/gas 6/180C fan.");
    expect([middle.text, middle.gas]).toEqual(["200C/gas 6/180C fan", "gas 6"]);
    const [inBrackets] = findTemperatures("Heat oven to 200C (180C fan, gas mark 6).");
    expect([inBrackets.text, inBrackets.gas]).toEqual(["200C (180C fan, gas mark 6)", "gas mark 6"]);
    expect(findTemperatures("Heat oven to 200C/180C fan/gas 6.")[0].gas).toBeNull();
  });

  it("finds different temperatures separately", () => {
    expect(temps("Roast at 220C, then 160C fan, turn it up from 180C to 200C").map((t) => t[0])).toEqual(["220C", "160C fan", "180C to 200C"]);
    expect(temps("Heat the oven to 200C, 74C inside").map((t) => t[0])).toEqual(["200C", "74C"]);
  });

  it.each([
    ["until it reaches 74C (165F) in the thickest part", "74C (165F)", "74°C", "165°F"],
    ["until the pork reaches 63°C inside", "63°C", "63°C", "145°F"],
    ["Heat the oil to 180C and fry", "180C", "180°C", "356°F"],
    ["Air fry at 200C", "200C", "200°C", "392°F"],
    ["Cook at 200C in an air fryer", "200C", "200°C", "392°F"],
    ["Boil the sugar until it's 121C", "121C", "121°C", "250°F"],
  ])("no fan version: %s", (text, match, c, f) => expect(temps(text)).toEqual([[match, c, c, f]]));

  it("knows what the step said before", () => {
    expect(temps(" to 180C", "Heat the vegetable oil")[0][2]).toBe("180°C");
    expect(temps(" and roast at 180C", "Rub with olive oil")[0][2]).toBe("160°C fan");
    expect(temps("Turn the heat down to 160C", "Fry in oil. ")[0][2]).toBe("140°C fan");
  });

  it("keeps the position in the text", () => {
    expect(findTemperatures("Heat to 180C.")[0].index).toBe(8);
  });

  it.each([
    "Turn the tray 180 degrees",
    "Heat the oven to 350 degrees",
    "Gas mark 6",
    "Freeze at -18C",
    "Bake for 45 mins-1 hr, then 10-15 minutes",
    "Add 200 ml cream, 250g flour and 10 figs",
    "Use a 20cm tin and 100 fan-shaped wafers",
    "Add 12 C water",
  ])("not a temperature: %s", (text) => expect(temps(text)).toEqual([]));

  it("goes round the scales, without fan when there's no oven", () => {
    const [oven] = findTemperatures("Heat the oven to 180C");
    expect([nextScale(oven, "celsius"), nextScale(oven, "fan"), nextScale(oven, "fahrenheit")]).toEqual(["fan", "fahrenheit", "celsius"]);
    const [meat] = findTemperatures("until it reaches 74C");
    expect([nextScale(meat, "celsius"), nextScale(meat, "fan"), nextScale(meat, "fahrenheit")]).toEqual(["fahrenheit", "fahrenheit", "celsius"]);
  });

  it("searches long text quickly", () => {
    const start = performance.now();
    for (const text of ["1".repeat(20_000), "1 ".repeat(10_000), "180" + " ".repeat(20_000), "180C / ".repeat(3_000), "oil 180C ".repeat(3_000), "fan ".repeat(5_000)]) findTemperatures(text);
    expect(performance.now() - start).toBeLessThan(1500);
  });
});
