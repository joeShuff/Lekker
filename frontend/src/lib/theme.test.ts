import { afterEach, describe, expect, it, vi } from "vitest";
import { applyTheme, storedTheme } from "./theme";

function mockSystemDark(dark: boolean) {
  vi.stubGlobal("matchMedia", () => ({ matches: dark, addEventListener() {}, removeEventListener() {} }));
}

describe("theme", () => {
  afterEach(() => {
    localStorage.clear();
    document.documentElement.classList.remove("dark");
    vi.unstubAllGlobals();
  });

  it("follows the phone when nothing is saved", () => {
    mockSystemDark(true);
    expect(storedTheme()).toBe("system");
    applyTheme();
    expect(document.documentElement.classList.contains("dark")).toBe(true);
  });

  it("a saved choice beats the phone", () => {
    mockSystemDark(true);
    localStorage.setItem("lekker-theme", "light");
    applyTheme();
    expect(document.documentElement.classList.contains("dark")).toBe(false);
    mockSystemDark(false);
    applyTheme("dark");
    expect(document.documentElement.classList.contains("dark")).toBe(true);
  });
});
