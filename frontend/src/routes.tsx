import type { ReactNode } from "react";
import { AislesPage } from "./pages/AislesPage";
import { ImportPage } from "./pages/ImportPage";
import { PlanPage } from "./pages/PlanPage";
import { RecipeEditPage } from "./pages/RecipeEditPage";
import { RecipePage } from "./pages/RecipePage";
import { RecipesPage } from "./pages/RecipesPage";
import { IngredientsPage } from "./pages/IngredientsPage";
import { SettingsPage } from "./pages/SettingsPage";
import { StockPage } from "./pages/StockPage";
import { ShoppingManagePage } from "./pages/ShoppingManagePage";
import { ShoppingPage } from "./pages/ShoppingPage";

export interface AppRoute {
  path: string;
  element: ReactNode;
}

/** Pages inside the signed-in layout. */
export const appRoutes: AppRoute[] = [
  { path: "/plan", element: <PlanPage /> },
  { path: "/recipes", element: <RecipesPage /> },
  { path: "/recipes/new", element: <RecipeEditPage /> },
  { path: "/recipes/:id", element: <RecipePage /> },
  { path: "/recipes/:id/edit", element: <RecipeEditPage /> },
  { path: "/shopping", element: <ShoppingPage /> },
  { path: "/shopping/manage", element: <ShoppingManagePage /> },
  { path: "/stock", element: <StockPage /> },
  { path: "/settings", element: <SettingsPage /> },
  { path: "/ingredients", element: <IngredientsPage /> },
  { path: "/aisles", element: <AislesPage /> },
  { path: "/import", element: <ImportPage /> },
];

/** Where "/" goes. */
export const homePath = "/plan";
