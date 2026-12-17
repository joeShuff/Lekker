import type { ReactNode } from "react";
import { AislesPage } from "./pages/AislesPage";
import { IngredientsPage } from "./pages/IngredientsPage";
import { SettingsPage } from "./pages/SettingsPage";

export interface AppRoute {
  path: string;
  element: ReactNode;
}

/** Pages inside the signed-in layout. */
export const appRoutes: AppRoute[] = [
  { path: "/settings", element: <SettingsPage /> },
  { path: "/ingredients", element: <IngredientsPage /> },
  { path: "/aisles", element: <AislesPage /> },
];

/** Where "/" goes. */
export const homePath = "/settings";
