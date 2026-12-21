import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { QueryClient } from "@tanstack/react-query";
import type { ShoppingItem, ShoppingListDetail } from "./types";

/** A server that does what Lekker does: applies each change id once. */
function fakeServer() {
  const server = {
    up: true,
    /** Applies changes but the answers get lost on the way back. */
    loseAnswers: false,
    reply: null as Response | null,
    items: [] as { id: number; name: string; ticked: boolean }[],
    seen: new Map<string, string>(),
    log: [] as string[],
    headers: [] as Record<string, string>[],
  };
  const json = (body: unknown, status = 200) => new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
  const fetchFake = vi.fn(async (path: string, init: RequestInit = {}) => {
    if (!server.up) throw new TypeError("Failed to fetch");
    if (path === "/api/health") return json({ status: "ok" });
    const headers = init.headers as Record<string, string>;
    server.log.push(`${init.method} ${path}`);
    server.headers.push(headers);
    if (server.reply) return server.reply.clone();
    const id = headers["Idempotency-Key"];
    if (!server.seen.has(id)) {
      const [, itemId, action] = path.match(/shopping-items\/(\d+)\/(\w+)/) ?? [];
      let answer: unknown;
      if (action) {
        const item = server.items.find((i) => i.id === Number(itemId));
        if (!item) return json({ error: "Item not found" }, 404);
        item.ticked = action === "check";
        answer = item;
      } else {
        const body = JSON.parse(init.body as string);
        if (body.text === "bad") return json({ error: "Unknown unit" }, 400);
        answer = { id: 100 + server.items.length, name: body.text, tags: [], ticked: false };
        server.items.push(answer as (typeof server.items)[0]);
      }
      server.seen.set(id, JSON.stringify(answer));
    }
    if (server.loseAnswers) throw new TypeError("Failed to fetch");
    return json(JSON.parse(server.seen.get(id)!));
  });
  vi.stubGlobal("fetch", fetchFake);
  return server;
}

const KEY = ["shopping", "list", 1, "default"];
const milk = { id: 1, listId: 1, name: "Milk", priority: "normal", tags: [], createdAt: "" } as ShoppingItem;

/** Opens the app: fresh modules and an empty cache, but the same phone storage. */
async function openApp(cache?: QueryClient) {
  // The app that was open before is gone, and its timers with it.
  vi.clearAllTimers();
  vi.resetModules();
  const { onlineManager } = await import("@tanstack/react-query");
  (onlineManager as unknown as { listeners: Set<unknown> }).listeners.clear();
  onlineManager.setOnline(true);
  const outbox = await import("./outbox");
  const qc = cache ?? new QueryClient();
  if (!cache) {
    qc.setQueryData(["me"], { id: 1, currentHouseholdId: 1, households: [] });
    qc.setQueryData(KEY, { id: 1, name: "Shopping", learnedOrder: false, items: [milk], recent: [] } satisfies ShoppingListDetail);
  }
  outbox.startOutbox(qc);
  const list = () => qc.getQueryData<ShoppingListDetail>(KEY)!;
  const waiting = () => JSON.parse(localStorage.getItem("lekker.outbox") ?? "{}");
  return { ...outbox, qc, onlineManager, list, waiting };
}

