import { Navigate, Outlet, useLocation, useSearchParams } from "react-router";
import { useAuth } from "./authContext";
import { loginPath, safeReturnTo } from "./returnTo";

// Convenience only: the server checks every request again.

export function RequireLogin() {
  const { state } = useAuth();
  const { pathname, search } = useLocation();
  if (state.status !== "user")
    return <Navigate to={loginPath(pathname + search)} replace />;
  return <Outlet />;
}

export function GuestOnly() {
  const { state } = useAuth();
  const [params] = useSearchParams();
  if (state.status === "user") {
    return <Navigate to={safeReturnTo(params.get("next")) ?? "/"} replace />;
  }
  return <Outlet />;
}
