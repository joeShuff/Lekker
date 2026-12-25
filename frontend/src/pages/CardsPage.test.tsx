import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter } from "react-router";
import { api } from "../api/client";
import type { LoyaltyCard } from "../api/types";
import { CardsPage } from "./CardsPage";

const clubcard: LoyaltyCard = { id: 1, name: "Clubcard", number: "634004123456789", format: "CODE_128", colour: "#00539F", shopId: 5, bars: ["1101"] };

beforeEach(() => {
  vi.spyOn(api, "get").mockImplementation(async (path: string) =>
    (path === "/api/loyalty-cards" ? [clubcard] : path === "/api/shops" ? [{ id: 5, name: "Tesco", trips: 0 }] : []) as never);
  render(
    <QueryClientProvider client={new QueryClient()}>
      <MemoryRouter><CardsPage /></MemoryRouter>
    </QueryClientProvider>,
  );
});
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

it("shows a card's barcode and number", async () => {
  fireEvent.click(await screen.findByText("Clubcard"));
  expect(screen.getByRole("img", { name: "Barcode for Clubcard" }).querySelector("path")?.getAttribute("d")).toBe("M0 0h2v1h-2zM3 0h1v1h-1z");
  expect(screen.getByText("6340 0412 3456 789")).toBeTruthy();
});

it("adds a card from a photo, named after its shop", async () => {
  vi.spyOn(api, "upload").mockResolvedValue({ number: "9826", format: "QR_CODE" });
  const post = vi.spyOn(api, "post").mockResolvedValue({ ...clubcard, id: 2 });
  await screen.findByText("Clubcard");
  fireEvent.click(screen.getByRole("button", { name: "Add a card" }));
  fireEvent.change(screen.getByLabelText("Photo of the card"), { target: { files: [new File(["x"], "card.png")] } });
  await waitFor(() => expect((screen.getByLabelText("Number") as HTMLInputElement).value).toBe("9826"));
  fireEvent.change(screen.getByLabelText(/^Shop/), { target: { value: "5" } });
  fireEvent.click(screen.getByRole("button", { name: "Save" }));
  await waitFor(() => expect(post).toHaveBeenCalledWith("/api/loyalty-cards", { name: "Tesco", number: "9826", format: "QR_CODE", colour: "#B8431B", shopId: 5, note: "" }));
  await waitFor(() => expect(screen.queryByRole("dialog")).toBeNull());
});
