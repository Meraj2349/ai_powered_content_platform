import React, { useState } from "react";
import { Navigate, useLocation } from "react-router-dom";
import { Alert, Card, Field } from "../components/ui";
import { useAuth } from "../contexts/useAuth";
import { authAPI, errorMessage } from "../services/api";

export const VerifyEmailPage: React.FC = () => {
  const { user, refreshUser } = useAuth();
  const location = useLocation();
  const [code, setCode] = useState("");
  const [codeSent, setCodeSent] = useState(false);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");

  if (user?.isVerified) {
    return <Navigate to={location.state?.from?.pathname || "/dashboard"} replace />;
  }

  const run = async (action: () => Promise<void>) => {
    setLoading(true);
    setError("");
    try {
      await action();
    } catch (err) {
      setError(errorMessage(err, "Something went wrong. Please try again."));
    } finally {
      setLoading(false);
    }
  };

  const sendCode = () =>
    run(async () => {
      await authAPI.sendVerificationCode();
      setCodeSent(true);
    });

  const verify = (e: React.FormEvent) => {
    e.preventDefault();
    run(async () => {
      await authAPI.verifyEmail(code.trim());
      await refreshUser();
    });
  };

  return (
    <div className="max-w-md mx-auto">
      <Card title="Verify your email">
        <p className="text-gray-600 mb-6">
          Confirm that <strong>{user?.email}</strong> is yours to start creating
          and taking courses.
        </p>
        <Alert>{error}</Alert>
        {codeSent ? (
          <form onSubmit={verify} className="space-y-4">
            <Alert type="success">Code sent. It expires in 5 minutes.</Alert>
            <Field
              id="code"
              label="Verification code"
              autoComplete="one-time-code"
              required
              value={code}
              onChange={(e) => setCode(e.target.value)}
            />
            <button type="submit" disabled={loading} className="btn-primary w-full">
              Verify email
            </button>
            <button
              type="button"
              onClick={sendCode}
              disabled={loading}
              className="btn-secondary w-full"
            >
              Send a new code
            </button>
          </form>
        ) : (
          <button onClick={sendCode} disabled={loading} className="btn-primary w-full">
            {loading ? "Sending..." : "Email me a code"}
          </button>
        )}
      </Card>
    </div>
  );
};
