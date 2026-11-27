"use client";
import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from "react";
import { api, type AuthResponse, type MeResponse } from "./api";
interface AuthState {
  token: string | null;
  user: MeResponse | null;
  loading: boolean;
  isDemo: boolean;
}
interface AuthContextValue extends AuthState {
  login: (email: string, password: string) => Promise<void>;
  register: (
    email: string,
    password: string,
    displayName: string,
  ) => Promise<void>;
  startDemo: () => void;
  logout: () => void;
}
const AuthContext = createContext<AuthContextValue | null>(null);
const TOKEN_KEY = "fashion_token";
const DEMO_KEY = "style-demo";
const GUEST: AuthState = {
  token: null,
  user: null,
  loading: false,
  isDemo: false,
};
const DEMO: AuthState = {
  token: null,
  user: { id: -1, email: "demo@style.local", displayName: "Style explorer" },
  loading: false,
  isDemo: true,
};
export function useAuth() {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error("AuthProvider is required");
  return ctx;
}
export function AuthProvider({ children }: { children: ReactNode }) {
  const [state, setState] = useState<AuthState>({ ...GUEST, loading: true });
  useEffect(() => {
    let active = true;
    async function hydrate() {
      try {
        if (sessionStorage.getItem(DEMO_KEY)) {
          if (active) setState(DEMO);
          return;
        }
        const token = localStorage.getItem(TOKEN_KEY);
        if (!token) {
          if (active) setState(GUEST);
          return;
        }
        const user = await api.me(token);
        if (active) setState({ token, user, loading: false, isDemo: false });
      } catch {
        if (active) setState(GUEST);
      }
    }
    void hydrate();
    return () => {
      active = false;
    };
  }, []);
  const handleAuth = useCallback((res: AuthResponse) => {
    try {
      localStorage.setItem(TOKEN_KEY, res.token);
      sessionStorage.removeItem(DEMO_KEY);
    } catch {
      throw new Error(
        "Please allow browser storage to stay signed in. Your form has been kept.",
      );
    }
    setState({
      token: res.token,
      user: { id: 0, email: res.email, displayName: res.displayName },
      loading: false,
      isDemo: false,
    });
  }, []);
  const login = useCallback(
    async (email: string, password: string) =>
      handleAuth(await api.login(email, password)),
    [handleAuth],
  );
  const register = useCallback(
    async (email: string, password: string, name: string) =>
      handleAuth(await api.register(email, password, name)),
    [handleAuth],
  );
  const startDemo = useCallback(() => {
    try {
      sessionStorage.setItem(DEMO_KEY, "true");
    } catch {
      throw new Error("Please allow browser storage to try the demo.");
    }
    setState(DEMO);
  }, []);
  const logout = useCallback(() => {
    try {
      localStorage.removeItem(TOKEN_KEY);
      sessionStorage.removeItem(DEMO_KEY);
    } catch {
      /* The in-memory session is still cleared. */
    }
    setState(GUEST);
  }, []);
  const value = useMemo(
    () => ({ ...state, login, register, startDemo, logout }),
    [state, login, register, startDemo, logout],
  );
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}
