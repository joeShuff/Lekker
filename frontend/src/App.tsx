import { BrowserRouter, Navigate, Route, Routes, useLocation } from "react-router";
import { useMe } from "./api/hooks";
import { useLiveUpdates } from "./api/live";
import { Layout } from "./components/Layout";
import { SyncStatus } from "./components/SyncStatus";
import { ErrorText, Spinner } from "./components/ui";
import { AuthPage } from "./pages/AuthPage";
import { shareToken } from "./lib/share";
import { HouseholdSetupPage } from "./pages/HouseholdSetupPage";
import { SharedRecipePage } from "./pages/SharedRecipePage";
import { appRoutes, homePath } from "./routes";

/** A share link opens for anyone. Everything else needs a sign-in. */
export function App() {
  return (
    <BrowserRouter>
      <Pages />
    </BrowserRouter>
  );
}

function Pages() {
  const token = shareToken(useLocation().pathname);
  return token ? <SharedRecipePage key={token} token={token} /> : <SignedInApp />;
}

function SignedInApp() {
  const me = useMe();
  const ready = !!me.data?.currentHouseholdId;
  useLiveUpdates(ready, me.data?.currentHouseholdId);

  // An invite link opened while signed in goes to Settings, where the code is ready to join.
  const invite = new URLSearchParams(window.location.search).get("invite");

  if (me.isPending) return <Spinner />;
  if (me.error && me.data === undefined) return <div className="p-6"><ErrorText error={me.error} /></div>;
  if (!me.data) return <AuthPage />;
  if (!ready) return <HouseholdSetupPage me={me.data} />;

  return (
    <>
      <SyncStatus />
      <Routes>
        <Route element={<Layout />}>
          {appRoutes.map((r) => (
            <Route key={r.path} path={r.path} element={r.element} />
          ))}
          <Route path="*" element={<Navigate to={invite ? `/household?invite=${encodeURIComponent(invite)}` : homePath} replace />} />
        </Route>
      </Routes>
    </>
  );
}
