import { act, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import {
  apiError,
  deferred,
  json,
  networkFailure,
  noContent,
  page,
  returnToTab,
  startFakeServer,
  unauthenticated,
  user,
} from "../../test/fakeServer";
import { renderApp } from "../../test/renderApp";

const PASSWORD = "  mat khau dai  ";

const emailInput = () => screen.findByLabelText("Email");
const passwordInput = () => screen.getByLabelText("Mật khẩu");
const loginButton = () => screen.getByRole("button", { name: "Đăng nhập" });
const registerButton = () =>
  screen.getByRole("button", { name: "Tạo tài khoản" });

type Actor = ReturnType<typeof renderApp>["actor"];

async function logIn(actor: Actor) {
  await actor.type(await emailInput(), "an@example.com");
  await actor.type(passwordInput(), PASSWORD);
  await actor.click(loginButton());
}

async function register(actor: Actor) {
  await actor.type(await screen.findByLabelText("Họ tên"), " An ");
  await actor.type(await emailInput(), "an@example.com");
  await actor.type(passwordInput(), PASSWORD);
  await actor.click(registerButton());
}

afterEach(() => {
  vi.useRealTimers();
});

describe("start-up", () => {
  it("shows login and register links to a guest", async () => {
    startFakeServer({ "GET /api/auth/me": unauthenticated });
    renderApp("/");

    expect(
      await screen.findByRole("link", { name: "Đăng nhập" }),
    ).toHaveAttribute("href", "/login");
    expect(screen.getByRole("link", { name: "Tạo tài khoản" })).toHaveAttribute(
      "href",
      "/register",
    );
  });

  it("shows the name and role of a logged-in user", async () => {
    startFakeServer({ "GET /api/auth/me": () => json(200, user("STAFF")) });
    renderApp("/");

    expect(
      await screen.findByRole("heading", { name: "Chào An" }),
    ).toBeInTheDocument();
    expect(screen.getByText("Nhân viên")).toBeInTheDocument();
    expect(
      screen.queryByRole("link", { name: "Tài khoản" }),
    ).not.toBeInTheDocument();
  });

  it.each([
    ["the network fails", networkFailure],
    [
      "the server fails",
      () => apiError(500, "INTERNAL_ERROR", "Có lỗi ở máy chủ."),
    ],
  ])(
    "offers a retry instead of the guest view when %s",
    async (_name, failure) => {
      const server = startFakeServer({ "GET /api/auth/me": failure });
      const { actor } = renderApp("/");

      expect(await screen.findByRole("alert")).toBeInTheDocument();
      expect(
        screen.queryByRole("link", { name: "Đăng nhập" }),
      ).not.toBeInTheDocument();

      server.on("GET /api/auth/me", () => json(200, user("CUSTOMER")));
      await actor.click(screen.getByRole("button", { name: "Thử lại" }));

      expect(
        await screen.findByRole("heading", { name: "Chào An" }),
      ).toBeInTheDocument();
    },
  );

  it.each(["/login", "/register"])(
    "sends a logged-in user from %s to the home page",
    async (path) => {
      startFakeServer({
        "GET /api/auth/me": () => json(200, user("CUSTOMER")),
      });
      const { currentPath } = renderApp(path);

      await waitFor(() => expect(currentPath()).toBe("/"));
    },
  );

  it("gives each page its own title", async () => {
    startFakeServer({ "GET /api/auth/me": unauthenticated });
    const { actor } = renderApp("/login");

    await waitFor(() => expect(document.title).toBe("Đăng nhập | Rạp phim"));
    await actor.click(screen.getByRole("link", { name: "Tạo tài khoản" }));
    await waitFor(() =>
      expect(document.title).toBe("Tạo tài khoản | Rạp phim"),
    );
  });

  it("says so when a page does not exist", async () => {
    startFakeServer({ "GET /api/auth/me": unauthenticated });
    renderApp("/khong-co");

    expect(
      await screen.findByRole("heading", { name: "Không tìm thấy trang" }),
    ).toBeInTheDocument();
  });
});

describe("login", () => {
  it("logs in with the password exactly as typed", async () => {
    const server = startFakeServer({
      "GET /api/auth/me": unauthenticated,
      "POST /api/auth/login": () => json(200, user("CUSTOMER")),
    });
    const { actor, currentPath } = renderApp("/login");

    await logIn(actor);

    expect(
      await screen.findByRole("heading", { name: "Chào An" }),
    ).toBeInTheDocument();
    expect(currentPath()).toBe("/");
    expect(server.to("POST /api/auth/login")[0]?.body).toEqual({
      email: "an@example.com",
      password: PASSWORD,
    });
  });

  it("brings a guest back to the page they asked for", async () => {
    startFakeServer({
      "GET /api/auth/me": unauthenticated,
      "POST /api/auth/login": () => json(200, user("ADMIN")),
      "GET /api/admin/users": () =>
        json(200, page([user("ADMIN")], { page: 1, totalPages: 2 })),
    });
    const { actor, currentPath } = renderApp("/admin/users?page=2");

    await waitFor(() => expect(currentPath()).toMatch(/^\/login\?/));
    expect(
      await screen.findByText("Hãy đăng nhập để mở trang này."),
    ).toBeInTheDocument();
    await logIn(actor);

    await waitFor(() => expect(currentPath()).toBe("/admin/users?page=2"));
  });

  it("keeps the page to come back to when the guest registers instead", async () => {
    startFakeServer({
      "GET /api/auth/me": unauthenticated,
      "POST /api/auth/register": () => json(201, user("CUSTOMER")),
    });
    const { actor, currentPath } = renderApp("/admin/users");

    await actor.click(
      await screen.findByRole("link", { name: "Tạo tài khoản" }),
    );
    await register(actor);

    await waitFor(() => expect(currentPath()).toBe("/admin/users"));
  });

  it("ignores a return address outside the app", async () => {
    startFakeServer({
      "GET /api/auth/me": unauthenticated,
      "POST /api/auth/login": () => json(200, user("CUSTOMER")),
    });
    const { actor, currentPath } = renderApp("/login?next=//evil.example/x");

    await logIn(actor);

    await waitFor(() => expect(currentPath()).toBe("/"));
  });

  it("shows a wrong password and keeps the input", async () => {
    startFakeServer({
      "GET /api/auth/me": unauthenticated,
      "POST /api/auth/login": () =>
        apiError(401, "BAD_CREDENTIALS", "Email hoặc mật khẩu không đúng."),
    });
    const { actor } = renderApp("/login");

    await logIn(actor);

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "Email hoặc mật khẩu không đúng.",
    );
    expect(await emailInput()).toHaveValue("an@example.com");
    expect(passwordInput()).toHaveValue(PASSWORD);
    expect(loginButton()).toBeEnabled();
  });

  it("tells a network failure apart from a wrong password", async () => {
    startFakeServer({
      "GET /api/auth/me": unauthenticated,
      "POST /api/auth/login": networkFailure,
    });
    const { actor } = renderApp("/login");

    await logIn(actor);

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "Không kết nối được với máy chủ",
    );
  });

  it("disables the button while the request is pending", async () => {
    const pending = deferred();
    const server = startFakeServer({
      "GET /api/auth/me": unauthenticated,
      "POST /api/auth/login": () => pending.response,
    });
    const { actor } = renderApp("/login");

    await logIn(actor);
    const button = await screen.findByRole("button", {
      name: "Đang đăng nhập…",
    });
    expect(button).toBeDisabled();
    await actor.type(passwordInput(), "{Enter}");
    expect(server.to("POST /api/auth/login")).toHaveLength(1);

    pending.release(json(200, user("CUSTOMER")));
    expect(
      await screen.findByRole("heading", { name: "Chào An" }),
    ).toBeInTheDocument();
  });

  it("asks for both fields before calling the server", async () => {
    const server = startFakeServer({ "GET /api/auth/me": unauthenticated });
    const { actor } = renderApp("/login");

    await emailInput();
    await actor.click(loginButton());

    expect(await emailInput()).toHaveAccessibleDescription(
      "Vui lòng nhập email.",
    );
    expect(passwordInput()).toHaveAccessibleDescription(
      "Vui lòng nhập mật khẩu.",
    );
    expect(await emailInput()).toHaveFocus();
    expect(server.to("POST /api/auth/login")).toHaveLength(0);
  });

  it("waits for the time in Retry-After after too many attempts", async () => {
    startFakeServer({
      "GET /api/auth/me": unauthenticated,
      "POST /api/auth/login": () =>
        apiError(429, "TOO_MANY_ATTEMPTS", "Bạn đã thử quá nhiều lần.", [], {
          "Retry-After": "840",
        }),
    });
    vi.useFakeTimers({ shouldAdvanceTime: true });
    const { actor } = renderApp("/login");

    await logIn(actor);

    expect(await screen.findByRole("alert")).toHaveTextContent("14 phút");
    expect(loginButton()).toBeDisabled();

    act(() => {
      vi.advanceTimersByTime(800_000);
    });
    expect(loginButton()).toBeDisabled();
    act(() => {
      vi.advanceTimersByTime(40_000);
    });
    expect(loginButton()).toBeEnabled();
    expect(screen.queryByRole("alert")).not.toBeInTheDocument();
  });

  it("lets another email try at once, because the limit is per email", async () => {
    startFakeServer({
      "GET /api/auth/me": unauthenticated,
      "POST /api/auth/login": () =>
        apiError(429, "TOO_MANY_ATTEMPTS", "Bạn đã thử quá nhiều lần.", [], {
          "Retry-After": "840",
        }),
    });
    const { actor } = renderApp("/login");
    await logIn(actor);
    await screen.findByRole("alert");

    await actor.type(await emailInput(), ".vn");

    expect(loginButton()).toBeEnabled();
  });

  it("can show the password", async () => {
    startFakeServer({ "GET /api/auth/me": unauthenticated });
    const { actor } = renderApp("/login");
    await emailInput();

    expect(passwordInput()).toHaveAttribute("type", "password");
    await actor.click(screen.getByRole("button", { name: "Hiện mật khẩu" }));
    expect(passwordInput()).toHaveAttribute("type", "text");
  });
});

