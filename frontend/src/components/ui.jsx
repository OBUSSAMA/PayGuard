// Small design-system: toasts, badges, skeletons, drawer, modal, gauge, pagination, formatters.
import { createContext, useCallback, useContext, useEffect, useRef, useState } from "react";
import { AlertTriangle, CheckCircle2, ChevronLeft, ChevronRight, Info, Inbox, RefreshCw, X, XCircle } from "lucide-react";

// ---------- formatters ----------
export const money = (amount, currency = "USD") =>
  new Intl.NumberFormat("en-US", { style: "currency", currency }).format(Number(amount ?? 0));
export const dateTime = (iso) => (iso ? new Date(iso).toLocaleString("en-GB", { dateStyle: "medium", timeStyle: "short" }) : "-");
export const dateOnly = (iso) => (iso ? new Date(iso).toLocaleDateString("en-GB", { dateStyle: "medium" }) : "-");
export const pct = (n) => `${(Number(n || 0) * 100).toFixed(1)}%`;
export const initials = (name = "") => name.split(/[\s-]+/).filter(Boolean).slice(0, 2).map((s) => s[0].toUpperCase()).join("");
export const roleLabel = (r = "") => r.replace(/_/g, " ").toLowerCase().replace(/\b\w/g, (c) => c.toUpperCase());
export const ago = (iso) => {
  const s = Math.max(1, Math.round((Date.now() - new Date(iso).getTime()) / 1000));
  if (s < 60) return `${s}s ago`;
  if (s < 3600) return `${Math.round(s / 60)}m ago`;
  if (s < 86400) return `${Math.round(s / 3600)}h ago`;
  return `${Math.round(s / 86400)}d ago`;
};

// ---------- toasts ----------
const ToastContext = createContext(null);
export const useToast = () => useContext(ToastContext);

export function ToastProvider({ children }) {
  const [items, setItems] = useState([]);
  const push = useCallback((message, kind = "info", title) => {
    const id = Math.random().toString(36).slice(2);
    setItems((x) => [...x, { id, message, kind, title }]);
    setTimeout(() => setItems((x) => x.filter((t) => t.id !== id)), 5000);
  }, []);
  const icon = { success: <CheckCircle2 size={18} />, error: <XCircle size={18} />, warning: <AlertTriangle size={18} />, info: <Info size={18} /> };
  return (
    <ToastContext.Provider value={push}>
      {children}
      <div className="toasts" role="status" aria-live="polite">
        {items.map((t) => (
          <div key={t.id} className={`toast ${t.kind}`}>
            {icon[t.kind]}
            <div><b>{t.title || ""}</b><span>{t.message}</span></div>
            <button onClick={() => setItems((x) => x.filter((i) => i.id !== t.id))} aria-label="Dismiss"><X size={14} /></button>
          </div>
        ))}
      </div>
    </ToastContext.Provider>
  );
}

// ---------- badges ----------
const STATUS_TONE = { CAPTURED: "success", AUTHORIZED: "info", PENDING: "warning", CREATED: "neutral", FAILED: "danger", REFUNDED: "violet", CANCELLED: "neutral",
  MATCHED: "success", UNMATCHED: "warning", DISCREPANCY: "danger", APPROVED: "success", BLOCKED: "danger", NOT_REQUIRED: "neutral" };
export const Badge = ({ tone = "neutral", children, dot }) => (
  <span className={`badge ${tone}`}>{dot && <i />}{children}</span>
);
export const StatusBadge = ({ status }) => <Badge tone={STATUS_TONE[status] || "neutral"} dot>{status}</Badge>;

export const DECISION_TONE = { APPROVE: "success", REVIEW: "warning", BLOCK: "danger" };
export const DecisionBadge = ({ decision }) => decision ? <Badge tone={DECISION_TONE[decision]}>{decision}</Badge> : <span className="muted">-</span>;
export const RiskChip = ({ score, decision }) =>
  score == null ? <span className="muted">-</span> : <span className={`risk ${DECISION_TONE[decision]}`}>{Number(score).toFixed(2)}</span>;

export const EnvBadge = ({ env }) => <span className={`env ${env === "PRODUCTION" ? "prod" : "sandbox"}`}>{env}</span>;
export const RoleBadge = ({ role }) => <span className="role-badge">{roleLabel(role)}</span>;
export const Avatar = ({ name, size = 36 }) => <span className="avatar" style={{ width: size, height: size, fontSize: size * 0.38 }}>{initials(name)}</span>;

// ---------- layout helpers ----------
export const Card = ({ title, action, children, className = "" }) => (
  <section className={`card ${className}`}>
    {(title || action) && <header className="card-head"><h3>{title}</h3>{action}</header>}
    {children}
  </section>
);

export const PageHeader = ({ title, subtitle, actions }) => (
  <div className="page-head">
    <div><h1>{title}</h1>{subtitle && <p>{subtitle}</p>}</div>
    <div className="page-actions">{actions}</div>
  </div>
);

export const Skeleton = ({ h = 16, w = "100%", r = 8 }) => <div className="skeleton" style={{ height: h, width: w, borderRadius: r }} />;
export const SkeletonRows = ({ rows = 5 }) => (
  <div className="skeleton-rows">{Array.from({ length: rows }).map((_, i) => <Skeleton key={i} h={46} />)}</div>
);

export function EmptyState({ title, text, action, icon }) {
  return (
    <div className="empty">
      <div className="empty-art">{icon || <Inbox size={28} />}</div>
      <h4>{title}</h4>
      {text && <p>{text}</p>}
      {action}
    </div>
  );
}

