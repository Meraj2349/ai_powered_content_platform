import type { ReactNode } from "react";
import {
  Navigate,
  Route,
  BrowserRouter as Router,
  Routes,
} from "react-router-dom";
import "./App.css";
import { ProtectedRoute } from "./components/ProtectedRoute";
import { AuthProvider } from "./contexts/AuthContext";
import { AdminPage } from "./pages/AdminPage";
import { CoursePage } from "./pages/CoursePage";
import { CoursesPage } from "./pages/CoursesPage";
import { DashboardPage } from "./pages/DashboardPage";
import { EditCoursePage } from "./pages/EditCoursePage";
import { ExplorePage } from "./pages/ExplorePage";
import { ForgotPasswordPage } from "./pages/ForgotPasswordPage";
import { GenerateCoursePage } from "./features/generation/GenerateCoursePage";
import { LoginPage } from "./pages/LoginPage";
import { ProfilePage } from "./pages/ProfilePage";
import { SettingsPage } from "./pages/SettingsPage";
import { SignupPage } from "./pages/SignupPage";
import { VerifyEmailPage } from "./pages/VerifyEmailPage";

const verified = (page: ReactNode) => <ProtectedRoute>{page}</ProtectedRoute>;
const signedIn = (page: ReactNode) => (
  <ProtectedRoute allowUnverified>{page}</ProtectedRoute>
);

function App() {
  return (
    <AuthProvider>
      <Router>
        <Routes>
          <Route path="/login" element={<LoginPage />} />
          <Route path="/signup" element={<SignupPage />} />
          <Route path="/forgot-password" element={<ForgotPasswordPage />} />

          <Route path="/verify-email" element={signedIn(<VerifyEmailPage />)} />
          <Route path="/profile" element={signedIn(<ProfilePage />)} />
          <Route path="/settings" element={signedIn(<SettingsPage />)} />

          <Route path="/dashboard" element={verified(<DashboardPage />)} />
          <Route path="/courses" element={verified(<CoursesPage />)} />
          <Route path="/courses/:id" element={verified(<CoursePage />)} />
          <Route path="/courses/:id/edit" element={verified(<EditCoursePage />)} />
          <Route path="/explore" element={verified(<ExplorePage />)} />
          <Route path="/generate" element={verified(<GenerateCoursePage />)} />
          <Route
            path="/admin"
            element={
              <ProtectedRoute adminOnly>
                <AdminPage />
              </ProtectedRoute>
            }
          />

          <Route path="*" element={<Navigate to="/dashboard" replace />} />
        </Routes>
      </Router>
    </AuthProvider>
  );
}

export default App;
