import { readdirSync, readFileSync } from "node:fs";
import { describe, expect, it } from "vitest";
import { languages } from "./languages";

const read = (code: string) =>
  readFileSync(`src/locales/${code}.po`, "utf8").split("\n\n").slice(1).filter((entry) => !entry.startsWith("#~")).map((entry) => {
    const field = (name: string) => [...(entry.match(new RegExp(`^${name} ((?:".*"\\n?)+)`, "m"))?.[1] ?? "").matchAll(/"(.*)"/g)].map((m) => m[1]).join("");
    return { english: field("msgid"), text: field("msgstr") };
  });

/** What gets filled in, and the tags around parts of it. */
const parts = (text: string) => [...new Set(text.match(/\{\w+(?=[,}])|<\/?\d+\/?>/g))].sort();

describe.each(languages.filter((l) => l.code !== "en"))("$name", ({ code }) => {
  const messages = read(code);

  it("has every text", () => {
    expect(messages.length).toBeGreaterThan(0);
    expect(messages.filter((m) => !m.text).map((m) => m.english)).toEqual([]);
  });

  it("fills in the same things as the English", () => {
    expect(messages.filter((m) => String(parts(m.text)) !== String(parts(m.english)))).toEqual([]);
  });
});

it("every translation file is a language you can pick", () => {
  const files = readdirSync("src/locales").filter((f) => f.endsWith(".po")).map((f) => f.replace(".po", ""));
  expect(files.sort()).toEqual(languages.map((l) => l.code).filter((c) => c !== "en").sort());
});