describe("registration", () => {
  it("logs in after success and sends only name, email and password", async () => {
    const server = startFakeServer({
      "GET /api/auth/me": unauthenticated,
      "POST /api/auth/register": () => json(201, user("CUSTOMER")),
    });
    const { actor } = renderApp("/register");

    await register(actor);

    expect(
      await screen.findByRole("heading", { name: "Chào An" }),
    ).toBeInTheDocument();
    expect(screen.getByText("Khách hàng")).toBeInTheDocument();
    expect(server.to("POST /api/auth/register")[0]?.body).toEqual({
      name: "An",
      email: "an@example.com",
      password: PASSWORD,
    });
  });

  it("shows server errors beside their fields and keeps the input", async () => {
    startFakeServer({
      "GET /api/auth/me": unauthenticated,
      "POST /api/auth/register": () =>
        apiError(409, "EMAIL_TAKEN", "Email đã được dùng.", [
          { field: "email", message: "Email này đã có tài khoản." },
        ]),
    });
    const { actor } = renderApp("/register");

    await register(actor);

    await waitFor(async () =>
      expect(await emailInput()).toHaveAccessibleDescription(
        "Email này đã có tài khoản.",
      ),
    );
    expect(await emailInput()).toBeInvalid();
    expect(await emailInput()).toHaveFocus();
    expect(await emailInput()).toHaveValue("an@example.com");
    expect(screen.getByLabelText("Họ tên")).toHaveValue(" An ");
    expect(passwordInput()).toHaveValue(PASSWORD);
  });

  it("shows an error for a field the form does not have", async () => {
    startFakeServer({
      "GET /api/auth/me": unauthenticated,
      "POST /api/auth/register": () =>
        apiError(400, "VALIDATION_FAILED", "Dữ liệu chưa hợp lệ.", [
          { field: "phone", message: "Thiếu số điện thoại." },
        ]),
    });
    const { actor } = renderApp("/register");

    await register(actor);

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "Dữ liệu chưa hợp lệ.",
    );
  });

  it.each([
    ["an email with accents", { email: "tuyết@example.com" }, "Email"],
    ["an email without @", { email: "an.example.com" }, "Email"],
    ["a name without letters or digits", { name: "---" }, "Họ tên"],
  ])("refuses %s before calling the server", async (_name, change, label) => {
    const server = startFakeServer({ "GET /api/auth/me": unauthenticated });
    const { actor } = renderApp("/register");
    const input = { name: "Ánh", email: "an@example.com", ...change };
    await actor.type(await screen.findByLabelText("Họ tên"), input.name);
    await actor.type(await emailInput(), input.email);
    await actor.type(passwordInput(), PASSWORD);
    await actor.click(registerButton());

    expect(screen.getByLabelText(label)).toBeInvalid();
    expect(server.to("POST /api/auth/register")).toHaveLength(0);
  });

  it.each([
    ["11 characters", "x".repeat(11), true],
    ["12 characters", "x".repeat(12), false],
    ["128 characters", "x".repeat(128), false],
    ["129 characters", "x".repeat(129), true],
  ])("checks the password length: %s", async (_name, password, refused) => {
    const server = startFakeServer({
      "GET /api/auth/me": unauthenticated,
      "POST /api/auth/register": () => json(201, user("CUSTOMER")),
    });
    const { actor } = renderApp("/register");
    await actor.type(await screen.findByLabelText("Họ tên"), "An");
    await actor.type(await emailInput(), "an@example.com");
    await actor.click(passwordInput());
    await actor.paste(password);
    await actor.click(registerButton());

    if (refused) {
      expect(passwordInput()).toBeInvalid();
      expect(server.to("POST /api/auth/register")).toHaveLength(0);
    } else {
      expect(
        await screen.findByRole("heading", { name: "Chào An" }),
      ).toBeInTheDocument();
    }
  });
});