export function ErrorState({ error, onRetry }) {
  return (
    <div className="empty error-state" role="alert">
      <div className="empty-art danger"><AlertTriangle size={28} /></div>
      <h4>Something went wrong</h4>
      <p>{error?.message || "Unexpected error"}{error?.correlationId ? ` (ref ${error.correlationId.slice(0, 8)})` : ""}</p>
      {onRetry && <button className="btn" onClick={onRetry}><RefreshCw size={15} /> Try again</button>}
    </div>
  );
}

// useLoad(fn, deps) -> { data, loading, error, reload }
export function useLoad(fn, deps = []) {
  const [state, setState] = useState({ data: null, loading: true, error: null });
  const run = useCallback(() => {
    setState((s) => ({ ...s, loading: true, error: null }));
    fn().then((data) => setState({ data, loading: false, error: null })).catch((error) => setState({ data: null, loading: false, error }));
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, deps);
  useEffect(() => { run(); }, [run]);
  return { ...state, reload: run };
}

// ---------- overlays ----------
function useEscape(onClose) {
  useEffect(() => {
    const h = (e) => e.key === "Escape" && onClose();
    addEventListener("keydown", h);
    return () => removeEventListener("keydown", h);
  }, [onClose]);
}

export function Modal({ title, onClose, children, width = 520 }) {
  useEscape(onClose);
  return (
    <div className="overlay" onMouseDown={(e) => e.target === e.currentTarget && onClose()}>
      <div className="modal" style={{ maxWidth: width }} role="dialog" aria-modal="true" aria-label={title}>
        <header><h3>{title}</h3><button className="icon-btn" onClick={onClose} aria-label="Close"><X size={18} /></button></header>
        <div className="modal-body">{children}</div>
      </div>
    </div>
  );
}

export function Drawer({ title, subtitle, onClose, children }) {
  useEscape(onClose);
  return (
    <div className="overlay drawer-overlay" onMouseDown={(e) => e.target === e.currentTarget && onClose()}>
      <aside className="drawer" role="dialog" aria-modal="true" aria-label={title}>
        <header>
          <div><h3>{title}</h3>{subtitle && <p>{subtitle}</p>}</div>
          <button className="icon-btn" onClick={onClose} aria-label="Close"><X size={18} /></button>
        </header>
        <div className="drawer-body">{children}</div>
      </aside>
    </div>
  );
}

export function Pagination({ page, totalPages, total, onChange }) {
  if (!totalPages || totalPages <= 1) return total != null ? <div className="pager"><span>{total} result{total === 1 ? "" : "s"}</span></div> : null;
  return (
    <div className="pager">
      <span>{total} results · page {page + 1} of {totalPages}</span>
      <div>
        <button className="icon-btn" disabled={page === 0} onClick={() => onChange(page - 1)} aria-label="Previous page"><ChevronLeft size={18} /></button>
        <button className="icon-btn" disabled={page + 1 >= totalPages} onClick={() => onChange(page + 1)} aria-label="Next page"><ChevronRight size={18} /></button>
      </div>
    </div>
  );
}

export function Tabs({ tabs, value, onChange }) {
  return (
    <div className="tabs" role="tablist">
      {tabs.map(([id, label, count]) => (
        <button key={id} role="tab" aria-selected={value === id} className={value === id ? "on" : ""} onClick={() => onChange(id)}>
          {label}{count != null && <em>{count}</em>}
        </button>
      ))}
    </div>
  );
}

// ---------- risk gauge (0..1, three colour bands) ----------
export function Gauge({ score = 0, size = 220 }) {
  const cx = 100, cy = 100, r = 80;
  const pt = (v, rad = r) => { const a = Math.PI * (1 - v); return [cx + rad * Math.cos(a), cy - rad * Math.sin(a)]; };
  const arc = (a, b, color) => {
    const [x1, y1] = pt(a), [x2, y2] = pt(b);
    return <path d={`M ${x1} ${y1} A ${r} ${r} 0 0 1 ${x2} ${y2}`} stroke={color} strokeWidth="16" fill="none" strokeLinecap="butt" />;
  };
  const [nx, ny] = pt(Math.min(Math.max(score, 0), 1), 64);
  const color = score < 0.3 ? "var(--success)" : score < 0.7 ? "var(--warning)" : "var(--danger)";
  return (
    <svg viewBox="0 0 200 124" width={size} role="img" aria-label={`Risk score ${Number(score).toFixed(2)} out of 1`}>
      {arc(0, 0.3, "var(--success)")}{arc(0.3, 0.7, "var(--warning)")}{arc(0.7, 1, "var(--danger)")}
      <line x1={cx} y1={cy} x2={nx} y2={ny} stroke="var(--text)" strokeWidth="4" strokeLinecap="round" />
      <circle cx={cx} cy={cy} r="7" fill="var(--text)" />
      <text x="100" y="86" textAnchor="middle" fontSize="26" fontWeight="700" fill={color} dy="24">{Number(score).toFixed(2)}</text>
    </svg>
  );
}

// Copy-to-clipboard mono chip for ids
export function IdChip({ value }) {
  const toast = useToast();
  const ref = useRef(null);
  if (!value) return <span className="muted">-</span>;
  return (
    <button ref={ref} className="idchip" title="Click to copy" onClick={() => { navigator.clipboard?.writeText(value); toast("Copied to clipboard", "success"); }}>
      {value.length > 22 ? value.slice(0, 10) + "…" + value.slice(-6) : value}
    </button>
  );
}
