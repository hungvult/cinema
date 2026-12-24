import { act, screen, waitFor, within } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import type { Role } from "../../shared/types";
import {
  apiError,
  deferred,
  json,
  networkFailure,
  page,
  returnToTab,
  startFakeServer,
  unauthenticated,
  user,
} from "../../test/fakeServer";
import { renderApp } from "../../test/renderApp";

const LIST = "GET /api/admin/users";
const CREATE = "POST /api/admin/users";
const asAdmin = { "GET /api/auth/me": () => json(200, user("ADMIN")) };
const binh = user("STAFF", { id: 2, name: "Bình", email: "binh@example.com" });

const settle = () =>
  act(async () => {
    await new Promise((resolve) => setTimeout(resolve, 20));
  });

describe("permissions", () => {
  it.each<Role>(["CUSTOMER", "STAFF"])(
    "refuses a %s without asking for the list",
    async (role) => {
      const server = startFakeServer({
        "GET /api/auth/me": () => json(200, user(role)),
      });
      renderApp("/admin/users");

      expect(
        await screen.findByRole("heading", {
          name: "Bạn không có quyền xem trang này",
        }),
      ).toBeInTheDocument();
      expect(server.to(LIST)).toHaveLength(0);
    },
  );

  it("refuses when the server no longer sees an admin", async () => {
    startFakeServer({
      ...asAdmin,
      [LIST]: () => apiError(403, "FORBIDDEN", "Không có quyền."),
    });
    renderApp("/admin/users");

    expect(
      await screen.findByRole("heading", {
        name: "Bạn không có quyền xem trang này",
      }),
    ).toBeInTheDocument();
  });

  it("returns to login with a message when the session has expired", async () => {
    startFakeServer({ ...asAdmin, [LIST]: unauthenticated });
    const { currentPath } = renderApp("/admin/users?page=2");

    expect(
      await screen.findByText("Phiên đăng nhập đã hết hạn. Hãy đăng nhập lại."),
    ).toBeInTheDocument();
    expect(currentPath()).toBe("/login?next=%2Fadmin%2Fusers%3Fpage%3D2");
  });
});

describe("account list", () => {
  it("shows loading, then the accounts", async () => {
    const pending = deferred();
    startFakeServer({ ...asAdmin, [LIST]: () => pending.response });
    renderApp("/admin/users");

    expect(await screen.findByText("Đang tải danh sách…")).toBeInTheDocument();
    pending.release(json(200, page([binh, user("ADMIN")])));

    const row = (await screen.findByText("binh@example.com")).closest("tr")!;
    expect(within(row).getByText("Bình")).toBeInTheDocument();
    expect(within(row).getByText("Nhân viên")).toBeInTheDocument();
    expect(within(row).getByText("24/12/2026")).toBeInTheDocument();
    expect(screen.queryByText("Đang tải danh sách…")).not.toBeInTheDocument();
  });

  it("says so when there is no account", async () => {
    startFakeServer({
      ...asAdmin,
      [LIST]: () => json(200, page([], { totalPages: 0 })),
    });
    renderApp("/admin/users");

    expect(
      await screen.findByText("Chưa có tài khoản nào."),
    ).toBeInTheDocument();
  });

  it("loads again after a failure", async () => {
    const server = startFakeServer({ ...asAdmin, [LIST]: networkFailure });
    const { actor } = renderApp("/admin/users");

    expect(await screen.findByRole("alert")).toHaveTextContent(
      "Không kết nối được với máy chủ",
    );
    server.on(LIST, () => json(200, page([binh])));
    await actor.click(screen.getByRole("button", { name: "Thử lại" }));

    expect(await screen.findByText("binh@example.com")).toBeInTheDocument();
  });

  it("keeps the page number in the address and counts from one there", async () => {
    const server = startFakeServer({
      ...asAdmin,
      [LIST]: (r) =>
        json(
          200,
          page(
            [
              user("STAFF", {
                id: 9,
                email: `trang-${r.query.get("page")}@example.com`,
              }),
            ],
            {
              page: Number(r.query.get("page")),
              totalItems: 41,
              totalPages: 3,
            },
          ),
        ),
    });
    const { actor, currentPath } = renderApp("/admin/users?page=2");

    expect(await screen.findByText("trang-1@example.com")).toBeInTheDocument();
    expect(screen.getByText("Trang 2/3")).toBeInTheDocument();
    await actor.click(screen.getByRole("link", { name: "Trang sau" }));

    expect(await screen.findByText("trang-2@example.com")).toBeInTheDocument();
    expect(currentPath()).toBe("/admin/users?page=3");
    expect(
      screen.queryByRole("link", { name: "Trang sau" }),
    ).not.toBeInTheDocument();
    expect(server.to(LIST).map((r) => r.query.get("size"))).toEqual([
      "20",
      "20",
    ]);
  });

  it.each(["0", "-1", "abc", "1.5"])(
    "opens the first page for ?page=%s",
    async (value) => {
      const server = startFakeServer({
        ...asAdmin,
        [LIST]: () => json(200, page([binh])),
      });
      renderApp(`/admin/users?page=${value}`);

      await screen.findByText("binh@example.com");
      expect(server.to(LIST)[0]?.query.get("page")).toBe("0");
    },
  );

  it("offers the first page when the page is past the end", async () => {
    startFakeServer({
      ...asAdmin,
      [LIST]: (r) =>
        json(
          200,
          r.query.get("page") === "0"
            ? page([binh])
            : page([], { page: 8, totalItems: 1, totalPages: 1 }),
        ),
    });
    const { actor } = renderApp("/admin/users?page=9");

    await actor.click(
      await screen.findByRole("link", { name: "Về trang đầu" }),
    );

    expect(await screen.findByText("binh@example.com")).toBeInTheDocument();
  });

  it("ignores a slow answer for a page that was left", async () => {
    const slow = deferred();
    startFakeServer({
      ...asAdmin,
      [LIST]: (r) =>
        r.query.get("page") === "1" ? slow.response : json(200, page([binh])),
    });
    const { router } = renderApp("/admin/users?page=2");
    await screen.findByText("Đang tải danh sách…");

    await router.navigate("/admin/users");
    await screen.findByText("binh@example.com");
    slow.release(json(200, page([user("STAFF", { email: "cu@example.com" })])));
    await new Promise((resolve) => setTimeout(resolve, 20));

    expect(screen.getByText("binh@example.com")).toBeInTheDocument();
    expect(screen.queryByText("cu@example.com")).not.toBeInTheDocument();
  });
});

