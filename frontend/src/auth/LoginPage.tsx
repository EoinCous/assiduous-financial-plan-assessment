import { useState, type FormEvent } from "react";
import { Navigate, useLocation, useNavigate } from "react-router-dom";
import LoadingScreen from "../components/LoadingScreen";
import { useAuth } from "./AuthContext";

interface LoginLocationState {
  from?: {
    pathname?: string;
  };
}

export default function LoginPage() {
  const { authError, isConfigured, isLoading, signIn, signUp, user } = useAuth();
  const location = useLocation();
  const navigate = useNavigate();
  const redirectPath =
    (location.state as LoginLocationState | null)?.from?.pathname ?? "/";
  const [isSignUp, setIsSignUp] = useState(false);
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [notice, setNotice] = useState<string | null>(null);

  if (isLoading) {
    return <LoadingScreen message="Restoring your session…" />;
  }
  if (user) {
    return <Navigate to={redirectPath} replace />;
  }

  async function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSubmitting(true);
    setErrorMessage(null);
    setNotice(null);

    try {
      if (isSignUp) {
        const session = await signUp(email.trim(), password);
        if (session) {
          navigate(redirectPath, { replace: true });
        } else {
          setNotice("Check your email to confirm your account, then sign in.");
        }
      } else {
        await signIn(email.trim(), password);
        navigate(redirectPath, { replace: true });
      }
    } catch (error) {
      setErrorMessage(
        error instanceof Error ? error.message : "Authentication could not be completed.",
      );
    } finally {
      setSubmitting(false);
    }
  }

  return (
    <main className="auth-page">
      <section className="auth-panel" aria-labelledby="auth-heading">
        <div className="auth-brand" aria-label="Assiduous">
          <div className="brand-mark" aria-hidden="true">
            <span />
            <span />
            <span />
          </div>
          <span className="brand-name">assiduous</span>
        </div>
        <div className="auth-heading">
          <span className="eyebrow">
            <span className="eyebrow-line" />
            YOUR PLANNING WORKSPACE
          </span>
          <h1 id="auth-heading">{isSignUp ? "Create your account" : "Welcome back"}</h1>
          <p>
            {isSignUp
              ? "Create an account to begin your financial planning workspace."
              : "Sign in to continue to your financial planning workspace."}
          </p>
        </div>

        {authError && (
          <p className="form-message form-message-error" role="alert">
            {authError.message}
          </p>
        )}
        {errorMessage && (
          <p className="form-message form-message-error" role="alert">
            {errorMessage}
          </p>
        )}
        {notice && (
          <p className="form-message form-message-success" role="status">
            {notice}
          </p>
        )}

        <form className="auth-form" onSubmit={handleSubmit}>
          <label htmlFor="auth-email">Email</label>
          <input
            id="auth-email"
            autoComplete="email"
            autoFocus
            type="email"
            value={email}
            onChange={(event) => setEmail(event.target.value)}
            required
            disabled={!isConfigured || submitting}
          />
          <label htmlFor="auth-password">Password</label>
          <input
            id="auth-password"
            autoComplete={isSignUp ? "new-password" : "current-password"}
            type="password"
            value={password}
            onChange={(event) => setPassword(event.target.value)}
            required
            disabled={!isConfigured || submitting}
          />
          <button
            className="primary-button auth-submit"
            type="submit"
            disabled={!isConfigured || submitting}
          >
            {submitting
              ? "Please wait…"
              : isSignUp
                ? "Create account"
                : "Sign in"}
          </button>
        </form>

        <p className="auth-mode-switch">
          {isSignUp ? "Already have an account?" : "New to Assiduous?"}{" "}
          <button
            className="text-button"
            type="button"
            onClick={() => {
              setIsSignUp(!isSignUp);
              setErrorMessage(null);
              setNotice(null);
            }}
            disabled={!isConfigured || submitting}
          >
            {isSignUp ? "Sign in" : "Create an account"}
          </button>
        </p>
      </section>
    </main>
  );
}
