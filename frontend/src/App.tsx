import { BrowserRouter, Navigate, Route, Routes } from "react-router";
import { useActiveHousehold, useMe } from "./api/hooks";
import { useLiveUpdates } from "./api/live";
import { Layout } from "./components/Layout";
import { ErrorText, Spinner } from "./components/ui";
import { AuthPage } from "./pages/AuthPage";
import { HouseholdSetupPage } from "./pages/HouseholdSetupPage";
import { appRoutes, homePath } from "./routes";

export function App() {
  const me = useMe();
  const householdId = useActiveHousehold(me.data);
  const ready = householdId != null;
  useLiveUpdates(ready, householdId);

  if (me.isPending) return <Spinner />;
  if (me.error) return <div className="p-6"><ErrorText error={me.error} /></div>;
  if (!me.data) return <AuthPage />;
  if (!ready) return <HouseholdSetupPage me={me.data} />;

  return (
    <BrowserRouter>
      <Routes>
        <Route element={<Layout />}>
          {appRoutes.map((r) => (
            <Route key={r.path} path={r.path} element={r.element} />
          ))}
          <Route path="*" element={<Navigate to={homePath} replace />} />
        </Route>
      </Routes>
    </BrowserRouter>
  );
}
