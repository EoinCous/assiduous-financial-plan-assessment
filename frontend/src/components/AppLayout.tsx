import { useEffect, useState } from "react";
import {
  ArrowUpRight,
  Bell,
  ChevronDown,
  Command,
  Menu,
  PanelLeftClose,
  X,
} from "lucide-react";
import { NavLink, Outlet, useLocation } from "react-router-dom";
import { fetchHealth } from "../services/api";
import { navigationItems } from "../routes";

export default function AppLayout() {
  const [menuOpen, setMenuOpen] = useState(false);
  const [apiOnline, setApiOnline] = useState<boolean | null>(null);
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

        <button className="workspace-switcher">
          <span className="workspace-avatar">W</span>
          <span className="workspace-copy">
            <span className="workspace-caption">WORKSPACE</span>
            <span className="workspace-name">Financial plan</span>
          </span>
          <ChevronDown size={16} className="muted-icon" />
        </button>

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
          <button className="account-row">
            <span className="account-avatar">A</span>
            <span className="account-copy">
              <span className="account-name">Your account</span>
              <span className="account-caption">Personal workspace</span>
            </span>
            <PanelLeftClose size={17} className="muted-icon" />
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
            <button className="topbar-avatar" aria-label="Account menu">
              A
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
