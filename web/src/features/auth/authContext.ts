import { createContext, use } from "react";
import type { User } from "../../shared/types";

export type AuthState =
  | { status: "loading" }
  | { status: "error"; error: unknown }
  | { status: "guest"; expired: boolean }
  | { status: "user"; user: User };

export interface Auth {
  state: AuthState;
  /** Asks the server again who is logged in. */
  retry: () => void;
  logIn: (credentials: { email: string; password: string }) => Promise<void>;
  register: (account: {
    name: string;
    email: string;
    password: string;
  }) => Promise<void>;
  /**
   * Ends the session on the server and hides the page of the old user.
   * Call `becomeGuest` afterwards.
   */
  logOut: () => Promise<void>;
  becomeGuest: () => void;
  /** Keeps this session and ends the other sessions of the user. */
  changePassword: (passwords: {
    currentPassword: string;
    newPassword: string;
  }) => Promise<void>;
  /** Runs a call that needs a session and notices when the session is gone. */
  withSession: <T>(call: () => Promise<T>) => Promise<T>;
}

export const AuthContext = createContext<Auth | null>(null);

export function useAuth(): Auth {
  const auth = use(AuthContext);
  if (!auth) throw new Error("useAuth needs an AuthProvider");
  return auth;
}