describe("outbox", () => {
  let server: ReturnType<typeof fakeServer>;
  beforeEach(() => {
    vi.useFakeTimers({ toFake: ["setTimeout", "clearTimeout", "Date"] });
    localStorage.clear();
    server = fakeServer();
    server.items = [{ id: 1, name: "Milk", ticked: false }];
  });
  afterEach(() => {
    vi.useRealTimers();
    vi.unstubAllGlobals();
  });

  const add = (text: string) => ["POST", "/api/shopping-lists/1/items", { text }] as const;

  it("sends a change and gives back the server's answer", async () => {
    const app = await openApp();
    expect(await app.queueChange<ShoppingItem>(...add("eggs"))).toMatchObject({ id: 101 });
    expect(app.list().items.map((i) => i.id)).toEqual([1, 101]);
    expect(app.waiting().waiting).toEqual([]);
  });

  it("keeps changes through a restart and sends them in order, with real ids", async () => {
    server.up = false;
    let app = await openApp();
    const eggs = await app.queueChange<ShoppingItem>(...add("eggs"));
    await app.queueChange("POST", `/api/shopping-items/${eggs.id}/check`, {});
    await app.queueChange("POST", "/api/shopping-items/1/check", {});
    expect(app.list().items).toEqual([]);

    // The cache on the phone was saved before any of that, so the changes go back on top of it.
    app = await openApp();
    expect(app.list().recent.map((i) => i.name)).toEqual(["Milk", "eggs"]);
    server.up = true;
    await vi.advanceTimersByTimeAsync(4_000);
    expect(server.log).toEqual(["POST /api/shopping-lists/1/items", "POST /api/shopping-items/101/check", "POST /api/shopping-items/1/check"]);
    expect(server.items).toMatchObject([{ id: 1, ticked: true }, { id: 101, ticked: true }]);
    expect(app.waiting().waiting).toEqual([]);
    // Someone still looking at the temporary row can go on using it.
    await app.queueChange("POST", `/api/shopping-items/${eggs.id}/uncheck`, {});
    expect(server.log.at(-1)).toBe("POST /api/shopping-items/101/uncheck");
  });

  it("doesn't show a change twice when the saved cache already has it", async () => {
    server.up = false;
    const first = await openApp();
    first.qc.setQueryData(["stock", "items"], [{ id: 5, name: "Curry", quantity: 3 }]);
    await first.queueChange("POST", "/api/stock/5/use", { quantity: 1 });
    const again = await openApp(first.qc);
    expect(again.qc.getQueryData(["stock", "items"])).toMatchObject([{ quantity: 2 }]);
  });

  it("applies a change once when the answer got lost", async () => {
    const app = await openApp();
    server.loseAnswers = true;
    await app.queueChange(...add("eggs"));
    server.loseAnswers = false;
    await vi.advanceTimersByTimeAsync(4_000);
    expect(server.log).toHaveLength(2);
    expect(server.items.map((i) => i.name)).toEqual(["Milk", "eggs"]);
  });

  it("says how long ago a late change was made", async () => {
    server.up = false;
    const app = await openApp();
    await app.queueChange("POST", "/api/shopping-items/1/check", {});
    server.up = true;
    await vi.advanceTimersByTimeAsync(3_000);
    expect(Number(server.headers[0]["Lekker-Change-Age"])).toBeGreaterThanOrEqual(3_000);
  });

  it("puts waiting changes on top of fresh data", async () => {
    server.up = false;
    const app = await openApp();
    await app.queueChange("POST", "/api/shopping-items/1/check", {});
    const fresh = { ...app.list(), items: [milk, { ...milk, id: 2, name: "Eggs" }], recent: [] };
    expect(app.withWaiting("/api/shopping-lists/1", fresh).items.map((i) => i.name)).toEqual(["Eggs"]);
  });

  it("rejects a change that's turned down straight away, and reports one turned down later", async () => {
    const app = await openApp();
    await expect(app.queueChange(...add("bad"))).rejects.toThrow("Unknown unit");
    expect(app.waiting()).toMatchObject({ waiting: [], failed: [] });

    server.up = false;
    const bad = await app.queueChange<ShoppingItem>(...add("bad"));
    await app.queueChange("POST", `/api/shopping-items/${bad.id}/check`, {});
    await app.queueChange(...add("eggs"));
    server.up = true;
    await vi.advanceTimersByTimeAsync(4_000);
    // The tick on it goes too, but the eggs still get through.
    expect(app.waiting()).toMatchObject({ waiting: [], failed: [{ label: "Add bad", reason: "Unknown unit" }] });
    expect(server.items.map((i) => i.name)).toEqual(["Milk", "eggs"]);
  });

  it("quietly drops a change to something someone else deleted", async () => {
    server.up = false;
    const app = await openApp();
    await app.queueChange("POST", "/api/shopping-items/1/check", {});
    server.items = [];
    server.up = true;
    await vi.advanceTimersByTimeAsync(4_000);
    expect(app.waiting()).toMatchObject({ waiting: [], failed: [] });
  });

  it.each([
    ["a wifi login page", new Response("<html>", { status: 200, headers: { "Content-Type": "text/html" } })],
    ["a proxy's own 404", new Response("404 page not found", { status: 404, headers: { "Content-Type": "text/plain" } })],
    ["a proxy with no server behind it", new Response("Bad gateway", { status: 502 })],
    ["being signed out", new Response('{"error":"Not signed in"}', { status: 401, headers: { "Content-Type": "application/json" } })],
    ["another household", new Response('{"error":"That was for another household"}', { status: 412, headers: { "Content-Type": "application/json" } })],
  ])("keeps the change when it meets %s", async (_name, reply) => {
    const app = await openApp();
    server.reply = reply;
    await app.queueChange("POST", "/api/shopping-items/1/check", {});
    expect(app.waiting().waiting).toHaveLength(1);
    server.reply = null;
    app.onlineManager.setOnline(true);
    await app.flush();
    await vi.advanceTimersByTimeAsync(100);
    expect(server.items[0].ticked).toBe(true);
  });

  it("gives up on a change the server keeps choking on, and sends the rest", async () => {
    server.up = false;
    const app = await openApp();
    await app.queueChange("POST", "/api/shopping-items/1/check", {});
    server.up = true;
    server.reply = new Response('{"error":"Something went wrong"}', { status: 500, headers: { "Content-Type": "application/json" } });
    await vi.advanceTimersByTimeAsync(60_000);
    expect(server.log).toEqual(Array(3).fill("POST /api/shopping-items/1/check"));
    expect(app.waiting()).toMatchObject({ waiting: [], failed: [{ label: "Tick off Milk" }] });
  });

  it("doesn't keep the screen waiting on a bad connection", async () => {
    const app = await openApp();
    vi.mocked(fetch).mockImplementationOnce(() => new Promise(() => {}));
    const answer = app.queueChange<ShoppingItem>(...add("eggs"));
    await vi.advanceTimersByTimeAsync(4_000);
    expect((await answer).name).toBe("eggs");
    expect(app.waiting().waiting).toHaveLength(1);
  });

  it("keeps another user's changes for them", async () => {
    server.up = false;
    const app = await openApp();
    await app.queueChange("POST", "/api/shopping-items/1/check", {});
    app.qc.setQueryData(["me"], { id: 2, currentHouseholdId: 1, households: [] });
    server.up = true;
    await vi.advanceTimersByTimeAsync(4_000);
    expect(server.log).toEqual([]);
    app.qc.setQueryData(["me"], { id: 1, currentHouseholdId: 1, households: [] });
    await app.flush();
    expect(server.items[0].ticked).toBe(true);
  });
});
