import React, { useState } from "react";
import { Link, Navigate } from "react-router-dom";
import { Alert, AuthLayout, Field } from "../components/ui";
import { useAuth } from "../contexts/useAuth";
import { authAPI, errorMessage } from "../services/api";

export const ForgotPasswordPage: React.FC = () => {
  const [email, setEmail] = useState("");
  const [code, setCode] = useState("");
  const [newPassword, setNewPassword] = useState("");
  const [codeSent, setCodeSent] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const { user, login } = useAuth();

  if (user) return <Navigate to="/dashboard" replace />;

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    setLoading(true);
    setError("");
    try {
      if (codeSent) {
        const response = await authAPI.resetPassword({
          email,
          verificationCode: code.trim(),
          newPassword,
        });
        login(response.data);
      } else {
        await authAPI.sendResetCode(email);
        setCodeSent(true);
      }
    } catch (err) {
      setError(errorMessage(err, "Something went wrong. Please try again."));
    } finally {
      setLoading(false);
    }
  };

  return (
    <AuthLayout
      title="Reset your password"
      subtitle={
        codeSent
          ? `Enter the code we sent to ${email}. It expires in 5 minutes.`
          : "We'll email you a code to set a new password."
      }
    >
      <form className="space-y-6" onSubmit={handleSubmit}>
        <Alert>{error}</Alert>
        {codeSent ? (
          <>
            <Field
              id="code"
              label="Verification code"
              autoComplete="one-time-code"
              required
              value={code}
              onChange={(e) => setCode(e.target.value)}
            />
            <Field
              id="newPassword"
              label="New password (at least 8 characters)"
              type="password"
              autoComplete="new-password"
              minLength={8}
              maxLength={50}
              required
              value={newPassword}
              onChange={(e) => setNewPassword(e.target.value)}
            />
          </>
        ) : (
          <Field
            id="email"
            label="Email address"
            type="email"
            autoComplete="email"
            required
            value={email}
            onChange={(e) => setEmail(e.target.value)}
          />
        )}
        <button type="submit" disabled={loading} className="btn-primary w-full">
          {loading ? "Please wait..." : codeSent ? "Reset password" : "Send code"}
        </button>
        <div className="flex justify-between text-sm font-medium text-blue-600">
          <Link to="/login">Back to sign in</Link>
          {codeSent && (
            <button type="button" onClick={() => setCodeSent(false)}>
              Send a new code
            </button>
          )}
        </div>
      </form>
    </AuthLayout>
  );
};
