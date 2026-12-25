import type { ReactNode } from "react";
import { AislesPage } from "./pages/AislesPage";
import { ImportActionPage, ImportPage, ImportProviderPage } from "./pages/ImportPage";
import { ImportRunPage } from "./pages/ImportRunPage";
import { MenuPage, MenusPage } from "./pages/MenusPage";
import { FindRecipesPage } from "./pages/FindRecipesPage";
import { PlanPage } from "./pages/PlanPage";
import { RecipeEditPage } from "./pages/RecipeEditPage";
import { RecipePage } from "./pages/RecipePage";
import { RecipesPage } from "./pages/RecipesPage";
import { IngredientsPage } from "./pages/IngredientsPage";
import { CardsPage } from "./pages/CardsPage";
import { AccountPage } from "./pages/AccountPage";
import { HouseholdPage } from "./pages/HouseholdPage";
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
  { path: "/recipes/menus", element: <MenusPage /> },
  { path: "/recipes/menus/:id", element: <MenuPage /> },
  { path: "/recipes/find", element: <FindRecipesPage /> },
  { path: "/recipes/:id", element: <RecipePage /> },
  { path: "/recipes/:id/edit", element: <RecipeEditPage /> },
  { path: "/shopping", element: <ShoppingPage /> },
  { path: "/shopping/manage", element: <ShoppingManagePage /> },
  { path: "/shopping/cards", element: <CardsPage /> },
  { path: "/stock", element: <StockPage /> },
  { path: "/account", element: <AccountPage /> },
  { path: "/household", element: <HouseholdPage /> },
  { path: "/ingredients", element: <IngredientsPage /> },
  { path: "/aisles", element: <AislesPage /> },
  { path: "/import", element: <ImportPage /> },
  { path: "/import/runs/:id", element: <ImportRunPage /> },
  { path: "/import/:provider", element: <ImportProviderPage /> },
  { path: "/import/:provider/:action", element: <ImportActionPage /> },
];

/** Where "/" goes. */
export const homePath = "/plan";
