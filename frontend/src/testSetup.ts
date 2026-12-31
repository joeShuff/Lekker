import { initLanguage } from "./lib/i18n";

// Tests read English. jsdom asks for en-US, so nothing else is loaded.
await initLanguage();