describe("changes made in another tab", () => {
  const ME = "GET /api/auth/me";

  it("replaces the list when another admin is logged in", async () => {
    const server = startFakeServer({
      ...asAdmin,
      [LIST]: () => json(200, page([binh])),
    });
    renderApp("/admin/users");
    await screen.findByText("binh@example.com");

    server.on(ME, () => json(200, user("ADMIN", { id: 7, name: "Chi" })));
    server.on(LIST, () =>
      json(200, page([user("STAFF", { id: 8, email: "moi@example.com" })])),
    );
    returnToTab();

    expect(await screen.findByText("moi@example.com")).toBeInTheDocument();
    expect(screen.queryByText("binh@example.com")).not.toBeInTheDocument();
  });

  it("returns to login when the other tab logged out", async () => {
    const server = startFakeServer({
      ...asAdmin,
      [LIST]: () => json(200, page([binh])),
    });
    const { currentPath } = renderApp("/admin/users");
    await screen.findByText("binh@example.com");

    server.on(ME, unauthenticated);
    returnToTab();

    await waitFor(() =>
      expect(currentPath()).toBe("/login?next=%2Fadmin%2Fusers"),
    );
    expect(screen.queryByText("binh@example.com")).not.toBeInTheDocument();
  });

  it("keeps a half-filled form when the user is the same", async () => {
    const server = startFakeServer({
      ...asAdmin,
      [LIST]: () => json(200, page([binh])),
    });
    const { actor } = renderApp("/admin/users");
    await actor.click(
      await screen.findByRole("button", { name: "Tạo tài khoản nhân viên" }),
    );
    const name = screen.getByLabelText("Họ tên");
    await actor.type(name, "Dũng");

    const check = deferred();
    server.on(ME, () => check.response);
    returnToTab();
    expect(server.to(ME)).toHaveLength(2);
    expect(name).toBeInTheDocument();
    check.release(json(200, user("ADMIN")));
    await settle();

    expect(name).toBeInTheDocument();
    expect(name).toHaveValue("Dũng");
    expect(server.to(LIST)).toHaveLength(1);
  });

  it("asks who is logged in after a refusal", async () => {
    const server = startFakeServer({
      ...asAdmin,
      [LIST]: () => {
        server.on(ME, () => json(200, user("STAFF", { id: 2, name: "Bình" })));
        return apiError(403, "FORBIDDEN", "Không có quyền.");
      },
    });
    const { actor } = renderApp("/admin/users");

    await waitFor(() =>
      expect(
        screen.queryByRole("link", { name: "Tài khoản" }),
      ).not.toBeInTheDocument(),
    );
    await actor.click(
      await screen.findByRole("link", { name: "Về trang chủ" }),
    );
    expect(
      await screen.findByRole("heading", { name: "Chào Bình" }),
    ).toBeInTheDocument();
  });
});

