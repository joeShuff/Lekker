import { afterEach, describe, expect, it, vi } from "vitest";
import { cleanup, fireEvent, render, screen } from "@testing-library/react";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { Link, MemoryRouter, Route, Routes } from "react-router";
import { api } from "../api/client";
import { ErrorBoundary } from "../components/ErrorBoundary";
import { Layout } from "../components/Layout";
import { ImportRunPage } from "./ImportRunPage";

// As the server sends it: fields without a value are left out.
const item = (name: string, extra = {}) => ({ name, outcome: "create", applied: false, chosen: false, ...extra });
const run = (sections: object[]) => ({
  id: 4, provider: "bring", providerName: "Bring!", action: "account", actionName: "Lists and history",
  status: "previewed", preview: true, startedAt: "2026-12-24T22:08:34Z", report: { sections, warnings: [] },
});

function show(sections: object[]) {
  vi.spyOn(api, "get").mockImplementation(async (path: string) => (path === "/api/import/runs/4" ? run(sections) : path === "/api/me" ? { households: [] } : []) as never);
  render(
    <QueryClientProvider client={new QueryClient()}>
      <MemoryRouter initialEntries={["/import/runs/4"]}>
        <Routes>
          <Route element={<Layout />}>
            <Route path="/import/runs/:id" element={<ImportRunPage />} />
            <Route path="*" element={<p>Another page</p>} />
          </Route>
        </Routes>
      </MemoryRouter>
    </QueryClientProvider>,
  );
}

afterEach(() => {
  cleanup();
  vi.restoreAllMocks();
});

describe("an import's preview", () => {
  it("shows shopping lists and shopping history", async () => {
    show([
      { kind: "items", applied: false, items: [item("Milk", { reason: "Goes on Shopping" }), item("Peas", { outcome: "link", lekkerId: 84 })] },
      { kind: "purchases", applied: false, items: [item("Tomatoes", { date: "2026-12-20" })] },
    ]);
    expect(await screen.findByRole("button", { name: "Import shopping lists" })).toBeTruthy();
    expect(screen.getByRole("button", { name: "Import shopping history" })).toBeTruthy();
    expect(screen.getByText("Milk")).toBeTruthy();
  });

  it("still shows a kind it doesn't know, from a newer server", async () => {
    show([{ kind: "vouchers", applied: false, items: [item("Half price cheese")] }]);
    expect(await screen.findByRole("heading", { name: "Other" })).toBeTruthy();
    expect(screen.getByText("Half price cheese")).toBeTruthy();
  });
});

describe("a page that crashes", () => {
  it("shows a message instead of a blank screen, until another page is opened", async () => {
    vi.spyOn(console, "error").mockImplementation(() => {});
    const Broken = () => { throw new Error("Broken"); };
    render(
      <MemoryRouter initialEntries={["/broken"]}>
        <Link to="/fine">Leave</Link>
        <Routes>
          <Route path="/broken" element={<ErrorBoundary resetKey="/broken"><Broken /></ErrorBoundary>} />
          <Route path="/fine" element={<ErrorBoundary resetKey="/fine"><p>Another page</p></ErrorBoundary>} />
        </Routes>
      </MemoryRouter>,
    );
    expect(screen.getByRole("button", { name: "Reload" })).toBeTruthy();
    fireEvent.click(screen.getByText("Leave"));
    expect(screen.getByText("Another page")).toBeTruthy();
  });

  it("keeps the menu, so the user can go elsewhere", async () => {
    vi.spyOn(console, "error").mockImplementation(() => {});
    show([{ kind: "items" }]); // no items: the page can't be drawn
    expect(await screen.findByText("This page couldn't be shown")).toBeTruthy();
    fireEvent.click(screen.getAllByText("Shopping")[0]);
    expect(await screen.findByText("Another page")).toBeTruthy();
  });
});