describe("busy or broken server", () => {
  const busy = () =>
    apiError(
      503,
      "SERVICE_BUSY",
      "Hệ thống đang bận, vui lòng thử lại sau giây lát.",
      [],
      { "Retry-After": "1" },
    );
  const htmlPage = () => new Response("<h1>Bad gateway</h1>", { status: 502 });

  it.each([
    ["is busy", busy, "Hệ thống đang bận, vui lòng thử lại sau giây lát."],
    ["answers with an HTML page", htmlPage, "Máy chủ đang gặp sự cố."],
  ])("keeps the input when the server %s", async (_name, answer, message) => {
    startFakeServer({
      "GET /api/auth/me": unauthenticated,
      "POST /api/auth/login": answer,
      "POST /api/auth/register": answer,
    });
    const { actor } = renderApp("/login");

    await logIn(actor);
    expect(await screen.findByRole("alert")).toHaveTextContent(message);
    expect(await emailInput()).toHaveValue("an@example.com");
    expect(passwordInput()).toHaveValue(PASSWORD);
    expect(loginButton()).toBeEnabled();

    await actor.click(screen.getByRole("link", { name: "Tạo tài khoản" }));
    await register(actor);
    expect(await screen.findByRole("alert")).toHaveTextContent(message);
    expect(passwordInput()).toHaveValue(PASSWORD);
    expect(registerButton()).toBeEnabled();
  });
});

