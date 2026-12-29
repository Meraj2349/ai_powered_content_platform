import React, { useState } from "react";
import { useNavigate } from "react-router-dom";
import { Alert, Card, Field } from "../components/ui";
import { useAuth } from "../contexts/useAuth";
import { errorMessage, userAPI } from "../services/api";

export const SettingsPage: React.FC = () => (
  <div className="max-w-2xl mx-auto">
    <h1 className="text-3xl font-bold text-gray-900 mb-6">Settings</h1>
    <ChangePassword />
    <DeleteAccount />
  </div>
);

const ChangePassword: React.FC = () => {
  const [oldPassword, setOldPassword] = useState("");
  const [newPassword, setNewPassword] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const [saved, setSaved] = useState(false);

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError("");
    setSaved(false);
    try {
      await userAPI.updatePassword(oldPassword, newPassword);
      setOldPassword("");
      setNewPassword("");
      setSaved(true);
    } catch (err) {
      setError(errorMessage(err, "Failed to change your password"));
    } finally {
      setBusy(false);
    }
  };

  return (
    <Card title="Change password">
      <Alert>{error}</Alert>
      {saved && <Alert type="success">Password changed.</Alert>}
      <form onSubmit={submit} className="space-y-4">
        <Field
          id="oldPassword"
          label="Current password"
          type="password"
          autoComplete="current-password"
          required
          value={oldPassword}
          onChange={(e) => setOldPassword(e.target.value)}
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
        <button type="submit" disabled={busy} className="btn-primary">
          Change password
        </button>
      </form>
    </Card>
  );
};

const DeleteAccount: React.FC = () => {
  const { user, logout } = useAuth();
  const navigate = useNavigate();
  const [confirmation, setConfirmation] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  const submit = async (e: React.FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setError("");
    try {
      await userAPI.deleteAccount();
      logout();
      navigate("/signup");
    } catch (err) {
      setError(errorMessage(err, "Failed to delete your account"));
      setBusy(false);
    }
  };

  return (
    <Card title="Delete account">
      <p className="text-gray-600 mb-4">
        This permanently removes your account and progress. Courses you created
        stay available to others.
      </p>
      <Alert>{error}</Alert>
      <form onSubmit={submit} className="space-y-4">
        <Field
          id="confirmation"
          label={`Type ${user?.email} to confirm`}
          autoComplete="off"
          value={confirmation}
          onChange={(e) => setConfirmation(e.target.value)}
        />
        <button
          type="submit"
          disabled={busy || confirmation !== user?.email}
          className="btn-danger"
        >
          Delete my account
        </button>
      </form>
    </Card>
  );
};
