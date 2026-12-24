import { vi } from "vitest";
import type { Role, User } from "../shared/types";

export interface RecordedRequest {
  method: string;
  path: string;
  query: URLSearchParams;
  headers: Headers;
  body: unknown;
}

type Handler = (request: RecordedRequest) => Response | Promise<Response>;

export function json(
  status: number,
  body: unknown,
  headers: Record<string, string> = {},
) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json", ...headers },
  });
}

export function apiError(
  status: number,
  code: string,
  message: string,
  errors: { field: string; message: string }[] = [],
  headers: Record<string, string> = {},
) {
  return json(status, { code, message, errors }, headers);
}

export const noContent = () => new Response(null, { status: 204 });

export const unauthenticated = () =>
  apiError(401, "UNAUTHENTICATED", "Bạn chưa đăng nhập.");

export const networkFailure = () =>
  Promise.reject(new TypeError("Failed to fetch"));

export function user(role: Role, overrides: Partial<User> = {}): User {
  return {
    id: 1,
    name: "An",
    email: "an@example.com",
    role,
    createdAt: "2026-12-24T10:00:00Z",
    ...overrides,
  };
}

export function page(items: User[], overrides: Record<string, number> = {}) {
  return {
    items,
    page: 0,
    size: 20,
    totalItems: items.length,
    totalPages: 1,
    ...overrides,
  };
}

/**
 * Replaces `fetch` with handlers keyed by "METHOD /path". An unexpected call
 * fails like an unreachable network and stays visible in `requests`.
 */
export function startFakeServer(handlers: Record<string, Handler>) {
  const requests: RecordedRequest[] = [];
  let issuedTokens = 0;
  const all: Record<string, Handler> = {
    "GET /api/auth/csrf": () => {
      // Like the real service, which keeps a cookie that is already there.
      if (!/XSRF-TOKEN=[^;]/.test(document.cookie)) {
        issuedTokens += 1;
        document.cookie = `XSRF-TOKEN=token-${issuedTokens}; path=/`;
      }
      return noContent();
    },
    ...handlers,
  };

  vi.stubGlobal("fetch", async (input: string, init: RequestInit = {}) => {
    const url = new URL(input, "http://localhost");
    const request: RecordedRequest = {
      method: init.method ?? "GET",
      path: url.pathname,
      query: url.searchParams,
      headers: new Headers(init.headers),
      body: typeof init.body === "string" ? JSON.parse(init.body) : undefined,
    };
    requests.push(request);
    const handler = all[`${request.method} ${request.path}`];
    return Promise.race([
      handler ? handler(request) : networkFailure(),
      aborted(init.signal),
    ]);
  });

  return {
    requests,
    on(key: string, handler: Handler) {
      all[key] = handler;
    },
    to(key: string) {
      return requests.filter((r) => `${r.method} ${r.path}` === key);
    },
  };
}

function aborted(signal: AbortSignal | null | undefined) {
  return new Promise<never>((_resolve, reject) => {
    signal?.addEventListener("abort", () => reject(signal.reason as Error));
  });
}

/** Leaves the tab and comes back to it. */
export function returnToTab() {
  vi.spyOn(document, "visibilityState", "get").mockReturnValue("visible");
  document.dispatchEvent(new Event("visibilitychange"));
}

/** A response the test releases by hand, to observe the pending state. */
export function deferred() {
  let release!: (response: Response) => void;
  const response = new Promise<Response>((resolve) => {
    release = resolve;
  });
  return { response, release };
}
