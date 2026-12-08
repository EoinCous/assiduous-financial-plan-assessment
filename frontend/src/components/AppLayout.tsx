import { useEffect, useState } from "react";
import {
  ArrowUpRight,
  Bell,
  ChevronDown,
  Command,
  LogOut,
  Menu,
  X,
} from "lucide-react";
import { NavLink, Outlet, useLocation } from "react-router-dom";
import { useAuth } from "../auth/AuthContext";
import { useOrganisations } from "../organisations/OrganisationContext";
import { fetchHealth } from "../services/api";
import { navigationItems } from "../routes";

export default function AppLayout() {
  const [menuOpen, setMenuOpen] = useState(false);
  const [apiOnline, setApiOnline] = useState<boolean | null>(null);
  const [signingOut, setSigningOut] = useState(false);
  const [signOutError, setSignOutError] = useState<string | null>(null);
  const { signOut, user } = useAuth();
  const {
    organisations,
    selectedOrganisation,
    selectOrganisation,
  } = useOrganisations();
  const location = useLocation();
  const currentPage =
    navigationItems.find((item) => item.path === location.pathname) ??
    navigationItems[0];

  useEffect(() => {
    let active = true;

    fetchHealth()
      .then(() => active && setApiOnline(true))
      .catch(() => active && setApiOnline(false));

    return () => {
      active = false;
    };
  }, []);

  useEffect(() => {
    setMenuOpen(false);
  }, [location.pathname]);

  async function handleSignOut() {
    setSigningOut(true);
    setSignOutError(null);
    try {
      await signOut();
    } catch (error) {
      setSignOutError(error instanceof Error ? error.message : "Sign-out failed.");
    } finally {
      setSigningOut(false);
    }
  }

  const organisationInitial =
    selectedOrganisation?.name.trim().charAt(0).toUpperCase() || "W";
  const userInitial = user?.email?.trim().charAt(0).toUpperCase() || "U";

  return (
    <div className="app-shell">
      {menuOpen && (
        <button
          aria-label="Close navigation"
          className="sidebar-backdrop"
          onClick={() => setMenuOpen(false)}
        />
      )}
      <aside className={`sidebar${menuOpen ? " sidebar-open" : ""}`}>
        <div className="brand">
          <div className="brand-mark" aria-hidden="true">
            <span />
            <span />
            <span />
          </div>
          <span className="brand-name">assiduous</span>
          <button
            aria-label="Close navigation"
            className="icon-button sidebar-close"
            onClick={() => setMenuOpen(false)}
          >
            <X size={18} />
          </button>
        </div>

        <div className="workspace-switcher">
          <span className="workspace-avatar">{organisationInitial}</span>
          <span className="workspace-copy">
            <span className="workspace-caption">WORKSPACE</span>
            {organisations.length > 1 ? (
              <select
                aria-label="Select organisation"
                className="workspace-select"
                value={selectedOrganisation?.id ?? ""}
                onChange={(event) => selectOrganisation(event.target.value)}
              >
                {organisations.map((organisation) => (
                  <option key={organisation.id} value={organisation.id}>
                    {organisation.name}
                  </option>
                ))}
              </select>
            ) : (
              <span className="workspace-name">
                {selectedOrganisation?.name ?? "Workspace"}
              </span>
            )}
          </span>
          {organisations.length > 1 && (
            <ChevronDown size={16} className="muted-icon" aria-hidden="true" />
          )}
        </div>

        <nav className="primary-nav" aria-label="Main navigation">
          <span className="nav-section-label">WORKSPACE</span>
          {navigationItems.map((item) => {
            const Icon = item.icon;
            return (
              <NavLink
                key={item.path}
                to={item.path}
                end={item.path === "/"}
                className={({ isActive }) =>
                  `nav-link${isActive ? " nav-link-active" : ""}`
                }
              >
                <Icon size={18} strokeWidth={1.8} />
                <span>{item.label}</span>
              </NavLink>
            );
          })}
        </nav>

        <div className="sidebar-bottom">
          <div className="sidebar-help">
            <div className="help-icon">
              <Command size={17} />
            </div>
            <div>
              <span className="help-title">A clearer view ahead</span>
              <span className="help-caption">Your planning journey starts here.</span>
            </div>
            <ArrowUpRight size={15} className="muted-icon" />
          </div>
          <div className="sidebar-divider" />
          {signOutError && (
            <p className="sidebar-error" role="alert">
              {signOutError}
            </p>
          )}
          <button
            className="account-row"
            type="button"
            onClick={() => void handleSignOut()}
            disabled={signingOut}
          >
            <span className="account-avatar">{userInitial}</span>
            <span className="account-copy">
              <span className="account-name">{user?.email ?? "Your account"}</span>
              <span className="account-caption">{signingOut ? "Signing out…" : "Sign out"}</span>
            </span>
            <LogOut size={16} className="muted-icon" />
          </button>
        </div>
      </aside>

      <div className="main-column">
        <header className="topbar">
          <div className="topbar-left">
            <button
              aria-label="Open navigation"
              className="icon-button menu-button"
              onClick={() => setMenuOpen(true)}
            >
              <Menu size={20} />
            </button>
            <div className="breadcrumbs">
              <span>Workspace</span>
              <span className="breadcrumb-separator">/</span>
              <span className="breadcrumb-current">{currentPage.label}</span>
            </div>
          </div>
          <div className="topbar-actions">
            <div
              className={`api-status${apiOnline === true ? " api-status-online" : ""}${apiOnline === false ? " api-status-offline" : ""}`}
              role="status"
              aria-live="polite"
            >
              <span className="api-status-dot" />
              <span>
                {apiOnline === null
                  ? "Connecting"
                  : apiOnline
                    ? "API connected"
                    : "API unavailable"}
              </span>
            </div>
            <div className="topbar-divider" />
            <button aria-label="Notifications" className="icon-button">
              <Bell size={18} />
              <span className="notification-dot" />
            </button>
            <button
              className="topbar-avatar"
              aria-label={`Signed in as ${user?.email ?? "user"}`}
              type="button"
            >
              {userInitial}
            </button>
          </div>
        </header>
        <main className="page-content">
          <Outlet />
        </main>
      </div>
    </div>
  );
}
