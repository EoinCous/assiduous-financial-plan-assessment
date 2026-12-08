import { createClient, type SupabaseClient } from "@supabase/supabase-js";
import type { AuthGateway } from "../auth/authTypes";

const supabaseUrl = import.meta.env.VITE_SUPABASE_URL?.trim() ?? "";
const supabaseAnonKey = import.meta.env.VITE_SUPABASE_PUBLISHABLE_KEY?.trim() ?? "";

function isValidSupabaseUrl(value: string): boolean {
  try {
    const url = new URL(value);
    return (url.protocol === "https:" || url.protocol === "http:") && url.host.length > 0;
  } catch {
    return false;
  }
}

export const supabaseConfigurationError =
  !supabaseUrl || !supabaseAnonKey
    ? "Configure VITE_SUPABASE_URL and VITE_SUPABASE_PUBLISHABLE_KEY to enable authentication."
    : !isValidSupabaseUrl(supabaseUrl)
      ? "VITE_SUPABASE_URL must be a valid HTTP or HTTPS URL."
      : null;

export const supabaseClient: SupabaseClient | null = supabaseConfigurationError
  ? null
  : createClient(supabaseUrl, supabaseAnonKey, {
      auth: {
        autoRefreshToken: true,
        detectSessionInUrl: true,
        persistSession: true,
      },
    });

export const supabaseAuthGateway: AuthGateway | null = supabaseClient
  ? {
      async getSession() {
        const { data, error } = await supabaseClient.auth.getSession();
        return { session: data.session, error };
      },
      onAuthStateChange(callback) {
        const {
          data: { subscription },
        } = supabaseClient.auth.onAuthStateChange((_event, session) => callback(session));
        return subscription;
      },
      async signInWithPassword(credentials) {
        const { data, error } = await supabaseClient.auth.signInWithPassword(credentials);
        return { session: data.session, user: data.user, error };
      },
      async signUp(credentials) {
        const { data, error } = await supabaseClient.auth.signUp(credentials);
        return { session: data.session, user: data.user, error };
      },
      async signOut() {
        const { error } = await supabaseClient.auth.signOut({ scope: "local" });
        return { error };
      },
    }
  : null;
