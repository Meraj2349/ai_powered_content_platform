import React, { useState } from "react";
import { Link, Navigate } from "react-router-dom";
import { Alert, AuthLayout, Field } from "../components/ui";
import { useAuth } from "../contexts/useAuth";
import { authAPI, errorMessage } from "../services/api";

export const SignupPage: React.FC = () => {
  const [formData, setFormData] = useState({
    firstName: "",
    lastName: "",
    email: "",
    password: "",
    confirmPassword: "",
  });
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const { user, login } = useAuth();

  // Also handles the redirect after signing up
  if (user) {
    return <Navigate to={user.isVerified ? "/dashboard" : "/verify-email"} replace />;
  }

  const field = (id: keyof typeof formData) => ({
    id,
    value: formData[id],
    onChange: (e: React.ChangeEvent<HTMLInputElement>) =>
      setFormData((prev) => ({ ...prev, [id]: e.target.value })),
  });

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    const { confirmPassword, ...account } = formData;
    if (account.password !== confirmPassword) {
      setError("Passwords do not match");
      return;
    }
    setLoading(true);
    setError("");
    try {
      const response = await authAPI.signup(account);
      login(response.data);
    } catch (err) {
      setError(errorMessage(err, "An error occurred during signup"));
      setLoading(false);
    }
  };

  return (
    <AuthLayout
      title="Create your account"
      subtitle={
        <>
          Or{" "}
          <Link to="/login" className="font-medium text-blue-600 hover:text-blue-500">
            sign in to your existing account
          </Link>
        </>
      }
    >
      <form className="space-y-4" onSubmit={handleSubmit}>
        <Alert>{error}</Alert>
        <div className="grid grid-cols-2 gap-4">
          <Field {...field("firstName")} label="First name" autoComplete="given-name" required />
          <Field {...field("lastName")} label="Last name" autoComplete="family-name" />
        </div>
        <Field {...field("email")} label="Email address" type="email" autoComplete="email" required />
        <Field
          {...field("password")}
          label="Password (at least 8 characters)"
          type="password"
          autoComplete="new-password"
          minLength={8}
          maxLength={50}
          required
        />
        <Field
          {...field("confirmPassword")}
          label="Confirm password"
          type="password"
          autoComplete="new-password"
          required
        />
        <button type="submit" disabled={loading} className="btn-primary w-full">
          {loading ? "Creating account..." : "Create account"}
        </button>
      </form>
    </AuthLayout>
  );
};
