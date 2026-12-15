import { useState } from "react";
import { AlertOctagon, AlertTriangle, BellRing, CheckCheck, Info } from "lucide-react";
import { useNavigate } from "react-router-dom";
import { api, qs } from "../api";
import { Card, EmptyState, ErrorState, PageHeader, Pagination, SkeletonRows, Tabs, ago, useLoad } from "../components/ui.jsx";

const ICON = { INFO: <Info size={18} />, WARNING: <AlertTriangle size={18} />, CRITICAL: <AlertOctagon size={18} /> };

export default function Notifications() {
  const navigate = useNavigate();
  const [tab, setTab] = useState("all");
  const [page, setPage] = useState(0);
  const { data, loading, error, reload } = useLoad(() => api("/api/notifications" + qs({ page, size: 12, unreadOnly: tab === "unread" })), [tab, page]);

  const open = async (n) => {
    if (!n.read) { await api(`/api/notifications/${n.id}/read`, { method: "POST" }).catch(() => {}); reload(); }
    if (n.link) navigate(n.link.replace("#", ""));
  };
  const readAll = async () => { await api("/api/notifications/read-all", { method: "POST" }); reload(); };

  return (
    <>
      <PageHeader title="Notifications" subtitle="Payment events and fraud alerts for your role. E-mail delivery is simulated (logged on the server)."
        actions={<button className="btn" onClick={readAll}><CheckCheck size={15} /> Mark all as read</button>} />
      <Card>
        <Tabs value={tab} onChange={(t) => { setTab(t); setPage(0); }} tabs={[["all", "All"], ["unread", "Unread"]]} />
        {error ? <ErrorState error={error} onRetry={reload} /> : loading && !data ? <SkeletonRows rows={5} /> : data.items.length === 0 ? (
          <EmptyState icon={<BellRing size={28} />} title="You're all caught up" text="New payment events and fraud alerts will show up here." />
        ) : (
          <>
            <ul className="notes">
              {data.items.map((n) => (
                <li key={n.id} className={`${n.read ? "read" : "unread"} ${n.severity.toLowerCase()}`}>
                  <button onClick={() => open(n)}>
                    <span className="note-icon">{ICON[n.severity]}</span>
                    <span className="note-body"><b>{n.title}</b><small>{n.message}</small></span>
                    <time>{ago(n.createdAt)}</time>
                    {!n.read && <i className="unread-dot" aria-label="unread" />}
                  </button>
                </li>
              ))}
            </ul>
            <Pagination page={data.page} totalPages={data.totalPages} total={data.total} onChange={setPage} />
          </>
        )}
      </Card>
    </>
  );
}
