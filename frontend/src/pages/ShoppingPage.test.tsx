import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter } from "react-router";
import { api } from "../api/client";
import { ShoppingPage } from "./ShoppingPage";

const item = (id: number, name: string, categoryId?: number, categoryName?: string) =>
  ({ id, listId: 1, name, priority: "normal", tags: [], categoryId, categoryName, createdAt: "2026-12-27T08:00:00Z" });

// Lidl's learned order: beer, foil, milk, bananas, apples.
const list = {
  id: 1, name: "Shopping", shopId: 5, orderShopId: 5, learnedOrder: true, recent: [],
  items: [item(1, "Beer", 30, "Drinks"), item(2, "Foil"), item(3, "Milk", 20, "Dairy"), item(4, "Bananas", 10, "Fruit & veg"), item(5, "Apples", 10, "Fruit & veg")],
};
const data: Record<string, unknown> = {
  "/api/me": null,
  "/api/shopping-lists": [{ id: 1, name: "Shopping", shopId: 5, uncheckedCount: 5, urgentCount: 0 }],
  "/api/shopping-lists/1": list,
  "/api/shopping-lists/1?shopId=5": list,
  "/api/shops": [{ id: 5, name: "Lidl", trips: 2 }],
  "/api/categories": [{ id: 10, name: "Fruit & veg", position: 0 }, { id: 20, name: "Dairy", position: 1 }, { id: 30, name: "Drinks", position: 2 }],
};

const show = () => render(<QueryClientProvider client={new QueryClient()}><MemoryRouter><ShoppingPage /></MemoryRouter></QueryClientProvider>);
const names = () => screen.getAllByRole("button", { name: /^Tick off/ }).map((b) => b.getAttribute("aria-label")!.replace("Tick off ", ""));
const headings = () => screen.queryAllByRole("heading", { level: 2 }).map((h) => h.textContent);
const SHOP_ORDER = ["Beer", "Foil", "Milk", "Bananas", "Apples"];
const AISLE_ORDER = ["Apples", "Bananas", "Milk", "Beer", "Foil"];

beforeEach(() => {
  localStorage.clear();
  vi.spyOn(api, "get").mockImplementation(async (path: string) => (path in data ? data[path] : []) as never);
});
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

const sortBy = async () => (await screen.findByRole("combobox", { name: "Sort by" })) as HTMLSelectElement;
const sort = async (value: string) => {
  await screen.findByRole("button", { name: "Tick off Milk" });
  fireEvent.change(await sortBy(), { target: { value } });
};
const smart = () => screen.getByRole("option", { name: /^Smart/ }) as HTMLOptionElement;

it("sorts by the shop's order, aisle or name, and remembers the choice", async () => {
  show();
  await vi.waitFor(() => expect(names()).toEqual(SHOP_ORDER));
  expect((await sortBy()).value).toBe("smart");

  await sort("aisle");
  await vi.waitFor(() => expect(names()).toEqual(AISLE_ORDER));
  expect(headings()).toEqual(["Fruit & veg", "Dairy", "Drinks", "Other"]);

  await sort("name");
  expect(names()).toEqual(["Apples", "Bananas", "Beer", "Foil", "Milk"]);
  expect(headings()).toEqual([]);

  cleanup();
  show();
  expect((await sortBy()).value).toBe("name");
  await sort("smart");
  expect(names()).toEqual(SHOP_ORDER);
});

it("still teaches the shop's order when ticking in another order", async () => {
  const post = vi.spyOn(api, "post").mockResolvedValue(undefined as never);
  show();
  await sort("name");
  fireEvent.click(screen.getByRole("button", { name: "Tick off Milk" }));
  await vi.waitFor(() => expect(post).toHaveBeenCalledWith("/api/shopping-items/3/check", { shopId: 5 }));
});

it("groups by aisle when not at a shop", async () => {
  show();
  fireEvent.change(await screen.findByRole("combobox", { name: "Shop" }), { target: { value: "" } });
  await vi.waitFor(() => expect(names()).toEqual(AISLE_ORDER));
  expect((await sortBy()).value).toBe("aisle");
  expect(smart().disabled).toBe(true);
});

it("can't be smart until the shop's order is learned", async () => {
  const detail = "/api/shopping-lists/1?shopId=5";
  vi.spyOn(api, "get").mockImplementation(async (path: string) => (path === detail ? { ...list, learnedOrder: false } : path in data ? data[path] : []) as never);
  show();
  await screen.findByRole("button", { name: "Tick off Milk" });
  expect((await sortBy()).value).toBe("aisle");
  expect(smart().disabled).toBe(true);
});

it("makes a list from the lists sheet and opens it, and goes back to the first", async () => {
  let lists = data["/api/shopping-lists"] as { id: number; name: string }[];
  const get = vi.mocked(api.get).getMockImplementation()!;
  vi.spyOn(api, "get").mockImplementation((path) =>
    path === "/api/shopping-lists" ? Promise.resolve(lists as never)
      : path.startsWith("/api/shopping-lists/2") ? Promise.resolve({ ...list, id: 2, name: "IKEA", items: [item(9, "Billy bookcase")] } as never)
        : get(path));
  const post = vi.spyOn(api, "post").mockImplementation(async () => {
    lists = [...lists, { id: 2, name: "IKEA" }];
    return { id: 2 } as never;
  });
  show();
  fireEvent.click(await screen.findByRole("button", { name: "Shopping, change list" }));
  expect(screen.getByRole("button", { name: /^Shopping ?5 to buy · Usually Lidl/ }).getAttribute("aria-current")).toBe("true");
  fireEvent.click(screen.getByRole("button", { name: "New list" }));
  fireEvent.change(screen.getByLabelText("Name"), { target: { value: " IKEA " } });
  fireEvent.click(screen.getByRole("button", { name: "Make list" }));

  await screen.findByRole("button", { name: "Tick off Billy bookcase" });
  expect(post).toHaveBeenCalledWith("/api/shopping-lists", { name: "IKEA", shopId: null });
  expect(screen.queryByRole("dialog")).toBeNull();

  fireEvent.click(screen.getByRole("button", { name: "IKEA, change list" }));
  fireEvent.click(screen.getByRole("button", { name: /^Shopping ?5 to buy/ }));
  await screen.findByRole("button", { name: "Tick off Beer" });
  expect(screen.queryByRole("dialog")).toBeNull();
});
