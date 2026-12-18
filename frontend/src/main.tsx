import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { QueryClient } from "@tanstack/react-query";
import { PersistQueryClientProvider } from "@tanstack/react-query-persist-client";
import { createSyncStoragePersister } from "@tanstack/query-sync-storage-persister";
import { registerSW } from "virtual:pwa-register";
import { App } from "./App";
import "./index.css";
import { initTheme } from "./lib/theme";

initTheme();

const queryClient = new QueryClient({
  defaultOptions: {
    // Keep data for a week so the app opens with the last list even without signal.
    queries: { staleTime: 10_000, gcTime: 7 * 24 * 3600_000, retry: 1, refetchOnWindowFocus: true, networkMode: "offlineFirst" },
    mutations: { networkMode: "offlineFirst" },
  },
});

const persister = createSyncStoragePersister({ storage: window.localStorage, key: "lekker.cache" });

registerSW({ immediate: true });

createRoot(document.getElementById("root")!).render(
  <StrictMode>
    <PersistQueryClientProvider client={queryClient} persistOptions={{ persister, maxAge: 7 * 24 * 3600_000, buster: "1" }}>
      <App />
    </PersistQueryClientProvider>
  </StrictMode>,
);
