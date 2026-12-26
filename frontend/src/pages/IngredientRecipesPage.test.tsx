import { afterEach, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter, Route, Routes } from "react-router";
import { api } from "../api/client";
import { IngredientRecipesPage } from "./IngredientRecipesPage";
import { IngredientsPage } from "./IngredientsPage";

const data: Record<string, unknown> = {
  "/api/ingredients": [{ id: 1, name: "Butter", bulkStored: false, usageCount: 2 }, { id: 2, name: "Saffron", bulkStored: false, usageCount: 0 }],
  "/api/recipes": ["Roux", "Scones", "Curry", "Salad"].map((name, i) => ({ id: i + 1, name, servings: 4, tags: [], updatedAt: "" })),
  "/api/recipe-ingredients": [
    { recipeId: 1, needed: [1], optional: [], forMaking: [] },
    { recipeId: 2, needed: [], optional: [1], forMaking: [] },
    // Made with the roux, so the butter isn't its own.
    { recipeId: 3, needed: [], optional: [1], forMaking: [1] },
  ],
};

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

it("opens the recipes an ingredient is counted in", async () => {
  vi.spyOn(api, "get").mockImplementation(async (path: string) => (data[path] ?? null) as never);
  render(
    <QueryClientProvider client={new QueryClient()}>
      <MemoryRouter initialEntries={["/ingredients"]}>
        <Routes>
          <Route path="/ingredients" element={<IngredientsPage />} />
          <Route path="/ingredients/:id/recipes" element={<IngredientRecipesPage />} />
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
  await screen.findByText("Saffron");
  expect(screen.queryByRole("link", { name: /with Saffron/ })).toBeNull();
  fireEvent.click(screen.getByRole("link", { name: "2 recipes with Butter" }));

  await screen.findByText("Recipes with Butter");
  expect((await screen.findByText("Roux")).closest("a")!.getAttribute("href")).toBe("/recipes/1");
  expect(screen.getByText("Scones").closest("a")!.textContent).toContain("Optional");
  expect(screen.queryByText("Curry")).toBeNull();
  expect(screen.queryByText("Salad")).toBeNull();
});
