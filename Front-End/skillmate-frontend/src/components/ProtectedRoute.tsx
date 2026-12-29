import type { ReactNode } from "react";
import React from "react";
import { Navigate, useLocation } from "react-router-dom";
import { useAuth } from "../contexts/useAuth";
import { Navigation } from "./Navigation";
import { Spinner } from "./ui";

interface ProtectedRouteProps {
  children: ReactNode;
  allowUnverified?: boolean;
  adminOnly?: boolean;
}

export const ProtectedRoute: React.FC<ProtectedRouteProps> = ({
  children,
  allowUnverified = false,
  adminOnly = false,
}) => {
  const { user, loading } = useAuth();
  const location = useLocation();

  if (loading) return <Spinner />;
  if (!user) {
    return <Navigate to="/login" state={{ from: location }} replace />;
  }
  if (!user.isVerified && !allowUnverified) {
    return <Navigate to="/verify-email" state={{ from: location }} replace />;
  }
  if (adminOnly && !user.roles.includes("ADMIN")) {
    return <Navigate to="/dashboard" replace />;
  }

  return (
    <div className="min-h-screen bg-gray-50">
      <Navigation />
      <main className="max-w-7xl mx-auto px-4 sm:px-6 lg:px-8 py-8">
        {children}
      </main>
    </div>
  );
};