describe("logout", () => {
  const logoutButton = () => screen.findByRole("button", { name: "Đăng xuất" });

  it("returns to the guest home page, also from a protected page", async () => {
    startFakeServer({
      "GET /api/auth/me": () => json(200, user("ADMIN")),
      "GET /api/admin/users": () => json(200, page([user("ADMIN")])),
      "POST /api/auth/logout": noContent,
    });
    const { actor, currentPath } = renderApp("/admin/users");

    await actor.click(await logoutButton());

    expect(
      await screen.findByRole("link", { name: "Đăng nhập" }),
    ).toBeInTheDocument();
    expect(currentPath()).toBe("/");
  });

  it("treats an already expired session as logged out", async () => {
    startFakeServer({
      "GET /api/auth/me": () => json(200, user("CUSTOMER")),
      "POST /api/auth/logout": unauthenticated,
    });
    const { actor } = renderApp("/");

    await actor.click(await logoutButton());

    expect(
      await screen.findByRole("link", { name: "Đăng nhập" }),
    ).toBeInTheDocument();
  });

  it("stays logged in and says so when logout fails", async () => {
    startFakeServer({
      "GET /api/auth/me": () => json(200, user("CUSTOMER")),
      "POST /api/auth/logout": networkFailure,
    });
    const { actor } = renderApp("/");

    await actor.click(await logoutButton());

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "Chưa đăng xuất được",
    );
    expect(
      screen.getByRole("heading", { name: "Chào An" }),
    ).toBeInTheDocument();
    expect(await logoutButton()).toBeEnabled();
  });
});

