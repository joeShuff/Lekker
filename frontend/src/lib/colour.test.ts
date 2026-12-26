import { expect, it } from "vitest";
import { hexToHsv, hsvToHex } from "./colour";

it("finds colours on the wheel", () => {
  expect(hexToHsv("#FF0000")).toEqual({ h: 0, s: 1, v: 1 });
  expect(hexToHsv("#00FF00")).toEqual({ h: 120, s: 1, v: 1 });
  expect(hexToHsv("#0000FF")).toEqual({ h: 240, s: 1, v: 1 });
  expect(hexToHsv("#FFFFFF")).toEqual({ h: 0, s: 0, v: 1 });
});

it("gets back to the same colour", () => {
  for (const hex of ["#B8431B", "#00539F", "#FFD400", "#A8326E", "#010203", "#000000", "#FFFFFF", "#4A4A4A"]) expect(hsvToHex(hexToHsv(hex))).toBe(hex);
});
