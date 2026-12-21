import { onlineManager } from "@tanstack/react-query";

export class ApiError extends Error {
  constructor(public status: number, message: string) {
    super(message);
  }
}

/** Lekker couldn't be reached: no signal, or the server is restarting. */
export class OfflineError extends Error {
  constructor() {
    super("Can't reach Lekker. Check your connection and try again.");
  }
}

/** What a proxy answers when Lekker itself is down. */
const DOWN = [502, 503, 504];

/**
 * fetch, but telling the rest of the app when Lekker can't be reached. A phone often says it's online
 * when it isn't, so what counts is whether requests get through. Queries then wait instead of failing.
 */
export async function reach(path: string, init?: RequestInit): Promise<Response> {
  const res = await fetch(path, init).catch(() => null);
  if (!res || DOWN.includes(res.status)) {
    onlineManager.setOnline(false);
    throw new OfflineError();
  }
  return res;
}

/** The answer's JSON, or an ApiError with the server's message. */
export async function readResponse<T>(res: Response): Promise<T> {
  if (!res.ok) {
    let message = res.statusText;
    try {
      message = (await res.json()).error ?? message;
    } catch {
      /* not JSON */
    }
    throw new ApiError(res.status, message);
  }
  if (res.status === 204) return undefined as T;
  const text = await res.text();
  return (text ? JSON.parse(text) : undefined) as T;
}
