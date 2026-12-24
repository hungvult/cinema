import { expect, it } from "vitest";
import { loginPath, safeReturnTo } from "./returnTo";

it.each(["/admin/users", "/admin/users?page=3", "/"])(
  "accepts the app path %s",
  (path) => {
    expect(safeReturnTo(path)).toBe(path);
  },
);

it.each([
  null,
  "",
  "admin/users",
  "https://evil.example/x",
  "//evil.example/x",
  "/\\evil.example",
  "/\t/evil.example",
  "/a/..//evil.example",
  "javascript:alert(1)",
])("refuses %j", (value) => {
  expect(safeReturnTo(value)).toBeNull();
});

it.each(["/login", "/login?next=%2F", "/register"])(
  "refuses the guest page %s",
  (path) => {
    expect(safeReturnTo(path)).toBeNull();
  },
);

it("keeps the query of the page to come back to", () => {
  expect(loginPath("/admin/users?page=3")).toBe(
    "/login?next=%2Fadmin%2Fusers%3Fpage%3D3",
  );
});