it("logs in again after logout without a reload, although the token was cleared", async () => {
  const clearToken = () => {
    document.cookie =
      "XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT; path=/";
  };
  const server = startFakeServer({
    "GET /api/auth/me": () => json(200, user("CUSTOMER")),
    "POST /api/auth/logout": () => {
      clearToken();
      return noContent();
    },
    "POST /api/auth/login": () => json(200, user("CUSTOMER")),
  });
  const { actor } = renderApp("/");

  await actor.click(await screen.findByRole("button", { name: "Đăng xuất" }));
  await actor.click(await screen.findByRole("link", { name: "Đăng nhập" }));
  await logIn(actor);

  expect(
    await screen.findByRole("heading", { name: "Chào An" }),
  ).toBeInTheDocument();
  expect(
    server.to("POST /api/auth/login")[0]?.headers.get("X-XSRF-TOKEN"),
  ).toBe("token-2");
});

describe("focus", () => {
  it("moves to the heading of the new page after navigation", async () => {
    startFakeServer({ "GET /api/auth/me": unauthenticated });
    const { actor } = renderApp("/login");

    await actor.click(
      await screen.findByRole("link", { name: "Tạo tài khoản" }),
    );

    expect(
      await screen.findByRole("heading", { name: "Tạo tài khoản" }),
    ).toHaveFocus();
  });

  it("skips the greeting of the user who has just logged out", async () => {
    startFakeServer({
      "GET /api/auth/me": () => json(200, user("CUSTOMER")),
      "POST /api/auth/logout": noContent,
    });
    const focused: string[] = [];
    const record = (event: FocusEvent) =>
      focused.push((event.target as HTMLElement).textContent);
    document.addEventListener("focusin", record);
    const { actor } = renderApp("/");

    await actor.click(await screen.findByRole("button", { name: "Đăng xuất" }));
    expect(
      await screen.findByRole("heading", { name: "Chào bạn" }),
    ).toHaveFocus();
    document.removeEventListener("focusin", record);

    expect(focused).not.toContain("Chào An");
  });
});

it("disables the logout button while the request is pending", async () => {
  const pending = deferred();
  startFakeServer({
    "GET /api/auth/me": () => json(200, user("CUSTOMER")),
    "POST /api/auth/logout": () => pending.response,
  });
  const { actor } = renderApp("/");

  await actor.click(await screen.findByRole("button", { name: "Đăng xuất" }));

  expect(
    await screen.findByRole("button", { name: "Đang đăng xuất…" }),
  ).toBeDisabled();
});

it("ignores the wait for an email that was changed while the request was pending", async () => {
  const pending = deferred();
  startFakeServer({
    "GET /api/auth/me": unauthenticated,
    "POST /api/auth/login": () => pending.response,
  });
  const { actor } = renderApp("/login");
  await logIn(actor);
  await actor.type(await emailInput(), ".vn");

  pending.release(
    apiError(429, "TOO_MANY_ATTEMPTS", "Bạn đã thử quá nhiều lần.", [], {
      "Retry-After": "840",
    }),
  );

  await waitFor(() => expect(loginButton()).toBeEnabled());
  expect(screen.queryByRole("alert")).not.toBeInTheDocument();
});

