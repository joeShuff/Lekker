import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor, within } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { App } from "./App";
import { api } from "./api/client";
import type { Features } from "./api/types";

const recipe = {
  id: 3, name: "Chilli", servings: 4, tags: [], photoIds: [], steps: [],
  ingredients: [{ id: 1, ingredientId: 7, name: "Rice", amount: 300, unit: "g", optional: false }],
};
const rice = { ingredientId: 7, name: "Rice", amount: 300, unit: "g", recipes: ["Chilli"], recipeIds: [3], inStock: true, optional: false };

describe("features a household has turned off", () => {
  let features: Features;
  const household = () => ({ id: 1, name: "Home", role: "owner", unitSystem: "metric", features });
  beforeEach(() => {
    vi.stubGlobal("EventSource", class { addEventListener() {} close() {} });
    vi.spyOn(api, "get").mockImplementation(async (path: string) => {
      if (path === "/api/me") return { id: 1, displayName: "Joe", currentHouseholdId: 1, households: [household()] } as never;
      if (path === "/api/household") return { ...household(), members: [] } as never;
      if (path === "/api/recipes/3") return recipe as never;
      if (path.startsWith("/api/recipes/3/ingredients") || path.startsWith("/api/meal-plan/ingredients")) return [rice] as never;
      if (path === "/api/stock") return [{ id: 5, recipeId: 3, name: "Chilli", quantity: 2, locationName: "Freezer", addedAt: "2026-12-01" }] as never;
      return [] as never;
    });
  });
  afterEach(() => {
    cleanup();
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  const open = (path: string, on: Partial<Features> = {}) => {
    features = { plan: false, shopping: false, freezer: false, ...on };
    window.history.replaceState(null, "", path);
    render(<QueryClientProvider client={new QueryClient()}><App /></QueryClientProvider>);
  };
  const tabs = async () => within((await screen.findAllByRole("navigation"))[0]).getAllByRole("link").map((l) => l.textContent);

  it("leaves the navigation, and their pages go to the first one left", async () => {
    open("/shopping/cards", { freezer: true });
    expect(await tabs()).toEqual(["Recipes", "Freezer"]);
    expect(window.location.pathname).toBe("/recipes");
  });

  it("keeps everything when it's all on", async () => {
    open("/stock", { plan: true, shopping: true, freezer: true });
    expect(await tabs()).toEqual(["Plan", "Recipes", "Shopping", "Freezer"]);
    expect(window.location.pathname).toBe("/stock");
  });

  it("takes their buttons off a recipe, but still says when it was made", async () => {
    open("/recipes/3");
    const post = vi.spyOn(api, "post").mockResolvedValue({ id: 8, title: "Chilli", recipeId: 3, done: true, photoIds: [] } as never);
    fireEvent.click(await screen.findByRole("button", { name: "Made it today" }));
    for (const name of ["Add to list", "Plan", "Put away"]) expect(screen.queryByRole("button", { name })).toBeNull();
    expect(screen.queryByText(/in the freezer/)).toBeNull();
    // Nothing to put away, so it ends after "How was it?".
    fireEvent.click(await screen.findByRole("button", { name: "Skip" }));
    await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
    expect(post).toHaveBeenCalledTimes(1);
  });

  it("doesn't leave shopping out for being in a freezer that's hidden", async () => {
    open("/recipes/3", { shopping: true });
    fireEvent.click(await screen.findByRole("button", { name: "Add to list" }));
    expect(await screen.findByRole("button", { name: "Add 1 to list" })).toBeTruthy();
    expect(screen.queryByText(/in stock/)).toBeNull();
  });

  it("is switched in household settings, one at a time", async () => {
    open("/household", { plan: true, shopping: true, freezer: true });
    const patch = vi.spyOn(api, "patch").mockImplementation(async () => {
      features = { ...features, freezer: false };
      return { ...household(), members: [] } as never;
    });
    fireEvent.click(await screen.findByRole("checkbox", { name: "Freezer" }));
    await waitFor(async () => expect(await tabs()).toEqual(["Plan", "Recipes", "Shopping"]));
    expect(patch).toHaveBeenCalledWith("/api/household", { features: { freezer: false } });
  });
});

describe("an invite link", () => {
  afterEach(() => {
    cleanup();
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
  });

  it("isn't offered again once signing up has used it", async () => {
    const me = { id: 2, displayName: "Sam", currentHouseholdId: 1, households: [{ id: 1, name: "Home", role: "member", unitSystem: "metric" }] };
    let signedIn = false;
    vi.stubGlobal("EventSource", class { addEventListener() {} close() {} });
    vi.spyOn(api, "get").mockImplementation(async (path: string) => {
      if (path === "/api/me") return (signedIn ? me : null) as never;
      if (path === "/api/auth/status") return { registrationOpen: false } as never;
      return [] as never;
    });
    const post = vi.spyOn(api, "post").mockImplementation(async () => {
      signedIn = true;
      return me as never;
    });
    window.history.replaceState(null, "", "/?invite=ABCD2345");
    render(<QueryClientProvider client={new QueryClient()}><App /></QueryClientProvider>);
    fireEvent.submit((await screen.findByDisplayValue("ABCD2345")).closest("form")!);
    await screen.findAllByRole("navigation");
    expect(post).toHaveBeenCalledWith("/api/auth/register", expect.objectContaining({ inviteCode: "ABCD2345" }));
    expect(window.location.pathname + window.location.search).toBe("/plan");
  });
});
