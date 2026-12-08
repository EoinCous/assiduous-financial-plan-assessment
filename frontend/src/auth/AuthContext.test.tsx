import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { AuthProvider, useAuth } from "./AuthContext";
import { createAuthGateway, createTestSession } from "../test/authTestUtils";

function AuthProbe() {
  const { isLoading, user, signIn, signOut } = useAuth();
  return (
    <div>
      <span>{isLoading ? "Loading" : user?.email ?? "Signed out"}</span>
      <button onClick={() => void signIn("planner@example.com", "password")}>
        Sign in
      </button>
      <button onClick={() => void signOut()}>Sign out</button>
    </div>
  );
}

describe("AuthProvider", () => {
  it("restores the current session and unsubscribes on unmount", async () => {
    const auth = createAuthGateway(createTestSession());
    const { unmount } = render(
      <AuthProvider authClient={auth.gateway}>
        <AuthProbe />
      </AuthProvider>,
    );

    expect(await screen.findByText("planner@example.com")).toBeInTheDocument();
    expect(auth.listenerCount).toBe(1);

    unmount();
    expect(auth.listenerCount).toBe(0);
  });

  it("updates auth state immediately on sign-in and clears it on sign-out", async () => {
    const auth = createAuthGateway();
    render(
      <AuthProvider authClient={auth.gateway}>
        <AuthProbe />
      </AuthProvider>,
    );

    await screen.findByText("Signed out");
    fireEvent.click(screen.getByRole("button", { name: "Sign in" }));
    expect(await screen.findByText("planner@example.com")).toBeInTheDocument();

    fireEvent.click(screen.getByRole("button", { name: "Sign out" }));
    await waitFor(() => expect(screen.getByText("Signed out")).toBeInTheDocument());
  });
});
