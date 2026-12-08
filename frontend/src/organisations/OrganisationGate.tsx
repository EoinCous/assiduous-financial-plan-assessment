import { useState, type FormEvent } from "react";
import { LogOut, Plus } from "lucide-react";
import { Outlet } from "react-router-dom";
import { useAuth } from "../auth/AuthContext";
import LoadingScreen from "../components/LoadingScreen";
import { ApiError } from "../services/api";
import { useOrganisations } from "./OrganisationContext";

export default function OrganisationGate() {
  const { error, isLoading, organisations, refresh } = useOrganisations();

  if (isLoading) {
    return <LoadingScreen message="Loading your organisations…" />;
  }
  if (error) {
    return (
      <main className="organisation-page">
        <section className="organisation-panel">
          <div className="eyebrow">
            <span className="eyebrow-line" />
            WORKSPACE
          </div>
          <h1>Your organisations could not be loaded</h1>
          <p className="form-message form-message-error" role="alert">
            {error.message}
          </p>
          {error instanceof ApiError && error.correlationId && (
            <p className="correlation-id">Reference: {error.correlationId}</p>
          )}
          <button className="primary-button" type="button" onClick={() => void refresh()}>
            Try again
          </button>
        </section>
      </main>
    );
  }
  if (organisations.length === 0) {
    return <OrganisationSetupPage />;
  }
  return <Outlet />;
}

function OrganisationSetupPage() {
  const { signOut } = useAuth();
  const { createOrganisation } = useOrganisations();
  const [name, setName] = useState("");
  const [submitting, setSubmitting] = useState(false);
  const [signingOut, setSigningOut] = useState(false);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [correlationId, setCorrelationId] = useState<string | null>(null);

  async function handleCreate(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setSubmitting(true);
    setErrorMessage(null);
    setCorrelationId(null);
    try {
      await createOrganisation(name.trim());
    } catch (error) {
      setErrorMessage(
        error instanceof Error ? error.message : "The organisation could not be created.",
      );
      if (error instanceof ApiError) {
        setCorrelationId(error.correlationId);
      }
    } finally {
      setSubmitting(false);
    }
  }

  async function handleSignOut() {
    setSigningOut(true);
    try {
      await signOut();
    } catch (error) {
      setErrorMessage(error instanceof Error ? error.message : "Sign-out failed.");
    } finally {
      setSigningOut(false);
    }
  }

  return (
    <main className="organisation-page">
      <section className="organisation-panel" aria-labelledby="organisation-heading">
        <div className="auth-brand" aria-label="Assiduous">
          <div className="brand-mark" aria-hidden="true">
            <span />
            <span />
            <span />
          </div>
          <span className="brand-name">assiduous</span>
        </div>
        <div className="eyebrow">
          <span className="eyebrow-line" />
          WORKSPACE
        </div>
        <h1 id="organisation-heading">Create your organisation</h1>
        <p>
          You do not belong to an organisation yet. Create one to start your
          financial planning workspace.
        </p>
        {errorMessage && (
          <p className="form-message form-message-error" role="alert">
            {errorMessage}
          </p>
        )}
        {correlationId && (
          <p className="correlation-id">Reference: {correlationId}</p>
        )}
        <form className="organisation-form" onSubmit={handleCreate}>
          <label htmlFor="organisation-name">Organisation name</label>
          <input
            id="organisation-name"
            autoFocus
            value={name}
            onChange={(event) => setName(event.target.value)}
            maxLength={255}
            required
            disabled={submitting}
          />
          <button className="primary-button" type="submit" disabled={submitting}>
            <Plus size={16} />
            {submitting ? "Creating…" : "Create organisation"}
          </button>
        </form>
        <button
          className="text-button organisation-signout"
          type="button"
          onClick={() => void handleSignOut()}
          disabled={signingOut}
        >
          <LogOut size={15} />
          {signingOut ? "Signing out…" : "Sign out"}
        </button>
      </section>
    </main>
  );
}
