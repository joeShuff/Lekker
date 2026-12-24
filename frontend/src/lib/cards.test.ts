import { expect, it } from "vitest";
import { barsPath, readableNumber } from "./cards";

it("joins neighbouring squares of a barcode", () => {
  expect(barsPath(["1101", "0010"])).toBe("M0 0h2v1h-2zM3 0h1v1h-1zM2 1h1v1h-1z");
});

it("groups long numbers", () => {
  expect(readableNumber("634004123456789")).toBe("6340 0412 3456 789");
  expect(readableNumber("12345678")).toBe("12345678");
  expect(readableNumber("https://example.com/123456789")).toBe("https://example.com/123456789");
});
