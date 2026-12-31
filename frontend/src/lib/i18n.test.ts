import { afterEach, describe, expect, it, vi } from "vitest";
import { i18n } from "@lingui/core";
import { plural, t } from "@lingui/core/macro";
import { applyLanguage, dateLocale, initLanguage, joinNames, phoneLanguage, storedLanguage } from "./i18n";
import { slotLabel } from "./slots";
import { formatQuantity } from "./units";

describe("language", () => {
  afterEach(async () => {
    localStorage.clear();
    vi.restoreAllMocks();
    await initLanguage();
  });

  it("follows the phone, whatever region it adds", () => {
    expect(phoneLanguage(["nl-BE", "en-GB"])).toBe("nl");
    expect(phoneLanguage(["xx", "nl"])).toBe("nl");
    expect(phoneLanguage(["xx"])).toBe("en");
    expect(phoneLanguage([])).toBe("en");
  });

  it("a saved choice beats the phone, unless Lekker doesn't have it", async () => {
    vi.spyOn(navigator, "languages", "get").mockReturnValue(["nl-NL"]);
    localStorage.setItem("lekker-language", "en");
    await applyLanguage();
    expect(i18n.locale).toBe("en");
    localStorage.setItem("lekker-language", "xx");
    expect(storedLanguage()).toBe("system");
    await applyLanguage();
    expect(i18n.locale).toBe("nl");
  });

  it("changes text, plurals, units, dates and numbers", async () => {
    const n = 2;
    const count = () => plural(n, { one: "# recipe", other: "# recipes" });
    expect([t`Save`, count(), slotLabel("dinner"), joinNames(["a", "b"])]).toEqual(["Save", "2 recipes", "Dinner", "a and b"]);
    await applyLanguage("nl");
    expect([t`Save`, count(), slotLabel("dinner"), joinNames(["a", "b"])]).toEqual(["Opslaan", "2 recepten", "Diner", "a en b"]);
    expect(formatQuantity(1, "clove")).toBe("1 teentje");
    expect(formatQuantity(1.2, "l")).toBe("1,2l");
    expect(dateLocale()).toBe("nl-NL");
    expect(document.documentElement.lang).toBe("nl-NL");
  });

  it("keeps the last one picked when an earlier one arrives late", async () => {
    await Promise.all([applyLanguage("nl"), applyLanguage("en")]);
    expect(i18n.locale).toBe("en");
  });
});
