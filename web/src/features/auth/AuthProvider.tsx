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
  // Raised whenever someone logs in or out, or the server replaces the session
  // ID. An answer to an earlier request says nothing about the session that
  // exists now.
  const session = useRef(0);
  // The session whose ID the server may be replacing right now. A request with
  // the old ID can fail before the new one arrives. The answer to the change
  // tells whether the session is really gone.
  const changingIn = useRef<number | null>(null);
  // From the click on logout until its answer. A session that turns out to be
  // gone is no news then, and must not open the login page.
  const leaving = useRef(false);
  const lastTurn = useRef<Promise<unknown>>(Promise.resolve());
  const userId = useRef<number | null>(null);
  const latestCheck = useRef(0);

  const enter = useCallback((next: AuthState) => {
    session.current += 1;
    userId.current = next.status === "user" ? next.user.id : null;
    setState(next);
  }, []);

  /**
   * Runs the calls that replace or end the session one after another. Otherwise
   * a logout could miss the session that a password change is just creating.
   */
  const inTurn = useCallback((call: () => Promise<void>): Promise<void> => {
    const turn = lastTurn.current.then(call);
    lastTurn.current = turn.catch(() => undefined);
    return turn;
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
      if (outdated() || leaving.current || askedIn === changingIn.current)
        return;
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

  const withSession = useCallback(
    async <T,>(call: () => Promise<T>): Promise<T> => {
      const askedIn = session.current;
      try {
        return await call();
      } catch (error) {
        if (
          askedIn === session.current &&
          askedIn !== changingIn.current &&
          !leaving.current
        ) {
          if (isApiError(error, "UNAUTHENTICATED")) {
            enter({ status: "guest", expired: true });
          } else if (isApiError(error, "FORBIDDEN")) void check();
        }
        throw error;
      }
    },
    [check, enter],
  );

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
        leaving.current = true;
        try {
          await inTurn(async () => {
            try {
              await apiPost("/api/auth/logout");
            } catch (error) {
              // The session was already gone, which is what the user wanted.
              if (!isApiError(error, "UNAUTHENTICATED")) throw error;
            }
            enter({ status: "loading" });
          });
        } finally {
          leaving.current = false;
        }
      },
      becomeGuest: () => enter({ status: "guest", expired: false }),
      changePassword: (passwords) =>
        inTurn(async () => {
          if (userId.current === null)
            throw new Error("Logged out before the password change was sent");
          await withSession(async () => {
            changingIn.current = session.current;
            try {
              await apiPost("/api/auth/password", passwords);
            } finally {
              changingIn.current = null;
            }
          });
          session.current += 1;
          void check();
        }),
      withSession,
    }),
    [check, enter, inTurn, withSession],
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
