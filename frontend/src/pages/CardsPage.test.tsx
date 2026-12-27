import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter } from "react-router";
import { api, ApiError } from "../api/client";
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

it("saves a colour that isn't one of the ready-made ones", async () => {
  const put = vi.spyOn(api, "put").mockResolvedValue(clubcard);
  fireEvent.click(await screen.findByText("Clubcard"));
  fireEvent.click(screen.getByRole("button", { name: /^Edit/ }));
  fireEvent.click(screen.getByRole("button", { name: "Pick another colour" }));
  const wheel = screen.getByRole("slider", { name: "Colour wheel" });
  wheel.setPointerCapture = vi.fn();
  vi.spyOn(wheel, "getBoundingClientRect").mockReturnValue(new DOMRect(0, 0, 200, 200));
  // Straight down from the middle is halfway round from red, and past the edge is as strong as it gets.
  fireEvent.pointerDown(wheel, { clientX: 100, clientY: 250 });
  expect(wheel.getAttribute("aria-valuetext")).toBe("#00FFFF");
  fireEvent.change(screen.getByLabelText("Brightness"), { target: { value: "0" } });
  fireEvent.change(screen.getByLabelText("Brightness"), { target: { value: "60" } });
  expect(screen.queryByRole("radio", { checked: true })).toBeNull();
  fireEvent.click(screen.getByRole("button", { name: "Save" }));
  await waitFor(() => expect(put).toHaveBeenCalledWith("/api/loyalty-cards/1", expect.objectContaining({ colour: "#009999" })));
});

it("scans with the camera until the same barcode is read twice, then turns the camera off", async () => {
  const stop = vi.fn();
  const stream = { getTracks: () => [{ stop }] };
  vi.stubGlobal("navigator", Object.assign(Object.create(navigator), { mediaDevices: { getUserMedia: vi.fn().mockResolvedValue(stream) } }));
  vi.spyOn(HTMLMediaElement.prototype, "play").mockResolvedValue();
  vi.spyOn(HTMLVideoElement.prototype, "videoWidth", "get").mockReturnValue(1920);
  vi.spyOn(HTMLVideoElement.prototype, "videoHeight", "get").mockReturnValue(1080);
  vi.spyOn(HTMLCanvasElement.prototype, "getContext").mockReturnValue(null);
  vi.spyOn(HTMLCanvasElement.prototype, "toBlob").mockImplementation((done) => done(new Blob(["x"])));
  const right = { number: "9826", format: "QR_CODE" };
  const upload = vi
    .spyOn(api, "upload")
    .mockRejectedValueOnce(new ApiError(400, "Couldn't find a barcode"))
    .mockResolvedValueOnce({ number: "1", format: "ITF" })
    .mockResolvedValue(right);

  await screen.findByText("Clubcard");
  fireEvent.click(screen.getByRole("button", { name: "Add a card" }));
  fireEvent.click(screen.getByRole("button", { name: "Use the camera" }));
  await waitFor(() => expect((screen.getByLabelText("Number") as HTMLInputElement).value).toBe("9826"), { timeout: 3000 });
  expect(upload).toHaveBeenCalledTimes(4);
  expect(screen.queryByLabelText("Camera")).toBeNull();
  // React runs an effect's clean-up a moment after the camera leaves the page.
  await waitFor(() => expect(stop).toHaveBeenCalled());
  vi.unstubAllGlobals();
});