describe("answers that arrive after a new login", () => {
  const binh = user("CUSTOMER", {
    id: 2,
    name: "Bình",
    email: "binh@example.com",
  });
  const settle = () =>
    act(async () => {
      await new Promise((resolve) => setTimeout(resolve, 20));
    });

  async function switchToBinh(actor: Actor) {
    await actor.click(await screen.findByRole("button", { name: "Đăng xuất" }));
    await actor.click(await screen.findByRole("link", { name: "Đăng nhập" }));
    await logIn(actor);
    await screen.findByRole("heading", { name: "Chào Bình" });
  }

  it("ignores a 401 for a request of the earlier login", async () => {
    const list = deferred();
    startFakeServer({
      "GET /api/auth/me": () => json(200, user("ADMIN")),
      "GET /api/admin/users": () => list.response,
      "POST /api/auth/logout": noContent,
      "POST /api/auth/login": () => json(200, binh),
    });
    const { actor } = renderApp("/admin/users");
    await switchToBinh(actor);

    list.release(unauthenticated());
    await settle();

    expect(
      screen.getByRole("heading", { name: "Chào Bình" }),
    ).toBeInTheDocument();
  });

  it.each([
    ["the earlier user", () => json(200, user("CUSTOMER"))],
    ["nobody", unauthenticated],
  ])("ignores a late check that found %s", async (_name, answer) => {
    const late = deferred();
    const server = startFakeServer({
      "GET /api/auth/me": () => json(200, user("CUSTOMER")),
      "POST /api/auth/logout": noContent,
      "POST /api/auth/login": () => json(200, binh),
    });
    const { actor } = renderApp("/");
    await screen.findByRole("heading", { name: "Chào An" });
    server.on("GET /api/auth/me", () => late.response);
    returnToTab();
    expect(server.to("GET /api/auth/me")).toHaveLength(2);
    await switchToBinh(actor);

    late.release(answer());
    await settle();

    expect(
      screen.getByRole("heading", { name: "Chào Bình" }),
    ).toBeInTheDocument();
  });
});

describe("returning to the tab", () => {
  it("shows the user another tab logged in", async () => {
    const server = startFakeServer({
      "GET /api/auth/me": () => json(200, user("CUSTOMER")),
    });
    renderApp("/");
    await screen.findByRole("heading", { name: "Chào An" });

    server.on("GET /api/auth/me", () =>
      json(200, user("STAFF", { id: 2, name: "Bình" })),
    );
    returnToTab();

    expect(
      await screen.findByRole("heading", { name: "Chào Bình" }),
    ).toBeInTheDocument();
    expect(screen.getByText("Nhân viên")).toBeInTheDocument();
  });

  it("notices that another tab logged out", async () => {
    const server = startFakeServer({
      "GET /api/auth/me": () => json(200, user("CUSTOMER")),
    });
    renderApp("/");
    await screen.findByRole("heading", { name: "Chào An" });

    server.on("GET /api/auth/me", unauthenticated);
    returnToTab();

    expect(
      await screen.findByRole("link", { name: "Đăng nhập" }),
    ).toBeInTheDocument();
  });

  it("keeps the user when the check cannot reach the server", async () => {
    const server = startFakeServer({
      "GET /api/auth/me": () => json(200, user("CUSTOMER")),
    });
    renderApp("/");
    await screen.findByRole("heading", { name: "Chào An" });

    server.on("GET /api/auth/me", networkFailure);
    returnToTab();
    await waitFor(() => expect(server.to("GET /api/auth/me")).toHaveLength(2));
    await act(async () => {
      await new Promise((resolve) => setTimeout(resolve, 20));
    });

    expect(
      screen.getByRole("heading", { name: "Chào An" }),
    ).toBeInTheDocument();
  });
});
