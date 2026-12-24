import { afterEach, describe, expect, it, vi } from "vitest";
import {
  apiError,
  json,
  networkFailure,
  startFakeServer,
} from "../test/fakeServer";
import { apiGet, apiPost, ApiError, NetworkError } from "./api";

async function failureOf(promise: Promise<unknown>) {
  return promise.then(
    () => {
      throw new Error("expected a failure");
    },
    (error: unknown) => error,
  );
}

describe("CSRF", () => {
  it("fetches a token when the cookie is missing and sends it in the header", async () => {
    const server = startFakeServer({ "POST /api/x": () => json(200, {}) });

    await apiPost("/api/x", { a: 1 });

    expect(server.requests.map((r) => `${r.method} ${r.path}`)).toEqual([
      "GET /api/auth/csrf",
      "POST /api/x",
    ]);
    expect(server.requests[1]?.headers.get("X-XSRF-TOKEN")).toBe("token-1");
    expect(server.requests[1]?.body).toEqual({ a: 1 });
  });

  it("uses the decoded cookie without fetching a new token", async () => {
    document.cookie = "XSRF-TOKEN=a%3Db; path=/";
    const server = startFakeServer({ "POST /api/x": () => json(200, {}) });

    await apiPost("/api/x");

    expect(server.requests).toHaveLength(1);
    expect(server.requests[0]?.headers.get("X-XSRF-TOKEN")).toBe("a=b");
  });

  it("refreshes the token and repeats the request once after CSRF_INVALID", async () => {
    document.cookie = "XSRF-TOKEN=stale; path=/";
    const server = startFakeServer({
      "POST /api/x": (r) =>
        r.headers.get("X-XSRF-TOKEN") === "stale"
          ? apiError(403, "CSRF_INVALID", "Yêu cầu không hợp lệ.")
          : json(200, { ok: true }),
    });

    await expect(apiPost("/api/x")).resolves.toEqual({ ok: true });
    expect(server.to("POST /api/x")).toHaveLength(2);
  });

  it("gives up when the repeated request is refused too", async () => {
    const server = startFakeServer({
      "POST /api/x": () =>
        apiError(403, "CSRF_INVALID", "Yêu cầu không hợp lệ."),
    });

    expect(await failureOf(apiPost("/api/x"))).toMatchObject({
      code: "CSRF_INVALID",
    });
    expect(server.to("POST /api/x")).toHaveLength(2);
  });

  it("does not repeat other refusals", async () => {
    const server = startFakeServer({
      "POST /api/x": () => apiError(403, "FORBIDDEN", "Không có quyền."),
    });

    expect(await failureOf(apiPost("/api/x"))).toMatchObject({
      code: "FORBIDDEN",
    });
    expect(server.to("POST /api/x")).toHaveLength(1);
  });
});

describe("timeout", () => {
  afterEach(() => {
    vi.useRealTimers();
  });

  it("gives up on a silent server after 15 seconds", async () => {
    vi.useFakeTimers();
    // The native timeout does not follow fake timers.
    vi.spyOn(AbortSignal, "timeout").mockImplementation((delay) => {
      const controller = new AbortController();
      setTimeout(
        () => controller.abort(new DOMException("", "TimeoutError")),
        delay,
      );
      return controller.signal;
    });
    startFakeServer({ "GET /api/x": () => new Promise<Response>(() => {}) });
    const settled = vi.fn();
    void failureOf(apiGet("/api/x")).then(settled);

    await vi.advanceTimersByTimeAsync(14_999);
    expect(settled).not.toHaveBeenCalled();
    await vi.advanceTimersByTimeAsync(1);
    expect(settled).toHaveBeenCalledWith(expect.any(NetworkError));
  });
});

describe("failures", () => {
  it("keeps the code, message and field errors of the server", async () => {
    startFakeServer({
      "GET /api/x": () =>
        apiError(400, "VALIDATION_FAILED", "Dữ liệu chưa hợp lệ.", [
          { field: "email", message: "Email sai." },
        ]),
    });

    const error = await failureOf(apiGet("/api/x"));

    expect(error).toBeInstanceOf(ApiError);
    expect(error).toMatchObject({
      status: 400,
      code: "VALIDATION_FAILED",
      message: "Dữ liệu chưa hợp lệ.",
      fieldErrors: [{ field: "email", message: "Email sai." }],
    });
  });

  it("reads Retry-After in seconds", async () => {
    startFakeServer({
      "GET /api/x": () =>
        apiError(429, "TOO_MANY_ATTEMPTS", "Quá nhiều lần.", [], {
          "Retry-After": "840",
        }),
    });

    expect(await failureOf(apiGet("/api/x"))).toMatchObject({
      retryAfterSeconds: 840,
    });
  });

  it("reports an unreachable server as a network failure", async () => {
    startFakeServer({ "GET /api/x": networkFailure });

    expect(await failureOf(apiGet("/api/x"))).toBeInstanceOf(NetworkError);
  });

  it("reports a connection lost while reading the answer as a network failure", async () => {
    const broken = new ReadableStream({
      start(controller) {
        controller.error(new TypeError("terminated"));
      },
    });
    startFakeServer({
      "GET /api/x": () => new Response(broken, { status: 200 }),
    });

    expect(await failureOf(apiGet("/api/x"))).toBeInstanceOf(NetworkError);
  });

  it("reports an answer in an unknown format as a server failure", async () => {
    startFakeServer({
      "GET /api/x": () => new Response("<h1>Bad gateway</h1>", { status: 502 }),
    });

    expect(await failureOf(apiGet("/api/x"))).toMatchObject({
      status: 502,
      code: "UNKNOWN",
      fieldErrors: [],
    });
  });

  it("ignores field errors that are not a list", async () => {
    startFakeServer({
      "GET /api/x": () =>
        json(400, { code: "VALIDATION_FAILED", message: "Sai.", errors: null }),
      "GET /api/y": () =>
        json(400, { code: "VALIDATION_FAILED", message: "Sai.", errors: {} }),
    });

    expect(await failureOf(apiGet("/api/x"))).toMatchObject({
      message: "Sai.",
      fieldErrors: [],
    });
    expect(await failureOf(apiGet("/api/y"))).toMatchObject({
      message: "Sai.",
      fieldErrors: [],
    });
  });

  it("replaces a CSRF cookie it cannot decode", async () => {
    document.cookie = "XSRF-TOKEN=%E0%A4; path=/";
    const server = startFakeServer({ "POST /api/x": () => json(200, {}) });

    await apiPost("/api/x");

    expect(server.to("POST /api/x")[0]?.headers.get("X-XSRF-TOKEN")).toBe(
      "token-1",
    );
  });

  it("reports a success that is not JSON as a server failure", async () => {
    startFakeServer({
      "GET /api/x": () => new Response("<!doctype html>", { status: 200 }),
    });

    expect(await failureOf(apiGet("/api/x"))).toMatchObject({
      code: "UNKNOWN",
    });
  });
});
