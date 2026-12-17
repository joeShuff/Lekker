import type { ReactNode } from "react";
import { SettingsPage } from "./pages/SettingsPage";

export interface AppRoute {
  path: string;
  element: ReactNode;
}

/** Pages inside the signed-in layout. */
export const appRoutes: AppRoute[] = [{ path: "/settings", element: <SettingsPage /> }];

/** Where "/" goes. */
export const homePath = "/settings";
