import { useState, useSyncExternalStore } from "react";
import { i18n, type Messages } from "@lingui/core";
import { compileMessage } from "@lingui/message-utils/compileMessage";
import { languages, type Language } from "../locales/languages";

/** A language, or whichever of them the phone is set to. Kept per device, like the theme, so it works before signing in. */
export type LanguageChoice = "system" | Language;

const KEY = "lekker-language";
const catalogs = import.meta.glob<{ messages: Messages }>("../locales/*.po");

// The English in the code is read as it is, plurals and all.
i18n.setMessagesCompiler(compileMessage);

const supported = (code: string | null) => languages.find((l) => l.code === code)?.code;

export function storedLanguage(): LanguageChoice {
  return supported(localStorage.getItem(KEY)) ?? "system";
}

/** The first language the phone asks for that Lekker has, or else English. "pt-BR" gets "pt" if that's all there is. */
export function phoneLanguage(wanted: readonly string[] = navigator.languages): Language {
  return wanted.map((w) => supported(w) ?? supported(w.split("-")[0])).find((l) => l !== undefined) ?? "en";
}

let latest = 0;

/** Shows Lekker in a language. English is in the code; the others are fetched when they're needed. */
export async function applyLanguage(choice: LanguageChoice = storedLanguage()) {
  const asked = ++latest;
  const code = choice === "system" ? phoneLanguage() : choice;
  const messages = code === "en" ? {} : (await catalogs[`../locales/${code}.po`]()).messages;
  // Another one was picked while this one was on its way.
  if (asked !== latest) return;
  i18n.loadAndActivate({ locale: code, messages });
  document.documentElement.lang = dateLocale();
}

/** Called once before the app is drawn. Without signal for a language that isn't on the phone yet, it's English. */
export async function initLanguage() {
  i18n.loadAndActivate({ locale: "en", messages: {} });
  await applyLanguage().catch(() => {});
}

/** The language in use. The whole app is drawn again when it changes, so text can be made anywhere. */
export const useLocale = () => useSyncExternalStore((changed) => i18n.on("change", changed), () => i18n.locale);

export function useLanguage() {
  const [choice, setChoice] = useState<LanguageChoice>(storedLanguage);
  const [error, setError] = useState<unknown>(null);
  const set = async (c: LanguageChoice) => {
    setChoice(c);
    setError(null);
    try {
      await applyLanguage(c);
      if (c === "system") localStorage.removeItem(KEY);
      else localStorage.setItem(KEY, c);
    } catch (e) {
      setChoice(storedLanguage());
      setError(e);
    }
  };
  return { choice, set, error };
}

/** How dates and numbers are written, for the toLocale… and Intl functions. */
export const dateLocale = () => languages.find((l) => l.code === i18n.locale)?.dates ?? "en-GB";

/** For the middle of a sentence: "Dinner" becomes "dinner", except in German, where nouns keep their capital. */
export const midSentence = (s: string) => (i18n.locale === "de" ? s : s.toLowerCase());

/** "eggs", "eggs and ham", "eggs, ham and milk". */
export const joinNames = (names: string[]) => new Intl.ListFormat(dateLocale(), { type: "conjunction" }).format(names);
