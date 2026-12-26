import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { App } from "../App";
import { api, ApiError } from "../api/client";
import { shareToken } from "../lib/share";
import { getTimers, removeTimer } from "../lib/timers";

const recipe = {
  name: "Garlic butter pasta",
  servings: 2,
  photoIds: [5],
  ingredients: [{ id: 1, ingredientId: 7, name: "Butter", amount: 50, unit: "g", optional: false }],
  steps: [{ id: 1, text: "Melt {{ingredient:7}} for 5 minutes" }],
  allowPdf: true,
  unitSystem: "metric",
};

function open() {
  window.history.replaceState(null, "", "/share/abc-_1");
  const client = new QueryClient({ defaultOptions: { queries: { retry: false } } });
  return render(<QueryClientProvider client={client}><App /></QueryClientProvider>);
}

afterEach(() => {
  cleanup();
  getTimers().forEach((t) => removeTimer(t.id));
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
    expect(screen.getByText("Download PDF").getAttribute("href")).toBe("/api/shared/abc-_1/pdf?servings=3");
    expect(screen.getAllByRole("button").map((b) => b.getAttribute("aria-label") ?? b.textContent)).toEqual(["Fewer servings", "More servings", "5 minutes"]);
  });

  it("says when sharing has stopped", async () => {
    vi.spyOn(api, "get").mockRejectedValue(new ApiError(404, "gone"));
    open();
    expect(await screen.findByText("This recipe isn't shared any more")).toBeTruthy();
  });

  it("asks for a password, then opens", async () => {
    let locked = true;
    vi.spyOn(api, "get").mockImplementation(async () => {
      if (locked) throw new ApiError(401, "This recipe needs a password");
      return { ...recipe, allowPdf: false, comments: [{ date: "2026-12-20", text: "More garlic next time", photoIds: [8] }] } as never;
    });
    const post = vi.spyOn(api, "post").mockImplementation(async (_path, body) => {
      if ((body as { password: string }).password !== "saffron") throw new ApiError(403, "That's not the right password");
      locked = false;
      return undefined as never;
    });
    open();
    const field = await screen.findByLabelText("Password");
    fireEvent.change(field, { target: { value: "paprika" } });
    fireEvent.click(screen.getByText("Open recipe"));
    expect(await screen.findByText("That's not the right password")).toBeTruthy();
    fireEvent.change(field, { target: { value: "saffron" } });
    fireEvent.click(screen.getByText("Open recipe"));
    expect(await screen.findByText("More garlic next time")).toBeTruthy();
    expect(screen.queryByText("Download PDF")).toBeNull();
    expect(screen.getByAltText("Photo of this meal").getAttribute("src")).toBe("/api/shared/abc-_1/photos/8?size=thumb");
    expect(post.mock.calls[0][0]).toBe("/api/shared/abc-_1/unlock");
  });

  it("starts a timer from a time in a step", async () => {
    vi.spyOn(api, "get").mockResolvedValue(recipe as never);
    open();
    fireEvent.click(await screen.findByText("5 minutes"));
    expect(getTimers()).toMatchObject([{ page: "/share/abc-_1", recipeName: "Garlic butter pasta", step: 1, seconds: 300 }]);
    expect(await screen.findByText("5:00")).toBeTruthy();
    expect(screen.getByText("Step 1 · Garlic butter pasta").closest("a")!.getAttribute("href")).toBe("/share/abc-_1#step-1");
  });

  it("switches every temperature to the next scale from a tap on one", async () => {
    const steps = [{ id: 1, text: "Heat the oven to 200C/180C fan/gas 6" }, { id: 2, text: "Roast until it's 74C inside, then turn down to 160C" }];
    vi.spyOn(api, "get").mockResolvedValue({ ...recipe, steps, ovenScale: "fan" } as never);
    open();
    fireEvent.click(await screen.findByText("180°C fan"));
    expect(screen.getByText("400°F").closest("li")!.textContent).toBe("1Heat the oven to 400°F");
    expect(screen.getByText("165°F")).toBeTruthy();
    fireEvent.click(screen.getByText("325°F"));
    expect(["gas mark 6", "74°C", "gas mark 3"].every((t) => screen.getByText(t))).toBe(true);
    fireEvent.click(screen.getByText("gas mark 3"));
    expect(["200°C", "74°C", "160°C"].every((t) => screen.getByText(t))).toBe(true);
  });

  it("only treats /share/<token> as a link", () => {
    expect(shareToken("/share/abc-_1")).toBe("abc-_1");
    expect(shareToken("/share/")).toBeNull();
    expect(shareToken("/recipes/1")).toBeNull();
  });
});