describe("creating a staff account", () => {
  async function openAndFill(actor: ReturnType<typeof renderApp>["actor"]) {
    await actor.click(
      await screen.findByRole("button", { name: "Tạo tài khoản nhân viên" }),
    );
    await actor.type(screen.getByLabelText("Họ tên"), "Bình");
    await actor.type(screen.getByLabelText("Email"), "binh@example.com");
    await actor.type(screen.getByLabelText("Mật khẩu"), "mat-khau-dai-12");
    await actor.click(screen.getByRole("button", { name: "Tạo tài khoản" }));
  }

  it("moves focus into the form and back to its button on cancel", async () => {
    startFakeServer({ ...asAdmin, [LIST]: () => json(200, page([binh])) });
    const { actor } = renderApp("/admin/users");

    await actor.click(
      await screen.findByRole("button", { name: "Tạo tài khoản nhân viên" }),
    );
    expect(screen.getByLabelText("Họ tên")).toHaveFocus();
    await actor.click(screen.getByRole("button", { name: "Hủy" }));

    expect(
      screen.getByRole("button", { name: "Tạo tài khoản nhân viên" }),
    ).toHaveFocus();
  });

  it("shows the no-permission view when the server refuses the new account", async () => {
    startFakeServer({
      ...asAdmin,
      [LIST]: () => json(200, page([binh])),
      [CREATE]: () => apiError(403, "FORBIDDEN", "Không có quyền."),
    });
    const { actor } = renderApp("/admin/users");

    await openAndFill(actor);

    expect(
      await screen.findByRole("heading", {
        name: "Bạn không có quyền xem trang này",
      }),
    ).toBeInTheDocument();
  });

  it("confirms and shows the new account on the first page", async () => {
    let created = false;
    const server = startFakeServer({
      ...asAdmin,
      [LIST]: (r) =>
        json(
          200,
          created && r.query.get("page") === "0"
            ? page([binh, user("ADMIN")], { totalPages: 2 })
            : page([user("ADMIN")], { totalPages: 2 }),
        ),
      [CREATE]: () => {
        created = true;
        return json(201, binh);
      },
    });
    const { actor, currentPath } = renderApp("/admin/users?page=2");

    await openAndFill(actor);

    expect(await screen.findByRole("status")).toHaveTextContent(
      "Đã tạo tài khoản cho Bình.",
    );
    expect(await screen.findByText("binh@example.com")).toBeInTheDocument();
    expect(currentPath()).toBe("/admin/users");
    expect(screen.queryByLabelText("Mật khẩu")).not.toBeInTheDocument();
    expect(server.to(CREATE)[0]?.body).toEqual({
      name: "Bình",
      email: "binh@example.com",
      password: "mat-khau-dai-12",
    });
  });

  it("reloads the list when already on the first page", async () => {
    const items = [user("ADMIN")];
    startFakeServer({
      ...asAdmin,
      [LIST]: () => json(200, page([...items])),
      [CREATE]: () => {
        items.unshift(binh);
        return json(201, binh);
      },
    });
    const { actor } = renderApp("/admin/users");

    await openAndFill(actor);

    expect(await screen.findByText("binh@example.com")).toBeInTheDocument();
  });

  it("shows a taken email beside the field and keeps the input", async () => {
    startFakeServer({
      ...asAdmin,
      [LIST]: () => json(200, page([user("ADMIN")])),
      [CREATE]: () =>
        apiError(409, "EMAIL_TAKEN", "Email đã được dùng.", [
          { field: "email", message: "Email này đã có tài khoản." },
        ]),
    });
    const { actor } = renderApp("/admin/users");

    await openAndFill(actor);

    await waitFor(() =>
      expect(screen.getByLabelText("Email")).toHaveAccessibleDescription(
        "Email này đã có tài khoản.",
      ),
    );
    expect(screen.getByLabelText("Họ tên")).toHaveValue("Bình");
  });

  it("returns to login with a message when the session has expired", async () => {
    startFakeServer({
      ...asAdmin,
      [LIST]: () => json(200, page([user("ADMIN")])),
      [CREATE]: unauthenticated,
    });
    const { actor, currentPath } = renderApp("/admin/users");

    await openAndFill(actor);

    expect(
      await screen.findByText("Phiên đăng nhập đã hết hạn. Hãy đăng nhập lại."),
    ).toBeInTheDocument();
    expect(currentPath()).toBe("/login?next=%2Fadmin%2Fusers");
  });

  it("does not pull the admin back after they left the page", async () => {
    const pending = deferred();
    startFakeServer({
      ...asAdmin,
      [LIST]: () => json(200, page([binh], { page: 1, totalPages: 2 })),
      [CREATE]: () => pending.response,
    });
    const { actor, currentPath } = renderApp("/admin/users?page=2");
    await openAndFill(actor);
    await actor.click(screen.getByRole("link", { name: "Rạp phim" }));
    await screen.findByRole("heading", { name: "Chào An" });

    pending.release(json(201, binh));
    await settle();

    expect(currentPath()).toBe("/");
  });
});
