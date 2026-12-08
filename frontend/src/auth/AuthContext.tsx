import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useState,
  type ReactNode,
} from "react";
import type { Session, User } from "@supabase/supabase-js";
import type { AuthGateway } from "./authTypes";
import {
  supabaseAuthGateway,
  supabaseConfigurationError,
} from "../services/supabase";

interface AuthContextValue {
  user: User | null;
  session: Session | null;
  isLoading: boolean;
  isConfigured: boolean;
  authError: Error | null;
  signIn(email: string, password: string): Promise<void>;
  signUp(email: string, password: string): Promise<Session | null>;
  signOut(): Promise<void>;
}

interface AuthProviderProps {
  children: ReactNode;
  authClient?: AuthGateway | null;
}

interface AuthState {
  user: User | null;
  session: Session | null;
  isLoading: boolean;
  authError: Error | null;
}

const AuthContext = createContext<AuthContextValue | null>(null);

export function AuthProvider({
  children,
  authClient = supabaseAuthGateway,
}: AuthProviderProps) {
  const [state, setState] = useState<AuthState>({
    user: null,
    session: null,
    isLoading: true,
    authError: null,
  });

  useEffect(() => {
    if (!authClient) {
      setState({
        user: null,
        session: null,
        isLoading: false,
        authError: new Error(
          supabaseConfigurationError ?? "Supabase authentication is unavailable.",
        ),
      });
      return;
    }

    let active = true;
    let authEventReceived = false;
    const subscription = authClient.onAuthStateChange((session) => {
      authEventReceived = true;
      if (active) {
        setState({
          user: session?.user ?? null,
          session,
          isLoading: false,
          authError: null,
        });
      }
    });

    void authClient
      .getSession()
      .then(({ session, error }) => {
        if (!active || authEventReceived) {
          return;
        }
        setState({
          user: error ? null : session?.user ?? null,
          session: error ? null : session,
          isLoading: false,
          authError: error,
        });
      })
      .catch((error: unknown) => {
        if (!active || authEventReceived) {
          return;
        }
        setState({
          user: null,
          session: null,
          isLoading: false,
          authError: error instanceof Error ? error : new Error("Session restoration failed."),
        });
      });

    return () => {
      active = false;
      subscription.unsubscribe();
    };
  }, [authClient]);

  const signIn = useCallback(
    async (email: string, password: string) => {
      if (!authClient) {
        throw new Error(supabaseConfigurationError ?? "Supabase authentication is unavailable.");
      }
      const { session, user, error } = await authClient.signInWithPassword({ email, password });
      if (error) {
        throw error;
      }
      if (!session || !user) {
        throw new Error("Sign-in did not return an authenticated session.");
      }
      setState({
        user,
        session,
        isLoading: false,
        authError: null,
      });
    },
    [authClient],
  );

  const signUp = useCallback(
    async (email: string, password: string) => {
      if (!authClient) {
        throw new Error(supabaseConfigurationError ?? "Supabase authentication is unavailable.");
      }
      const { session, user, error } = await authClient.signUp({ email, password });
      if (error) {
        throw error;
      }
      if (session && user) {
        setState({
          user,
          session,
          isLoading: false,
          authError: null,
        });
      }
      return session;
    },
    [authClient],
  );

  const signOut = useCallback(async () => {
    if (!authClient) {
      throw new Error(supabaseConfigurationError ?? "Supabase authentication is unavailable.");
    }
    const { error } = await authClient.signOut();
    if (error) {
      throw error;
    }
    setState({
      user: null,
      session: null,
      isLoading: false,
      authError: null,
    });
  }, [authClient]);

  const value = useMemo<AuthContextValue>(
    () => ({
      ...state,
      isConfigured: authClient !== null,
      signIn,
      signUp,
      signOut,
    }),
    [authClient, signIn, signOut, signUp, state],
  );

  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>;
}

export function useAuth(): AuthContextValue {
  const context = useContext(AuthContext);
  if (!context) {
    throw new Error("useAuth must be used within AuthProvider.");
  }
  return context;
}
