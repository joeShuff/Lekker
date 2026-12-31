/**
 * The languages Lekker can be shown in. `dates` says how dates and numbers are written.
 * To add one, put it here, run `npm run i18n` and translate the file that makes: see "Translations" in README.md.
 */
export const languages = [
  { code: "en", name: "English", dates: "en-GB" },
  { code: "nl", name: "Nederlands", dates: "nl-NL" },
] as const satisfies { code: string; name: string; dates: string }[];

export type Language = (typeof languages)[number]["code"];
