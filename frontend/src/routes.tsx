import type { ReactNode } from "react";
import { Navigate } from "react-router";
import type { Feature, Features } from "./api/types";
import { shownNavItems } from "./components/nav";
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
  /** The page goes when the household has this turned off. */
  feature?: Feature;
}

/** Pages inside the signed-in layout. */
export const appRoutes: AppRoute[] = [
  { path: "/plan", element: <PlanPage />, feature: "plan" },
  { path: "/recipes", element: <RecipesPage /> },
  { path: "/recipes/new", element: <RecipeEditPage /> },
  { path: "/recipes/menus", element: <MenusPage />, feature: "plan" },
  { path: "/recipes/menus/:id", element: <MenuPage />, feature: "plan" },
  { path: "/recipes/find", element: <FindRecipesPage /> },
  { path: "/recipes/:id", element: <RecipePage /> },
  { path: "/recipes/:id/edit", element: <RecipeEditPage /> },
  { path: "/shopping", element: <ShoppingPage />, feature: "shopping" },
  { path: "/shopping/manage", element: <ShoppingManagePage />, feature: "shopping" },
  { path: "/shopping/cards", element: <CardsPage />, feature: "shopping" },
  { path: "/stock", element: <StockPage />, feature: "freezer" },
  { path: "/account", element: <AccountPage /> },
  { path: "/household", element: <HouseholdPage /> },
  { path: "/ingredients", element: <IngredientsPage /> },
  { path: "/aisles", element: <AislesPage />, feature: "shopping" },
  { path: "/import", element: <ImportPage /> },
  { path: "/import/runs/:id", element: <ImportRunPage /> },
  { path: "/import/:provider", element: <ImportProviderPage /> },
  { path: "/import/:provider/:action", element: <ImportActionPage /> },
];

/** The pages of anything turned off go to the home page. They stay as routes, or "/recipes/menus" would open as a recipe. */
export const shownRoutes = (features: Features): AppRoute[] =>
  appRoutes.map((r) => (!r.feature || features[r.feature] ? r : { ...r, element: <Navigate to={homePath(features)} replace /> }));

/** Where "/" goes: the first page in the navigation. */
export const homePath = (features: Features) => shownNavItems(features)[0].to;
