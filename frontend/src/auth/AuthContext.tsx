import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from "react";
import { authApi } from "../api/endpoints";
import { getToken, onSesionVencida, setToken } from "../api/http";
import type { RegisterRequest } from "../api/types";

/** Claims del JWT que emite auth-service (JwtClaimNames en gwent-contracts). */
export interface Claims {
  userId: string;
  username: string;
  gameId: string;
  tag: string;
  exp?: number;
}

function decodificar(token: string | null): Claims | null {
  if (!token) return null;
  try {
    const payload = token.split(".")[1].replace(/-/g, "+").replace(/_/g, "/");
    const bytes = Uint8Array.from(atob(payload), ch => ch.charCodeAt(0));
    const json = JSON.parse(new TextDecoder().decode(bytes)) as Record<string, unknown>;
    const claims: Claims = {
      userId: String(json.userId ?? json.sub ?? ""),
      username: String(json.username ?? ""),
      gameId: String(json.gameId ?? ""),
      tag: String(json.tag ?? ""),
      exp: typeof json.exp === "number" ? json.exp : undefined,
    };
    if (claims.exp && claims.exp * 1000 < Date.now()) return null;
    return claims.userId ? claims : null;
  } catch {
    return null;
  }
}

interface AuthValue {
  claims: Claims | null;
  login: (identifier: string, password: string) => Promise<void>;
  register: (req: RegisterRequest) => Promise<void>;
  logout: () => void;
}

const AuthContext = createContext<AuthValue | null>(null);

export function AuthProvider({ children }: { children: ReactNode }) {
  const [claims, setClaims] = useState<Claims | null>(() => decodificar(getToken()));

  const logout = useCallback(() => {
    setToken(null);
    setClaims(null);
  }, []);

  useEffect(() => {
    if (!claims && getToken()) setToken(null); // token vencido o ilegible
    onSesionVencida(logout);
  }, [claims, logout]);

  const value = useMemo<AuthValue>(() => ({
    claims,
    login: async (identifier, password) => {
      const t = await authApi.login(identifier, password);
      setToken(t.accessToken);
      setClaims(decodificar(t.accessToken));
    },
    register: async (req) => {
      const t = await authApi.register(req);
      setToken(t.accessToken);
      setClaims(decodificar(t.accessToken));
    },
    logout,
  }), [claims, logout]);

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthValue {
  const ctx = useContext(AuthContext);
  if (!ctx) throw new Error("useAuth fuera de AuthProvider");
  return ctx;
}
