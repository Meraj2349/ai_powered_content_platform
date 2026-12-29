import React, { useState } from "react";
import { Link, Navigate, useLocation } from "react-router-dom";
import { Alert, AuthLayout, Field } from "../components/ui";
import { useAuth } from "../contexts/useAuth";
import { authAPI, errorMessage } from "../services/api";

export const LoginPage: React.FC = () => {
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const { user, login } = useAuth();
  const location = useLocation();

  // Also handles the redirect after a successful login
  if (user) {
    return <Navigate to={location.state?.from?.pathname || "/dashboard"} replace />;
  }

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setLoading(true);
    setError("");
    try {
      const response = await authAPI.login({ email, password });
      login(response.data);
    } catch (err) {
      setError(errorMessage(err, "An error occurred during login"));
      setLoading(false);
    }
  };

  return (
    <AuthLayout
      title="Sign in to SkillMate AI"
      subtitle={
        <>
          Or{" "}
          <Link to="/signup" className="font-medium text-blue-600 hover:text-blue-500">
            create a new account
          </Link>
        </>
      }
    >
      <form className="space-y-6" onSubmit={handleSubmit}>
        <Alert>{error}</Alert>
        <Field
          id="email"
          label="Email address"
          type="email"
          autoComplete="email"
          required
          value={email}
          onChange={(e) => setEmail(e.target.value)}
        />
        <Field
          id="password"
          label="Password"
          type="password"
          autoComplete="current-password"
          required
          value={password}
          onChange={(e) => setPassword(e.target.value)}
        />
        <button type="submit" disabled={loading} className="btn-primary w-full">
          {loading ? "Signing in..." : "Sign in"}
        </button>
        <div className="text-center">
          <Link
            to="/forgot-password"
            className="font-medium text-blue-600 hover:text-blue-500"
          >
            Forgot your password?
          </Link>
        </div>
      </form>
    </AuthLayout>
  );
};
