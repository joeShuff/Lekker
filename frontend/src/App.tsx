import { BrowserRouter, Navigate, Route, Routes, useLocation } from "react-router";
import { useFeatures, useMe } from "./api/hooks";
import { useLiveUpdates } from "./api/live";
import { ErrorBoundary } from "./components/ErrorBoundary";
import { Layout } from "./components/Layout";
import { ErrorText, Spinner } from "./components/ui";
import { AuthPage } from "./pages/AuthPage";
import { shareToken } from "./lib/share";
import { HouseholdSetupPage } from "./pages/HouseholdSetupPage";
import { SharedRecipePage } from "./pages/SharedRecipePage";
import { homePath, shownRoutes } from "./routes";

/** A share link opens for anyone. Everything else needs a sign-in. */
export function App() {
  return (
    <ErrorBoundary>
      <BrowserRouter>
        <Pages />
      </BrowserRouter>
    </ErrorBoundary>
  );
}

function Pages() {
  const token = shareToken(useLocation().pathname);
  return token ? <SharedRecipePage key={token} token={token} /> : <SignedInApp />;
}

function SignedInApp() {
  const me = useMe();
  const features = useFeatures();
  const ready = !!me.data?.currentHouseholdId;
  useLiveUpdates(ready, me.data?.currentHouseholdId);

  // An invite link opened while signed in goes to Settings, where the code is ready to join.
  const invite = new URLSearchParams(window.location.search).get("invite");

  if (me.isPending) return <Spinner />;
  if (me.error) return <div className="p-6"><ErrorText error={me.error} /></div>;
  if (!me.data) return <AuthPage />;
  if (!ready) return <HouseholdSetupPage me={me.data} />;

  return (
    <Routes>
      <Route element={<Layout />}>
        {shownRoutes(features).map((r) => (
          <Route key={r.path} path={r.path} element={r.element} />
        ))}
        <Route path="*" element={<Navigate to={invite ? `/household?invite=${encodeURIComponent(invite)}` : homePath(features)} replace />} />
      </Route>
    </Routes>
  );
}
