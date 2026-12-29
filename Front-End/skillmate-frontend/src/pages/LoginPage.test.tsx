import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { http, HttpResponse } from "msw";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { beforeEach, expect, it } from "vitest";
import { AuthProvider } from "../contexts/AuthContext";
import { storage } from "../services/api";
import { server } from "../test/server";
import { LoginPage } from "./LoginPage";

const signIn = async () => {
  await userEvent.type(screen.getByLabelText(/email/i), "ada@example.com");
  await userEvent.type(screen.getByLabelText(/password/i), "password123");
  await userEvent.click(screen.getByRole("button", { name: /sign in/i }));
};

beforeEach(() => {
  render(
    <MemoryRouter initialEntries={["/login"]}>
      <AuthProvider>
        <Routes>
          <Route path="/login" element={<LoginPage />} />
          <Route path="/dashboard" element={<p>Dashboard</p>} />
        </Routes>
      </AuthProvider>
    </MemoryRouter>
  );
});

it("stores the session and opens the dashboard", async () => {
  server.use(
    http.post("*/api/v1/auth/login", async ({ request }) => {
      expect(await request.json()).toEqual({ email: "ada@example.com", password: "password123" });
      return HttpResponse.json({ jwt: "jwt", refreshToken: "refresh", userInfo: { id: "u1" } });
    })
  );
  await signIn();
  expect(await screen.findByText("Dashboard")).toBeInTheDocument();
  expect(storage.token).toBe("jwt");
});

it("shows the server's message when sign-in is refused", async () => {
  server.use(
    http.post("*/api/v1/auth/login", () =>
      HttpResponse.json({ message: "Wrong email or password" }, { status: 401 })
    )
  );
  await signIn();
  expect(await screen.findByText("Wrong email or password")).toBeInTheDocument();
  expect(storage.token).toBeNull();
});
