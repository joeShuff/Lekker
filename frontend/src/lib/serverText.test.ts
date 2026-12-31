import { readdirSync, readFileSync } from "node:fs";
import { afterEach, describe, expect, it } from "vitest";
import { applyLanguage } from "./i18n";
import { serverMessages, serverText } from "./serverText";

describe("serverText", () => {
  afterEach(() => applyLanguage("en"));

  it("leaves English as it came", () => {
    expect(serverText("Item not found")).toBe("Item not found");
  });

  it("says it in the app's language, with what was filled in", async () => {
    await applyLanguage("nl");
    expect(serverText("Item not found")).toBe("Item niet gevonden");
    expect(serverText("A recipe can have up to 200 steps")).toBe("Een recept kan maximaal 200 stappen hebben");
    expect(serverText("Something new")).toBe("Something new");
  });

  it("has only messages the server still sends", () => {
    const folders = ["../backend/src/main/kotlin", "../shared"];
    const source = folders.flatMap((folder) =>
      readdirSync(folder, { recursive: true, encoding: "utf8" })
        .filter((file) => file.endsWith(".kt"))
        .map((file) => readFileSync(`${folder}/${file}`, "utf8")),
    ).join("\n").replaceAll('\\"', '"');
    expect(Object.keys(serverMessages).filter((message) => !source.includes(message))).toEqual([]);
  });
});
