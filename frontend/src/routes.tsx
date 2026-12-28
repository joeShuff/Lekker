import type { ReactNode } from "react";
import type { Feature, Features } from "./api/types";
import { shownNavItems } from "./components/nav";
import { AislesPage } from "./pages/AislesPage";
import { BackupsPage } from "./pages/BackupsPage";
import { ImportActionPage, ImportPage, ImportProviderPage } from "./pages/ImportPage";
import { ImportRunPage } from "./pages/ImportRunPage";
import { FindRecipesPage } from "./pages/FindRecipesPage";
import { PlanHistoryPage } from "./pages/PlanHistoryPage";
import { PlanPage } from "./pages/PlanPage";
import { RecipeEditPage } from "./pages/RecipeEditPage";
import { RecipePage } from "./pages/RecipePage";
import { RecipesPage } from "./pages/RecipesPage";
import { IngredientRecipesPage } from "./pages/IngredientRecipesPage";
import { IngredientsPage } from "./pages/IngredientsPage";
import { CardsPage } from "./pages/CardsPage";
import { AccountPage } from "./pages/AccountPage";
import { HouseholdHistoryPage } from "./pages/HouseholdHistoryPage";
import { HouseholdPage } from "./pages/HouseholdPage";
import { StockPage } from "./pages/StockPage";
import { ShoppingHistoryPage } from "./pages/ShoppingHistoryPage";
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
  { path: "/plan/history", element: <PlanHistoryPage />, feature: "plan" },
  { path: "/recipes", element: <RecipesPage /> },
  { path: "/recipes/new", element: <RecipeEditPage /> },
  { path: "/recipes/find", element: <FindRecipesPage /> },
  { path: "/recipes/:id", element: <RecipePage /> },
  { path: "/recipes/:id/edit", element: <RecipeEditPage /> },
  { path: "/shopping", element: <ShoppingPage />, feature: "shopping" },
  { path: "/shopping/manage", element: <ShoppingManagePage />, feature: "shopping" },
  { path: "/shopping/history", element: <ShoppingHistoryPage />, feature: "shopping" },
  { path: "/shopping/cards", element: <CardsPage />, feature: "shopping" },
  { path: "/stock", element: <StockPage />, feature: "freezer" },
  { path: "/account", element: <AccountPage /> },
  { path: "/household", element: <HouseholdPage /> },
  { path: "/household/backups", element: <BackupsPage /> },
  { path: "/household/history", element: <HouseholdHistoryPage /> },
  { path: "/ingredients", element: <IngredientsPage /> },
  { path: "/ingredients/:id/recipes", element: <IngredientRecipesPage /> },
  { path: "/aisles", element: <AislesPage />, feature: "shopping" },
  { path: "/import", element: <ImportPage /> },
  { path: "/import/runs/:id", element: <ImportRunPage /> },
  { path: "/import/:provider", element: <ImportProviderPage /> },
  { path: "/import/:provider/:action", element: <ImportActionPage /> },
];

export const shownRoutes = (features: Features) => appRoutes.filter((r) => !r.feature || features[r.feature]);

/** Where "/" goes, and the pages of anything turned off: the first page in the navigation. */
export const homePath = (features: Features) => shownNavItems(features)[0].to;
