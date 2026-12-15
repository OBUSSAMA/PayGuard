// App shell: header (brand, merchant identity, environment, notifications, user menu) + sidebar navigation.
import { useEffect, useRef, useState } from "react";
import { NavLink, Outlet, useNavigate } from "react-router-dom";
import { Bell, Landmark, LayoutDashboard, CreditCard, LogOut, Moon, ScrollText, Settings, ShieldAlert, Sun, User } from "lucide-react";
import { useAuth } from "../auth";
import { api } from "../api";
import { Avatar, EnvBadge, RoleBadge, useToast } from "./ui.jsx";
import { Wordmark } from "./Logo.jsx";

const NAV = [
  ["/dashboard", "Dashboard", LayoutDashboard],
  ["/payments", "Payments", CreditCard],
  ["/fraud", "Fraud review", ShieldAlert],
  ["/reconciliation", "Reconciliation", Landmark],
  ["/notifications", "Notifications", Bell],
  ["/settings", "Settings", Settings],
  ["/audit", "Audit log", ScrollText, ["MERCHANT_ADMIN", "PLATFORM_ADMIN", "SUPPORT"]],
];

export default function Layout() {
  const { user, logout, can } = useAuth();
  const navigate = useNavigate();
  const toast = useToast();
  const [unread, setUnread] = useState(0);
  const [menu, setMenu] = useState(false);
  const [dark, setDark] = useState(() => localStorage.getItem("payguard.theme") === "dark");
  const last = useRef(null);

  useEffect(() => {
    document.documentElement.dataset.theme = dark ? "dark" : "light";
    localStorage.setItem("payguard.theme", dark ? "dark" : "light");
  }, [dark]);

  // Poll the unread counter; when it grows, show a toast with the newest notification.
  useEffect(() => {
    let alive = true;
    const tick = async () => {
      try {
        const { count } = await api("/api/notifications/unread-count");
        if (!alive) return;
        if (last.current !== null && count > last.current) {
          const page = await api("/api/notifications?size=1&unreadOnly=true");
          const n = page.items[0];
          if (n) toast(n.message || "", n.severity === "CRITICAL" ? "error" : n.severity === "WARNING" ? "warning" : "info", n.title);
        }
        last.current = count;
        setUnread(count);
      } catch { /* ignore polling errors */ }
    };
    tick();
    const id = setInterval(tick, 20000);
    return () => { alive = false; clearInterval(id); };
  }, [toast]);

  return (
    <div className="shell">
      <header className="topbar">
        <NavLink to="/dashboard" className="brand" aria-label="PayGuard home"><Wordmark size={20} /></NavLink>

        <div className="identity" aria-label="Merchant identity">
          <div className="merchant">
            <b>{user.merchantName}</b>
            <code>{user.merchantShortId}</code>
          </div>
          <EnvBadge env={user.environment} />
        </div>

        <div className="top-actions">
          <button className="icon-btn" onClick={() => setDark(!dark)} aria-label="Toggle dark mode">{dark ? <Sun size={18} /> : <Moon size={18} />}</button>
          <button className="icon-btn bell" onClick={() => navigate("/notifications")} aria-label={`Notifications, ${unread} unread`}>
            <Bell size={18} />{unread > 0 && <span className="dot">{unread > 9 ? "9+" : unread}</span>}
          </button>
          <div className="usermenu">
            <button className="user-btn" onClick={() => setMenu(!menu)} aria-expanded={menu}>
              <Avatar name={user.fullName} />
              <span className="user-text"><b>{user.fullName}</b><RoleBadge role={user.role} /></span>
            </button>
            {menu && (
              <div className="menu" onMouseLeave={() => setMenu(false)}>
                <div className="menu-head"><b>{user.fullName}</b><span>{user.email}</span></div>
                <button onClick={() => { setMenu(false); navigate("/settings"); }}><User size={15} /> Account settings</button>
                <button onClick={logout}><LogOut size={15} /> Sign out</button>
              </div>
            )}
          </div>
        </div>
      </header>

      <nav className="sidebar" aria-label="Main">
        {NAV.filter(([, , , roles]) => !roles || can(...roles)).map(([to, label, Icon]) => (
          <NavLink key={to} to={to} className={({ isActive }) => (isActive ? "on" : "")}>
            <Icon size={18} /> <span>{label}</span>
            {to === "/notifications" && unread > 0 && <em>{unread}</em>}
          </NavLink>
        ))}
        <div className="side-foot">
          <small>PayGuard · guided fintech simulation</small>
        </div>
      </nav>

      <main className="content"><Outlet /></main>
    </div>
  );
}
