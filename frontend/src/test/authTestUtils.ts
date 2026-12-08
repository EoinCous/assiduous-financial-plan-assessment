import type { Session, User } from "@supabase/supabase-js";
import { vi } from "vitest";
import type { AuthGateway } from "../auth/authTypes";

export function createTestUser(
  id = "user-1",
  email = "planner@example.com",
): User {
  return {
    id,
    app_metadata: {},
    user_metadata: {},
    aud: "authenticated",
    created_at: "2025-01-01T00:00:00.000Z",
    email,
    phone: "",
  };
}

export function createTestSession(user = createTestUser()): Session {
  return {
    access_token: "test-access-token",
    token_type: "bearer",
    expires_in: 3600,
    expires_at: 1893456000,
    refresh_token: "test-refresh-token",
    user,
  };
}

export function createAuthGateway(initialSession: Session | null = null) {
  const listeners = new Set<(session: Session | null) => void>();
  const gateway: AuthGateway = {
    getSession: vi.fn(async () => ({ session: initialSession, error: null })),
    onAuthStateChange: vi.fn((callback) => {
      listeners.add(callback);
      return {
        unsubscribe: () => listeners.delete(callback),
      };
    }),
    signInWithPassword: vi.fn(async () => ({
      session: createTestSession(),
      user: createTestUser(),
      error: null,
    })),
    signUp: vi.fn(async () => ({
      session: null,
      user: null,
      error: null,
    })),
    signOut: vi.fn(async () => {
      for (const listener of listeners) {
        listener(null);
      }
      return { error: null };
    }),
  };
  return {
    gateway,
    emitSession(session: Session | null) {
      for (const listener of listeners) {
        listener(session);
      }
    },
    get listenerCount() {
      return listeners.size;
    },
  };
}
