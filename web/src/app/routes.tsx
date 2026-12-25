import type { RouteObject } from "react-router";
import { AdminUsersPage } from "../features/admin-users/AdminUsersPage";
import { AuthProvider } from "../features/auth/AuthProvider";
import { ChangePasswordPage } from "../features/auth/ChangePasswordPage";
import { GuestOnly, RequireLogin } from "../features/auth/guards";
import { LoginPage } from "../features/auth/LoginPage";
import { RegisterPage } from "../features/auth/RegisterPage";
import { HomePage } from "../features/home/HomePage";
import { CrashPage } from "./CrashPage";
import { Layout } from "./Layout";
import { NotFoundPage } from "./NotFoundPage";

export const routes: RouteObject[] = [
  {
    element: (
      <AuthProvider>
        <Layout />
      </AuthProvider>
    ),
    errorElement: <CrashPage />,
    children: [
      { path: "/", element: <HomePage /> },
      {
        element: <GuestOnly />,
        children: [
          { path: "/login", element: <LoginPage /> },
          { path: "/register", element: <RegisterPage /> },
        ],
      },
      {
        element: <RequireLogin />,
        children: [
          { path: "/account/password", element: <ChangePasswordPage /> },
          { path: "/admin/users", element: <AdminUsersPage /> },
        ],
      },
      { path: "*", element: <NotFoundPage /> },
    ],
  },
];
