import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { QueryClient } from "@tanstack/react-query";
import { PersistQueryClientProvider } from "@tanstack/react-query-persist-client";
import { createSyncStoragePersister } from "@tanstack/query-sync-storage-persister";
import { registerSW } from "virtual:pwa-register";
import { CACHE_KEY } from "./api/cache";
import { App } from "./App";
import { Localised } from "./components/Localised";
import "./index.css";
import { initLanguage } from "./lib/i18n";
import { initTheme } from "./lib/theme";
import { VERSION } from "./lib/version";

console.info(`Lekker ${VERSION}`);
initTheme();

const queryClient = new QueryClient({
  defaultOptions: {
    // Keep data for a week so the app opens with the last list even without signal.
    queries: { staleTime: 10_000, gcTime: 7 * 24 * 3600_000, retry: 1, refetchOnWindowFocus: true, networkMode: "offlineFirst" },
    mutations: { networkMode: "offlineFirst" },
  },
});

const persister = createSyncStoragePersister({ storage: window.localStorage, key: CACHE_KEY });

// The browser only looks for a new version when the app is opened from scratch, and an installed
// app on a phone can stay open in the background for days. So also look each time it comes back
// to the front. A new version takes over and reloads the page straight away (registerType autoUpdate).
registerSW({
  immediate: true,
  onRegisteredSW(_url, registration) {
    if (!registration) return;
    document.addEventListener("visibilitychange", () => {
      if (document.visibilityState === "visible" && navigator.onLine) registration.update().catch(() => {});
    });
  },
});

await initLanguage();

createRoot(document.getElementById("root")!).render(
  <StrictMode>
    <PersistQueryClientProvider client={queryClient} persistOptions={{ persister, maxAge: 7 * 24 * 3600_000, buster: "1" }}>
      <Localised><App /></Localised>
    </PersistQueryClientProvider>
  </StrictMode>,
);
