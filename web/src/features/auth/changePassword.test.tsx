import { act, screen, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import {
  apiError,
  deferred,
  json,
  networkFailure,
  noContent,
  returnToTab,
  startFakeServer,
  unauthenticated,
  user,
} from "../../test/fakeServer";
import { renderApp } from "../../test/renderApp";

const PATH = "/account/password";
const LOGIN_PATH = "/login?next=%2Faccount%2Fpassword";
const CHANGE = "POST /api/auth/password";
const ME = "GET /api/auth/me";
const CURRENT = "  mat khau cu  ";
const NEW = "  mat khau moi  ";
const SUCCESS = "Đã đổi mật khẩu. Các thiết bị khác đã được đăng xuất.";

const currentInput = () => screen.findByLabelText("Mật khẩu hiện tại");
const newInput = () => screen.getByLabelText("Mật khẩu mới");
const submitButton = () => screen.getByRole("button", { name: "Đổi mật khẩu" });
const headerLink = () => screen.findByRole("link", { name: "Đổi mật khẩu" });
const loggedIn = () => json(200, user("CUSTOMER"));

type Actor = ReturnType<typeof renderApp>["actor"];

async function changePassword(actor: Actor, current = CURRENT, next = NEW) {
  await actor.type(await currentInput(), current);
  await actor.type(newInput(), next);
  await actor.click(submitButton());
}

const settle = () =>
  act(async () => {
    await new Promise((resolve) => setTimeout(resolve, 20));
  });

afterEach(() => {
  vi.useRealTimers();
});

describe("way to the page", () => {
  it.each(["CUSTOMER", "STAFF", "ADMIN"] as const)(
    "is a link in the header for the role %s",
    async (role) => {
      startFakeServer({ [ME]: () => json(200, user(role)) });
      const { actor, currentPath } = renderApp("/");

      await actor.click(await headerLink());

      expect(currentPath()).toBe(PATH);
      expect(
        screen.getByRole("heading", { name: "Đổi mật khẩu" }),
      ).toHaveFocus();
      expect(document.title).toBe("Đổi mật khẩu | Rạp phim");
    },
  );

  it("is not shown to a guest", async () => {
    startFakeServer({ [ME]: unauthenticated });
    renderApp("/");

    await screen.findByRole("heading", { name: "Chào bạn" });
    expect(
      screen.queryByRole("link", { name: "Đổi mật khẩu" }),
    ).not.toBeInTheDocument();
  });

  it("leads a guest to the login page", async () => {
    startFakeServer({ [ME]: unauthenticated });
    const { currentPath } = renderApp(PATH);

    await waitFor(() => expect(currentPath()).toBe(LOGIN_PATH));
  });
});

describe("success", () => {
  it("sends both passwords exactly as typed and replaces the form by a message", async () => {
    const server = startFakeServer({ [ME]: loggedIn, [CHANGE]: noContent });
    const { actor, currentPath } = renderApp(PATH);

    await changePassword(actor);

    const message = await screen.findByText(SUCCESS);
    expect(message).toHaveRole("status");
    expect(message).toHaveFocus();
    expect(server.to(CHANGE).map((request) => request.body)).toEqual([
      { currentPassword: CURRENT, newPassword: NEW },
    ]);
    expect(screen.queryByLabelText("Mật khẩu mới")).not.toBeInTheDocument();
    expect(currentPath()).toBe(PATH);

    await actor.click(screen.getByRole("link", { name: "Về trang chủ" }));
    expect(
      await screen.findByRole("heading", { name: "Chào An" }),
    ).toBeInTheDocument();
  });

  it.each([
    ["finds the same user", loggedIn],
    ["fails", networkFailure],
  ])(
    "keeps the message when the check afterwards %s",
    async (_name, answer) => {
      const server = startFakeServer({ [ME]: loggedIn, [CHANGE]: noContent });
      const { actor } = renderApp(PATH);
      await currentInput();
      server.on(ME, answer);

      await changePassword(actor);
      await waitFor(() => expect(server.to(ME)).toHaveLength(2));
      await settle();

      expect(screen.getByText(SUCCESS)).toHaveFocus();
    },
  );

  it("offers an empty form again through the link in the header", async () => {
    startFakeServer({ [ME]: loggedIn, [CHANGE]: noContent });
    const { actor } = renderApp(PATH);
    await changePassword(actor);
    await screen.findByText(SUCCESS);

    await actor.click(await headerLink());

    expect(await currentInput()).toHaveValue("");
    expect(newInput()).toHaveValue("");
    expect(screen.queryByText(SUCCESS)).not.toBeInTheDocument();
  });

  it("leaves the user alone who went to another page in the meantime", async () => {
    const pending = deferred();
    const server = startFakeServer({
      [ME]: loggedIn,
      [CHANGE]: () => pending.response,
    });
    const { actor, currentPath } = renderApp(PATH);
    await changePassword(actor);
    await actor.click(screen.getByRole("link", { name: "Rạp phim" }));

    pending.release(noContent());
    await waitFor(() => expect(server.to(ME)).toHaveLength(2));
    await settle();

    expect(screen.getByRole("heading", { name: "Chào An" })).toHaveFocus();
    expect(currentPath()).toBe("/");
  });
});

describe("form", () => {
  it("tells password managers which account it is about", async () => {
    startFakeServer({ [ME]: loggedIn });
    renderApp(PATH);

    expect(await currentInput()).toHaveAttribute(
      "autocomplete",
      "current-password",
    );
    expect(newInput()).toHaveAttribute("autocomplete", "new-password");
    expect(newInput()).toHaveAccessibleDescription("Từ 12 đến 128 ký tự.");
    const username = document.querySelector('[autocomplete="username"]');
    expect(username).toHaveValue("an@example.com");
    expect(username).toHaveAttribute("readonly");
    expect(username).not.toBeVisible();
  });

  it("asks for both passwords before calling the server", async () => {
    const server = startFakeServer({ [ME]: loggedIn });
    const { actor } = renderApp(PATH);

    await currentInput();
    await actor.click(submitButton());

    expect(await currentInput()).toHaveAccessibleDescription(
      "Vui lòng nhập mật khẩu hiện tại.",
    );
    expect(await currentInput()).toHaveFocus();
    expect(newInput()).toHaveAccessibleDescription("Vui lòng nhập mật khẩu.");
    expect(server.to(CHANGE)).toHaveLength(0);
  });

  it.each([
    ["11 characters", "x".repeat(11), "Mật khẩu phải có từ 12 đến 128 ký tự."],
    [
      "129 characters",
      "x".repeat(129),
      "Mật khẩu phải có từ 12 đến 128 ký tự.",
    ],
    [
      "the current password",
      CURRENT,
      "Mật khẩu mới phải khác mật khẩu hiện tại.",
    ],
  ])(
    "refuses %s as the new password before calling the server",
    async (_name, password, message) => {
      const server = startFakeServer({ [ME]: loggedIn });
      const { actor } = renderApp(PATH);

      await actor.type(await currentInput(), CURRENT);
      await actor.click(newInput());
      await actor.paste(password);
      await actor.click(submitButton());

      expect(newInput()).toHaveAccessibleDescription(message);
      expect(newInput()).toHaveFocus();
      expect(await currentInput()).toBeValid();
      expect(server.to(CHANGE)).toHaveLength(0);
    },
  );

  it.each([
    {
      code: "WRONG_PASSWORD",
      field: "currentPassword",
      label: "Mật khẩu hiện tại",
      message: "Mật khẩu hiện tại không đúng.",
    },
    {
      code: "VALIDATION_FAILED",
      field: "newPassword",
      label: "Mật khẩu mới",
      message: "Mật khẩu có ký tự không hợp lệ.",
    },
  ])(
    "shows $code at its field and keeps the input",
    async ({ code, field, label, message }) => {
      startFakeServer({
        [ME]: loggedIn,
        [CHANGE]: () =>
          apiError(400, code, "Dữ liệu chưa hợp lệ.", [{ field, message }]),
      });
      const { actor, currentPath } = renderApp(PATH);

      await changePassword(actor);

      const input = screen.getByLabelText(label);
      await waitFor(() => expect(input).toHaveAccessibleDescription(message));
      expect(input).toBeInvalid();
      expect(input).toHaveFocus();
      expect(await currentInput()).toHaveValue(CURRENT);
      expect(newInput()).toHaveValue(NEW);
      expect(submitButton()).toBeEnabled();
      expect(currentPath()).toBe(PATH);
    },
  );

  it("waits for the time in Retry-After after too many attempts", async () => {
    startFakeServer({
      [ME]: loggedIn,
      [CHANGE]: () =>
        apiError(429, "TOO_MANY_ATTEMPTS", "Bạn đã thử quá nhiều lần.", [], {
          "Retry-After": "840",
        }),
    });
    vi.useFakeTimers({ shouldAdvanceTime: true });
    const { actor } = renderApp(PATH);

    await changePassword(actor);

    expect(await screen.findByRole("alert")).toHaveTextContent("14 phút");
    expect(submitButton()).toBeDisabled();
    act(() => {
      vi.advanceTimersByTime(840_000);
    });
    expect(submitButton()).toBeEnabled();
  });

  it("allows another try after a network failure", async () => {
    const server = startFakeServer({
      [ME]: loggedIn,
      [CHANGE]: networkFailure,
    });
    const { actor } = renderApp(PATH);

    await changePassword(actor);
    expect(await screen.findByRole("alert")).toHaveTextContent(
      "Không kết nối được với máy chủ",
    );
    expect(await currentInput()).toHaveValue(CURRENT);

    server.on(CHANGE, noContent);
    await actor.click(submitButton());
    expect(await screen.findByText(SUCCESS)).toBeInTheDocument();
  });

  it("disables the button while the request is pending", async () => {
    const pending = deferred();
    const server = startFakeServer({
      [ME]: loggedIn,
      [CHANGE]: () => pending.response,
    });
    const { actor } = renderApp(PATH);

    await changePassword(actor);
    expect(
      await screen.findByRole("button", { name: "Đang đổi mật khẩu…" }),
    ).toBeDisabled();
    await actor.type(newInput(), "{Enter}");
    expect(server.to(CHANGE)).toHaveLength(1);

    pending.release(noContent());
    expect(await screen.findByText(SUCCESS)).toBeInTheDocument();
  });
});

describe("session", () => {
  it("opens the login page when the session has ended, and comes back", async () => {
    startFakeServer({
      [ME]: loggedIn,
      [CHANGE]: unauthenticated,
      "POST /api/auth/login": loggedIn,
    });
    const { actor, currentPath } = renderApp(PATH);

    await changePassword(actor);

    await waitFor(() => expect(currentPath()).toBe(LOGIN_PATH));
    expect(
      await screen.findByText("Phiên đăng nhập đã hết hạn. Hãy đăng nhập lại."),
    ).toBeInTheDocument();

    await actor.type(screen.getByLabelText("Email"), "an@example.com");
    await actor.type(screen.getByLabelText("Mật khẩu"), CURRENT);
    await actor.click(screen.getByRole("button", { name: "Đăng nhập" }));
    await waitFor(() => expect(currentPath()).toBe(PATH));
    expect(await currentInput()).toHaveValue("");
  });

  it("ignores a 401 for a check that was asked before the change", async () => {
    const late = deferred();
    const server = startFakeServer({ [ME]: loggedIn, [CHANGE]: noContent });
    const { actor } = renderApp(PATH);
    await currentInput();
    server.on(ME, () => late.response);
    returnToTab();
    expect(server.to(ME)).toHaveLength(2);
    server.on(ME, loggedIn);
    await changePassword(actor);
    await screen.findByText(SUCCESS);

    late.release(unauthenticated());
    await settle();

    expect(screen.getByText(SUCCESS)).toBeInTheDocument();
  });

  it("ignores a 401 for a check that overtakes the answer to the change", async () => {
    const late = deferred();
    const pending = deferred();
    const server = startFakeServer({
      [ME]: loggedIn,
      [CHANGE]: () => pending.response,
    });
    const { actor } = renderApp(PATH);
    await currentInput();
    server.on(ME, () => late.response);
    returnToTab();
    server.on(ME, loggedIn);
    await changePassword(actor);

    late.release(unauthenticated());
    await settle();
    pending.release(noContent());

    expect(await screen.findByText(SUCCESS)).toBeInTheDocument();
  });

  it.each(["before", "after"])(
    "ignores a 401 for an older request that arrives %s the answer to the change",
    async (order) => {
      const list = deferred();
      const pending = deferred();
      startFakeServer({
        [ME]: () => json(200, user("ADMIN")),
        "GET /api/admin/users": () => list.response,
        [CHANGE]: () => pending.response,
      });
      const { actor } = renderApp("/admin/users");
      await actor.click(await headerLink());
      await changePassword(actor);

      if (order === "after") {
        pending.release(noContent());
        await screen.findByText(SUCCESS);
      }
      list.release(unauthenticated());
      await settle();
      pending.release(noContent());

      expect(await screen.findByText(SUCCESS)).toBeInTheDocument();
    },
  );

  it("still notices later that the session has ended", async () => {
    const server = startFakeServer({
      [ME]: loggedIn,
      [CHANGE]: () =>
        apiError(400, "WRONG_PASSWORD", "Mật khẩu hiện tại không đúng."),
    });
    const { actor, currentPath } = renderApp(PATH);
    await changePassword(actor);
    await screen.findByRole("alert");

    server.on(ME, unauthenticated);
    returnToTab();

    await waitFor(() => expect(currentPath()).toBe(LOGIN_PATH));
  });
});

describe("logout during a change", () => {
  const LOGOUT = "POST /api/auth/logout";
  const logoutButton = () => screen.getByRole("button", { name: "Đăng xuất" });

  function recordPaths({ router }: ReturnType<typeof renderApp>) {
    const paths: string[] = [];
    router.subscribe(({ location }) => paths.push(location.pathname));
    return paths;
  }

  async function expectGuestHome() {
    expect(
      await screen.findByRole("heading", { name: "Chào bạn" }),
    ).toBeInTheDocument();
    expect(
      screen.queryByRole("button", { name: "Đăng xuất" }),
    ).not.toBeInTheDocument();
  }

  it.each([
    ["204", noContent],
    ["401", unauthenticated],
  ])(
    "waits for the change and stays logged out when logout answers %s",
    async (_name, answer) => {
      const change = deferred();
      const lateCheck = deferred();
      const server = startFakeServer({
        [ME]: loggedIn,
        [CHANGE]: () => change.response,
        [LOGOUT]: answer,
      });
      const { actor, currentPath } = renderApp(PATH);
      await changePassword(actor);
      server.on(ME, () => lateCheck.response);

      await actor.click(logoutButton());
      expect(
        screen.getByRole("button", { name: "Đang đăng xuất…" }),
      ).toBeDisabled();
      await settle();
      expect(server.to(LOGOUT)).toHaveLength(0);

      change.release(noContent());
      await expectGuestHome();
      expect(server.to(LOGOUT)).toHaveLength(1);
      lateCheck.release(loggedIn());
      await settle();

      await expectGuestHome();
      expect(currentPath()).toBe("/");
    },
  );

  it.each([
    ["finds no session", unauthenticated],
    ["gets no answer", networkFailure],
    [
      "is refused",
      () => apiError(400, "WRONG_PASSWORD", "Mật khẩu hiện tại không đúng."),
    ],
  ])(
    "goes straight to the home page when the change %s",
    async (_name, answer) => {
      const change = deferred();
      const logout = deferred();
      const server = startFakeServer({
        [ME]: loggedIn,
        [CHANGE]: () => change.response.then(answer),
        [LOGOUT]: () => logout.response,
      });
      const app = renderApp(PATH);
      await changePassword(app.actor);
      const paths = recordPaths(app);
      await app.actor.click(logoutButton());
      await settle();
      expect(server.to(LOGOUT)).toHaveLength(0);

      change.release(noContent());
      await settle();
      expect(server.to(LOGOUT)).toHaveLength(1);
      logout.release(unauthenticated());
      await expectGuestHome();

      expect(paths).not.toContain("/login");
    },
  );

  it("does not pass the login page when a check notices the end first", async () => {
    const logout = deferred();
    const server = startFakeServer({
      [ME]: loggedIn,
      [LOGOUT]: () => logout.response,
    });
    const app = renderApp(PATH);
    await currentInput();
    const paths = recordPaths(app);
    await app.actor.click(logoutButton());
    server.on(ME, unauthenticated);
    returnToTab();
    await settle();

    logout.release(noContent());
    await expectGuestHome();

    expect(paths).not.toContain("/login");
  });

  it("does not send a change that was submitted after the click on logout", async () => {
    const logout = deferred();
    const server = startFakeServer({
      [ME]: loggedIn,
      [CHANGE]: noContent,
      [LOGOUT]: () => logout.response,
    });
    const { actor } = renderApp(PATH);
    await currentInput();
    await actor.click(logoutButton());
    await changePassword(actor);

    logout.release(noContent());
    await expectGuestHome();
    await settle();

    await expectGuestHome();
    expect(server.to(CHANGE)).toHaveLength(0);
  });

  it("sends that change after all when logout fails", async () => {
    const logout = deferred();
    startFakeServer({
      [ME]: loggedIn,
      [CHANGE]: noContent,
      [LOGOUT]: () => logout.response.then(networkFailure),
    });
    const { actor } = renderApp(PATH);
    await currentInput();
    await actor.click(logoutButton());
    await changePassword(actor);
    await settle();
    expect(screen.queryByText(SUCCESS)).not.toBeInTheDocument();

    logout.release(noContent());

    expect(await screen.findByText(SUCCESS)).toBeInTheDocument();
    expect(screen.getByRole("alert")).toHaveTextContent("Chưa đăng xuất được");
  });
});

it("names each show button after its field", async () => {
  startFakeServer({ [ME]: loggedIn });
  const { actor } = renderApp(PATH);
  await currentInput();

  expect(
    screen.getByRole("button", { name: "Hiện mật khẩu hiện tại" }),
  ).toBeInTheDocument();
  await actor.click(screen.getByRole("button", { name: "Hiện mật khẩu mới" }));

  expect(newInput()).toHaveAttribute("type", "text");
  expect(await currentInput()).toHaveAttribute("type", "password");
  expect(
    screen.getByRole("button", { name: "Ẩn mật khẩu mới" }),
  ).toBeInTheDocument();
});
