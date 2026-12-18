import { useEffect, useState } from "react";

/** Light, dark or follow the phone. Kept per device, since one person's phone may be dark and another's not. */
export type ThemeChoice = "system" | "light" | "dark";

const KEY = "lekker-theme";
const colours = { light: "#b8431b", dark: "#17120e" };
const media = () => window.matchMedia("(prefers-color-scheme: dark)");

export function storedTheme(): ThemeChoice {
  const v = localStorage.getItem(KEY);
  return v === "light" || v === "dark" ? v : "system";
}

/** Puts the class on <html> and sets the status bar colour. index.html runs the same logic before first paint. */
export function applyTheme(choice: ThemeChoice = storedTheme()) {
  const dark = choice === "dark" || (choice === "system" && media().matches);
  document.documentElement.classList.toggle("dark", dark);
  document.querySelector('meta[name="theme-color"]')?.setAttribute("content", dark ? colours.dark : colours.light);
}

/** Called once at start-up: applies the theme and follows the phone when it switches between light and dark. */
export function initTheme() {
  applyTheme();
  media().addEventListener("change", () => applyTheme());
}

export function useTheme() {
  const [choice, setChoice] = useState<ThemeChoice>(storedTheme);
  useEffect(() => applyTheme(choice), [choice]);
  const set = (c: ThemeChoice) => {
    if (c === "system") localStorage.removeItem(KEY);
    else localStorage.setItem(KEY, c);
    setChoice(c);
  };
  return [choice, set] as const;
}
