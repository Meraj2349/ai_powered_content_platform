import { createContext, useContext } from "react";
import type { AuthResponse, User } from "../services/api";

export interface AuthContextType {
  user: User | null;
  loading: boolean;
  login: (session: AuthResponse) => void;
  logout: () => void;
  refreshUser: () => Promise<void>;
}

export const AuthContext = createContext<AuthContextType | undefined>(undefined);

export const useAuth = () => {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error("useAuth must be used within an AuthProvider");
  }
  return context;
};
