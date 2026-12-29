import React, { useState } from "react";
import { Link } from "react-router-dom";
import { Alert, Card, Field } from "../components/ui";
import { useAuth } from "../contexts/useAuth";
import { errorMessage, userAPI } from "../services/api";

export const ProfilePage: React.FC = () => {
  const { user, refreshUser } = useAuth();
  const [firstName, setFirstName] = useState(user?.firstName ?? "");
  const [lastName, setLastName] = useState(user?.lastName ?? "");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [saved, setSaved] = useState(false);

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError("");
    setSaved(false);
    try {
      await userAPI.updateName(firstName, lastName);
      await refreshUser();
      setSaved(true);
    } catch (err) {
      setError(errorMessage(err, "Failed to update your profile"));
    } finally {
      setBusy(false);
    }
  };

  return (
    <div className="max-w-2xl mx-auto">
      <h1 className="text-3xl font-bold text-gray-900 mb-6">Profile</h1>
      <Card>
        <Alert>{error}</Alert>
        {saved && <Alert type="success">Profile updated.</Alert>}
        <form onSubmit={submit} className="space-y-4">
          <Field id="email" label="Email address" value={user?.email ?? ""} disabled />
          <p className="text-sm">
            {user?.isVerified ? (
              <span className="text-green-700">Email verified</span>
            ) : (
              <Link to="/verify-email" className="text-blue-600 font-medium">
                Verify your email
              </Link>
            )}
          </p>
          <Field
            id="firstName"
            label="First name"
            required
            value={firstName}
            onChange={(e) => setFirstName(e.target.value)}
          />
          <Field
            id="lastName"
            label="Last name"
            value={lastName}
            onChange={(e) => setLastName(e.target.value)}
          />
          <button type="submit" disabled={busy} className="btn-primary">
            Save changes
          </button>
        </form>
      </Card>
    </div>
  );
};
