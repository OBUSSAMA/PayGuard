import { createContext, useCallback, useContext, useEffect, useState } from "react";
import { api, refreshSession, session } from "./api";

const AuthContext = createContext(null);
export const useAuth = () => useContext(AuthContext);

export function AuthProvider({ children }) {
  const [user, setUser] = useState(null);   // { fullName, role, merchantName, merchantShortId, environment, ... }
  const [loading, setLoading] = useState(true);

  const accept = (data) => {
    session.setAccess(data.accessToken);
    session.setRefresh(data.refreshToken);
    setUser(data.user);
    return data.user;
  };
  const clear = useCallback(() => { session.setAccess(null); session.setRefresh(null); setUser(null); }, []);

  // Restore the session when the page loads
  useEffect(() => {
    session.onLost(clear);
    refreshSession().then((d) => { if (d) setUser(d.user); }).finally(() => setLoading(false));
  }, [clear]);

  const login = async (email, password) => accept(await api("/api/auth/login", { method: "POST", body: { email, password } }));
  const register = async (body) => accept(await api("/api/auth/register", { method: "POST", body }));
  const logout = async () => {
    const refreshToken = session.getRefresh();
    try { if (refreshToken) await api("/api/auth/logout", { method: "POST", body: { refreshToken } }); } catch { /* ignore */ }
    clear();
  };
  // can("MERCHANT_ADMIN", "PLATFORM_ADMIN") -> does the current user have one of these roles?
  const can = (...roles) => !!user && roles.includes(user.role);

  return <AuthContext.Provider value={{ user, loading, login, register, logout, can }}>{children}</AuthContext.Provider>;
}
