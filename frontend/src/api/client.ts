import { reach, readResponse } from "./http";
import { canQueue, queueChange, withWaiting } from "./outbox";

export { ApiError, OfflineError } from "./http";

async function request<T>(method: string, path: string, body?: unknown): Promise<T> {
  // A delete can be sent as the app closes: keepalive lets it finish.
  const init: RequestInit = { method, credentials: "same-origin", headers: {}, keepalive: method === "DELETE" };
  if (body instanceof FormData) {
    init.body = body;
  } else if (body !== undefined) {
    (init.headers as Record<string, string>)["Content-Type"] = "application/json";
    init.body = JSON.stringify(body);
  }
  return readResponse<T>(await reach(path, init));
}

/** Everyday changes go through the outbox, so they work without signal. Anything else needs a connection. */
function write<T>(method: string, path: string, body?: unknown): Promise<T> {
  return canQueue(method, path) ? queueChange<T>(method, path, body) : request<T>(method, path, body);
}

export const api = {
  get: async <T>(path: string) => withWaiting(path, await request<T>("GET", path)),
  post: <T>(path: string, body?: unknown) => write<T>("POST", path, body ?? {}),
  put: <T>(path: string, body?: unknown) => write<T>("PUT", path, body ?? {}),
  patch: <T>(path: string, body?: unknown) => write<T>("PATCH", path, body ?? {}),
  delete: <T = void>(path: string) => write<T>("DELETE", path),
  upload: <T>(path: string, form: FormData) => request<T>("POST", path, form),
};
