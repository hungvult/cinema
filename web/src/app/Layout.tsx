import { Fragment, useState } from "react";
import { Link, NavLink, Outlet, useNavigate } from "react-router";
import { useAuth } from "../features/auth/authContext";
import { errorMessage } from "../shared/api";
import { Alert, LoadError, Loading } from "../shared/feedback";

export function Layout() {
  const { state, retry } = useAuth();

  return (
    <div className="app">
      <header className="header">
        <Link className="brand" to="/">
          Rạp phim
        </Link>
        {state.status === "user" && (
          <AccountNav isAdmin={state.user.role === "ADMIN"} />
        )}
      </header>
      <main className="main">
        {state.status === "loading" && <Loading>Đang tải…</Loading>}
        {state.status === "error" && (
          <div className="page">
            <LoadError message={errorMessage(state.error)} onRetry={retry} />
          </div>
        )}
        {/* The key drops everything the page holds when the user changes. */}
        {state.status === "guest" && (
          <Fragment key="guest">
            <Outlet />
          </Fragment>
        )}
        {state.status === "user" && (
          <Fragment key={state.user.id}>
            <Outlet />
          </Fragment>
        )}
      </main>
    </div>
  );
}

function AccountNav({ isAdmin }: { isAdmin: boolean }) {
  const { logOut, becomeGuest } = useAuth();
  const navigate = useNavigate();
  const [pending, setPending] = useState(false);
  const [error, setError] = useState<unknown>(null);

  async function handleLogOut() {
    setPending(true);
    setError(null);
    try {
      await logOut();
    } catch (failure) {
      setError(failure);
      setPending(false);
      return;
    }
    // No page is shown until `becomeGuest`. Leave first, because a protected
    // page would send a guest to the login screen.
    await navigate("/", { flushSync: true });
    becomeGuest();
  }

  return (
    <>
      <nav className="nav" aria-label="Điều hướng">
        {isAdmin && <NavLink to="/admin/users">Tài khoản</NavLink>}
        <NavLink to="/account/password">Đổi mật khẩu</NavLink>
        <button
          type="button"
          className="button button-quiet"
          disabled={pending}
          onClick={() => void handleLogOut()}
        >
          {pending ? "Đang đăng xuất…" : "Đăng xuất"}
        </button>
      </nav>
      {error !== null && (
        <div className="header-alert">
          <Alert>Chưa đăng xuất được. {errorMessage(error)}</Alert>
        </div>
      )}
    </>
  );
}
