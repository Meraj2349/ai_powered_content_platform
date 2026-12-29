import type { ReactNode } from "react";
import React, { useCallback, useEffect, useState } from "react";
import type { AuthResponse, User } from "../services/api";
import { storage, userAPI } from "../services/api";
import { AuthContext } from "./useAuth";

const readStoredUser = (): User | null => {
  try {
    const stored = storage.token && localStorage.getItem("user");
    return stored ? JSON.parse(stored) : null;
  } catch {
    return null;
  }
};

export const AuthProvider: React.FC<{ children: ReactNode }> = ({ children }) => {
  const [user, setUser] = useState<User | null>(readStoredUser);
  const [loading, setLoading] = useState(() => storage.token !== null);

  const saveUser = useCallback((newUser: User) => {
    setUser(newUser);
    localStorage.setItem("user", JSON.stringify(newUser));
  }, []);

  const login = (session: AuthResponse) => {
    storage.setSession(session.jwt, session.refreshToken);
    saveUser(session.userInfo);
  };

  const logout = () => {
    storage.clear();
    setUser(null);
  };

  const refreshUser = useCallback(async () => {
    const response = await userAPI.getInfo();
    saveUser(response.data.userInfo);
  }, [saveUser]);

  useEffect(() => {
    if (!storage.token) return;
    // An invalid session is ended by the API client; other failures keep the stored user
    refreshUser()
      .catch((error) => console.error("Failed to refresh user info:", error))
      .finally(() => setLoading(false));
  }, [refreshUser]);

  return (
    <AuthContext.Provider value={{ user, loading, login, logout, refreshUser }}>
      {children}
    </AuthContext.Provider>
  );
};
