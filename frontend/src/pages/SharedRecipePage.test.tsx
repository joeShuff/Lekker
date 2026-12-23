import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { App } from "../App";
import { api, ApiError } from "../api/client";
import { shareToken } from "../lib/share";

const recipe = {
  name: "Garlic butter pasta",
  servings: 2,
  photoIds: [5],
  ingredients: [{ id: 1, ingredientId: 7, name: "Butter", amount: 50, unit: "g", optional: false }],
  steps: [{ id: 1, text: "Melt {{ingredient:7}} for 5 minutes" }],
  unitSystem: "metric",
};

function open() {
  window.history.replaceState(null, "", "/share/abc-_1");
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(<QueryClientProvider client={client}><App /></QueryClientProvider>);
}

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
  window.history.replaceState(null, "", "/");
});

describe("a shared recipe", () => {
  it("opens without signing in, scales, and has nothing to edit", async () => {
    const get = vi.spyOn(api, "get").mockResolvedValue(recipe as never);
    const { container } = open();
    await screen.findByRole("heading", { name: "Garlic butter pasta" });
    expect(get.mock.calls.map((c) => c[0])).toEqual(["/api/shared/abc-_1"]);
    expect(container.querySelector("img[src='/api/shared/abc-_1/photos/5']")).toBeTruthy();
    fireEvent.click(screen.getByLabelText("More servings"));
    expect(screen.getByText("75g")).toBeTruthy();
    expect(screen.getByText("75g Butter")).toBeTruthy();
    expect(screen.getAllByRole("button").map((b) => b.getAttribute("aria-label"))).toEqual(["Fewer servings", "More servings"]);
  });

  it("says when sharing has stopped", async () => {
    vi.spyOn(api, "get").mockRejectedValue(new ApiError(404, "gone"));
    open();
    expect(await screen.findByText("This recipe isn't shared any more")).toBeTruthy();
  });

  it("only treats /share/<token> as a link", () => {
    expect(shareToken("/share/abc-_1")).toBe("abc-_1");
    expect(shareToken("/share/")).toBeNull();
    expect(shareToken("/recipes/1")).toBeNull();
  });
});
