import { afterEach, beforeEach, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen, waitFor } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { MemoryRouter } from "react-router";
import { api, ApiError } from "../api/client";
import type { Backups } from "../api/backups";
import { BackupsPage } from "./BackupsPage";

const night = { id: 1, madeAt: "2026-12-28T03:00:00Z", automatic: true, sizeBytes: 20_000_000, recipes: 126, meals: 40, photos: 1 };
const backups: Backups = { settings: { every: "daily", keep: 7 }, backups: [...Array(5)].map((_, i) => ({ ...night, id: i + 1 })) };
const me = { id: 1, email: "joe@example.com", displayName: "Joe", currentHouseholdId: 2, households: [] };

function show(data: Backups) {
  vi.spyOn(api, "get").mockImplementation(async (path: string) => (path === "/api/household/backups" ? data : { id: 1, name: "Home", members: [] }) as never);
  render(
    <QueryClientProvider client={new QueryClient()}>
      <MemoryRouter><BackupsPage /></MemoryRouter>
    </QueryClientProvider>,
  );
}

beforeEach(() => vi.spyOn(window, "confirm").mockReturnValue(false));
afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

it("asks before keeping fewer backups than there are", async () => {
  const put = vi.spyOn(api, "put").mockResolvedValue(backups);
  show(backups);
  const keep = await screen.findByLabelText("Keep");
  expect(screen.getAllByText("126 recipes, 1 photo, 19 MB")).toHaveLength(5);
  fireEvent.change(keep, { target: { value: "3" } });
  expect(window.confirm).toHaveBeenCalledWith("Keep only 3? This deletes the oldest 2 automatic backups.");
  expect(put).not.toHaveBeenCalled();
  fireEvent.change(keep, { target: { value: "14" } });
  await waitFor(() => expect(put).toHaveBeenCalledWith("/api/household/backups/settings", { every: "daily", keep: 14 }));
});

it("restores one after saying what will happen", async () => {
  const post = vi.spyOn(api, "post").mockResolvedValue(me);
  show({ ...backups, backups: [night] });
  fireEvent.click(await screen.findByRole("button", { name: /^Restore the backup from/ }));
  expect(post).not.toHaveBeenCalled();
  fireEvent.click(screen.getByRole("button", { name: "Restore as a new household" }));
  await waitFor(() => expect(post).toHaveBeenCalledWith("/api/household/backups/1/restore"));
});

it("says why a file couldn't be restored, and when the last backup failed", async () => {
  vi.spyOn(api, "upload").mockRejectedValue(new ApiError(400, "That isn't a Lekker backup"));
  show({ settings: { every: "daily", keep: 7 }, failedAt: "2026-12-28T03:00:00Z", backups: [] });
  expect((await screen.findByRole("alert")).textContent).toContain("didn't work");
  fireEvent.change(screen.getByLabelText("Backup file"), { target: { files: [new File(["x"], "holiday.zip")] } });
  await screen.findByText("That isn't a Lekker backup");
});
