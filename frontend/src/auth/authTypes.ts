import type { Session, User } from "@supabase/supabase-js";

export interface AuthResult {
  session: Session | null;
  user: User | null;
  error: Error | null;
}

export interface AuthGateway {
  getSession(): Promise<{ session: Session | null; error: Error | null }>;
  onAuthStateChange(callback: (session: Session | null) => void): {
    unsubscribe(): void;
  };
  signInWithPassword(credentials: {
    email: string;
    password: string;
  }): Promise<AuthResult>;
  signUp(credentials: { email: string; password: string }): Promise<AuthResult>;
  signOut(): Promise<{ error: Error | null }>;
}
