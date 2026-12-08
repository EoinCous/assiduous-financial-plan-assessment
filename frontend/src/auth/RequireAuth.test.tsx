import { act, render, screen } from "@testing-library/react";
import { MemoryRouter, Route, Routes } from "react-router-dom";
import { describe, expect, it } from "vitest";
import { AuthProvider } from "./AuthContext";
import RequireAuth from "./RequireAuth";
import { createAuthGateway, createTestSession } from "../test/authTestUtils";
import type { AuthGateway } from "./authTypes";

function renderProtectedApp(authClient: AuthGateway) {
  return render(
    <AuthProvider authClient={authClient}>
      <MemoryRouter initialEntries={["/"]}>
        <Routes>
          <Route path="/login" element={<p>Login page</p>} />
          <Route element={<RequireAuth />}>
            <Route path="/" element={<p>Protected page</p>} />
          </Route>
        </Routes>
      </MemoryRouter>
    </AuthProvider>,
  );
}

describe("RequireAuth", () => {
  it("shows loading until session restoration completes, then redirects signed-out users", async () => {
    let resolveSession!: (result: {
      session: null;
      error: null;
    }) => void;
    const auth = createAuthGateway();
    auth.gateway.getSession = () =>
      new Promise((resolve) => {
        resolveSession = resolve;
      });

    renderProtectedApp(auth.gateway);
    expect(screen.getByText("Restoring your session…")).toBeInTheDocument();
    expect(screen.queryByText("Protected page")).not.toBeInTheDocument();

    await act(async () => {
      resolveSession({ session: null, error: null });
    });

    expect(await screen.findByText("Login page")).toBeInTheDocument();
  });

  it("renders protected content after restoring an authenticated session", async () => {
    const auth = createAuthGateway(createTestSession());
    renderProtectedApp(auth.gateway);
    expect(await screen.findByText("Protected page")).toBeInTheDocument();
  });
});
