import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter } from "react-router";
import { api } from "../api/client";
import { AddMealSheet } from "./MealSheets";

const recipes = [
  { id: 1, name: "Lasagne", servings: 4, totalMinutes: 90, tags: [], updatedAt: "" },
  { id: 2, name: "Pancakes", servings: 3, tags: [], updatedAt: "" },
];

describe("AddMealSheet", () => {
  beforeEach(() => {
    vi.spyOn(api, "get").mockImplementation(async (path: string) =>
      (path === "/api/recipes" ? recipes : path === "/api/me" ? { households: [] } : []) as never);
  });
  afterEach(() => {
    cleanup();
    vi.restoreAllMocks();
  });

  const show = () =>
    render(
      <QueryClientProvider client={new QueryClient()}>
        <MemoryRouter><AddMealSheet open onClose={() => {}} date="2026-12-24" /></MemoryRouter>
      </QueryClientProvider>,
    );

  it("asks for the details once a recipe is picked, and can go back to the list", async () => {
    show();
    await screen.findByText("Pancakes");
    expect(screen.queryByLabelText("Servings")).toBeNull();

    fireEvent.change(screen.getByLabelText("Search recipes"), { target: { value: "lasa " } });
    expect(screen.queryByText("Pancakes")).toBeNull();
    fireEvent.click(screen.getByText("Lasagne"));
    expect((screen.getByLabelText("Servings") as HTMLInputElement).value).toBe("4");

    fireEvent.click(screen.getByText("Change"));
    fireEvent.click(screen.getByText("Pancakes"));
    expect((screen.getByLabelText("Servings") as HTMLInputElement).value).toBe("3");
  });

  it("plans the picked recipe on the chosen day", async () => {
    const post = vi.spyOn(api, "post").mockResolvedValue({} as never);
    show();
    fireEvent.click(await screen.findByText("Pancakes"));
    fireEvent.click(screen.getByText("Add to plan"));
    await waitFor(() => expect(post).toHaveBeenCalled());
    expect(post.mock.calls[0]).toEqual(["/api/meal-plan", { date: "2026-12-24", slot: "dinner", recipeId: 2, stockItemId: null, title: null, servings: 3 }]);
  });
});
