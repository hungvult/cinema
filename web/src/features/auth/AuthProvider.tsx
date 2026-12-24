import {
  useCallback,
  useEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode,
} from "react";
import { apiGet, apiPost, isApiError } from "../../shared/api";
import type { User } from "../../shared/types";
import { AuthContext, type Auth, type AuthState } from "./authContext";

export function AuthProvider({ children }: { children: ReactNode }) {
  const [state, setState] = useState<AuthState>({ status: "loading" });
  // Raised whenever someone logs in or out. An answer to an earlier request
  // says nothing about the session that exists now.
  const session = useRef(0);
  const userId = useRef<number | null>(null);
  const latestCheck = useRef(0);

  const enter = useCallback((next: AuthState) => {
    session.current += 1;
    userId.current = next.status === "user" ? next.user.id : null;
    setState(next);
  }, []);

  /** Asks the server who is logged in, while the screen stays as it is. */
  const check = useCallback(async () => {
    const askedIn = session.current;
    const id = ++latestCheck.current;
    const outdated = () =>
      askedIn !== session.current || id !== latestCheck.current;
    try {
      const user = await apiGet<User>("/api/auth/me");
      if (outdated()) return;
      const next: AuthState = { status: "user", user };
      if (user.id === userId.current) setState(next);
      else enter(next);
    } catch (error) {
      if (outdated()) return;
      if (isApiError(error, "UNAUTHENTICATED") && userId.current !== null) {
        enter({ status: "guest", expired: true });
      } else {
        setState((current) => afterFailedCheck(current, error));
      }
    }
  }, [enter]);

  useEffect(() => {
    void check();
    // Another tab may have logged out or switched to another user.
    function handleVisibility() {
      if (document.visibilityState === "visible") void check();
    }
    document.addEventListener("visibilitychange", handleVisibility);
    return () =>
      document.removeEventListener("visibilitychange", handleVisibility);
  }, [check]);

  // Apart from the state, so that callers can rely on stable functions.
  const actions = useMemo<Omit<Auth, "state">>(
    () => ({
      retry() {
        setState({ status: "loading" });
        void check();
      },
      async logIn(credentials) {
        const user = await apiPost<User>("/api/auth/login", credentials);
        enter({ status: "user", user });
      },
      async register(account) {
        const user = await apiPost<User>("/api/auth/register", account);
        enter({ status: "user", user });
      },
      async logOut() {
        try {
          await apiPost("/api/auth/logout");
        } catch (error) {
          // The session was already gone, which is what the user wanted.
          if (!isApiError(error, "UNAUTHENTICATED")) throw error;
        }
        enter({ status: "loading" });
      },
      becomeGuest: () => enter({ status: "guest", expired: false }),
      async withSession(call) {
        const askedIn = session.current;
        try {
          return await call();
        } catch (error) {
          if (askedIn === session.current) {
            if (isApiError(error, "UNAUTHENTICATED")) {
              enter({ status: "guest", expired: true });
            } else if (isApiError(error, "FORBIDDEN")) void check();
          }
          throw error;
        }
      },
    }),
    [check, enter],
  );
  const auth = useMemo(() => ({ ...actions, state }), [actions, state]);

  return <AuthContext value={auth}>{children}</AuthContext>;
}

function afterFailedCheck(current: AuthState, error: unknown): AuthState {
  if (isApiError(error, "UNAUTHENTICATED")) {
    return current.status === "guest"
      ? current
      : { status: "guest", expired: false };
  }
  // Without an answer nothing is known, so a known user or guest stays.
  return current.status === "loading" || current.status === "error"
    ? { status: "error", error }
    : current;
}
