import { useEffect, useState } from "react";
import { Search } from "lucide-react";
import { api, qs } from "../api";
import { Card, EmptyState, ErrorState, PageHeader, Pagination, RoleBadge, SkeletonRows, dateTime, useLoad } from "../components/ui.jsx";

export default function Audit() {
  const [page, setPage] = useState(0);
  const [q, setQ] = useState("");
  const [query, setQuery] = useState("");
  useEffect(() => { const t = setTimeout(() => { setQuery(q); setPage(0); }, 300); return () => clearTimeout(t); }, [q]);
  const { data, loading, error, reload } = useLoad(() => api("/api/audit-logs" + qs({ page, size: 15, q: query })), [page, query]);

  return (
    <>
      <PageHeader title="Audit log" subtitle="Who did what, when and from where. Entries cannot be edited." />
      <Card>
        <div className="filters"><label className="search"><Search size={16} /><input placeholder="Search by user or details" value={q} onChange={(e) => setQ(e.target.value)} /></label></div>
        {error ? <ErrorState error={error} onRetry={reload} /> : loading && !data ? <SkeletonRows rows={8} /> : data.items.length === 0 ? <EmptyState title="No entries" /> : (
          <>
            <div className="table-wrap">
              <table className="table static">
                <thead><tr><th>When</th><th>Who</th><th>Action</th><th>Details</th><th>IP</th></tr></thead>
                <tbody>
                  {data.items.map((a) => (
                    <tr key={a.id}>
                      <td className="muted nowrap">{dateTime(a.createdAt)}</td>
                      <td><b>{a.actorEmail}</b><small><RoleBadge role={a.actorRole} /></small></td>
                      <td><span className="action">{a.action}</span></td>
                      <td className="details">{a.details || "-"}<small className="mono">{a.correlationId?.slice(0, 8)}</small></td>
                      <td className="mono muted">{a.ip || "-"}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <Pagination page={data.page} totalPages={data.totalPages} total={data.total} onChange={setPage} />
          </>
        )}
      </Card>
    </>
  );
}
