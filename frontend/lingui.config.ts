import { defineConfig } from "@lingui/conf";
import { formatter } from "@lingui/format-po";
import { languages } from "./src/locales/languages";

export default defineConfig({
  // English is in the code, so only the other languages have a file.
  sourceLocale: "en",
  locales: languages.map((l) => l.code).filter((code) => code !== "en"),
  catalogs: [{ path: "<rootDir>/src/locales/{locale}", include: ["src"], exclude: ["**/*.test.*"] }],
  // Line numbers would change the files with every edit to the code.
  format: formatter({ lineNumbers: false }),
  // <Trans> uses the one language the whole app is in, so nothing has to be wrapped in a provider.
  runtimeConfigModule: { Trans: ["/src/components/Trans", "Trans"] },
});
