import { screen, waitFor } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import {
  json,
  noContent,
  startFakeServer,
  unauthenticated,
  user,
} from "../../test/fakeServer";
import { renderApp } from "../../test/renderApp";

const PATH = "/account/password";
const CHANGE = "POST /api/auth/password";
const ME = "GET /api/auth/me";
const LOGIN = "POST /api/auth/login";
const LOGOUT = "POST /api/auth/logout";
const OLD = "mat khau thu nhat";
const SUCCESS = "Đã đổi mật khẩu. Các thiết bị khác đã được đăng xuất.";

const currentInput = () => screen.findByLabelText("Mật khẩu hiện tại");
const newInput = () => screen.getByLabelText("Mật khẩu mới");
const submitButton = () => screen.getByRole("button", { name: "Đổi mật khẩu" });
const loggedIn = () => json(200, user("CUSTOMER"));

type Actor = ReturnType<typeof renderApp>["actor"];

async function changePassword(actor: Actor, current: string, next: string) {
  await actor.click(await currentInput());
  await actor.paste(current);
  await actor.click(newInput());
  await actor.paste(next);
  await actor.click(submitButton());
}

/** Like the real service, which clears the CSRF cookie with the old session. */
function endCsrfToken() {
  document.cookie = "XSRF-TOKEN=; Max-Age=0; path=/";
  return noContent();
}

describe("password limits", () => {
  // PasswordChangeAcceptanceTest.java expects the same limits from the server.
  it.each([6, 12, 64])("sends %i emoji to the server", async (count) => {
    const password = "🎬".repeat(count);
    const server = startFakeServer({ [ME]: loggedIn, [CHANGE]: noContent });
    const { actor } = renderApp(PATH);

    await changePassword(actor, OLD, password);

    expect(await screen.findByText(SUCCESS)).toBeInTheDocument();
    expect(server.to(CHANGE)[0]?.body).toEqual({
      currentPassword: OLD,
      newPassword: password,
    });
  });

  it.each([5, 65])("refuses %i emoji", async (count) => {
    const server = startFakeServer({ [ME]: loggedIn, [CHANGE]: noContent });
    const { actor } = renderApp(PATH);

    await changePassword(actor, OLD, "🎬".repeat(count));

    expect(newInput()).toHaveAccessibleDescription(
      "Mật khẩu phải có từ 12 đến 128 ký tự.",
    );
    expect(server.to(CHANGE)).toHaveLength(0);
  });
});

describe("after a change", () => {
  it("allows another change, a logout and a login, each with a fresh CSRF token", async () => {
    const server = startFakeServer({
      [ME]: loggedIn,
      [CHANGE]: endCsrfToken,
      [LOGOUT]: endCsrfToken,
      [LOGIN]: loggedIn,
    });
    const { actor } = renderApp(PATH);

    await changePassword(actor, OLD, "mat khau thu hai");
    await screen.findByText(SUCCESS);
    await actor.click(screen.getByRole("link", { name: "Đổi mật khẩu" }));
    await changePassword(actor, "mat khau thu hai", "mat khau thu ba");
    await screen.findByText(SUCCESS);

    server.on(ME, unauthenticated);
    await actor.click(screen.getByRole("button", { name: "Đăng xuất" }));
    await actor.click(await screen.findByRole("link", { name: "Đăng nhập" }));
    await actor.type(await screen.findByLabelText("Email"), "an@example.com");
    await actor.type(screen.getByLabelText("Mật khẩu"), "mat khau thu ba");
    await actor.click(screen.getByRole("button", { name: "Đăng nhập" }));

    await waitFor(() => expect(server.to(LOGIN)).toHaveLength(1));
    expect(
      await screen.findByRole("heading", { name: "Chào An" }),
    ).toBeInTheDocument();
    expect(server.to(CHANGE).map((request) => request.body)).toEqual([
      { currentPassword: OLD, newPassword: "mat khau thu hai" },
      { currentPassword: "mat khau thu hai", newPassword: "mat khau thu ba" },
    ]);
    const tokens = [
      ...server.to(CHANGE),
      ...server.to(LOGOUT),
      ...server.to(LOGIN),
    ].map((request) => request.headers.get("X-XSRF-TOKEN"));
    expect(tokens).toEqual(["token-1", "token-2", "token-3", "token-4"]);
  });
});

describe("show button", () => {
  it("reveals the new password as typed and leaves the current one hidden", async () => {
    startFakeServer({ [ME]: loggedIn });
    const { actor } = renderApp(PATH);
    await actor.type(await currentInput(), OLD);
    await actor.type(newInput(), " mật khẩu mới ");

    await actor.click(
      screen.getByRole("button", { name: "Hiện mật khẩu mới" }),
    );

    expect(newInput()).toHaveAttribute("type", "text");
    expect(newInput()).toHaveValue(" mật khẩu mới ");
    expect(await currentInput()).toHaveAttribute("type", "password");
  });
});
