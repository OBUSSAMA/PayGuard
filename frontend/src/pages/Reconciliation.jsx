import { useState } from "react";
import { Play } from "lucide-react";
import { api, qs } from "../api";
import { useAuth } from "../auth";
import {
  Card, EmptyState, ErrorState, Modal, PageHeader, Pagination, SkeletonRows, StatusBadge, Tabs, dateOnly, dateTime, money, useLoad, useToast,
} from "../components/ui.jsx";

export default function Reconciliation() {
  const { can } = useAuth();
  const toast = useToast();
  const [status, setStatus] = useState("");
  const [page, setPage] = useState(0);
  const [open, setOpen] = useState(null);
  const [running, setRunning] = useState(false);

  const counts = useLoad(() => api("/api/reconciliation/counts"), []);
  const settlements = useLoad(() => api("/api/settlements?size=6"), []);
  const records = useLoad(() => api("/api/reconciliation" + qs({ page, size: 10, status })), [page, status]);

  const run = async () => {
    setRunning(true);
    try {
      const r = await api("/api/reconciliation/run", { method: "POST" });
      toast(`${r.settlementsCreated} settlement(s): ${r.matched} matched, ${r.discrepancies} discrepancies, ${r.unmatched} unmatched`, r.discrepancies + r.unmatched ? "warning" : "success", "Reconciliation finished");
      counts.reload(); settlements.reload(); records.reload();
    } catch (e) { toast(e.message, "error"); } finally { setRunning(false); }
  };

  const c = counts.data;
  return (
    <>
      <PageHeader title="Reconciliation" subtitle="Captured payments compared with what the processor actually paid out (simulated report)."
        actions={can("MERCHANT_ADMIN", "MERCHANT_ANALYST", "PLATFORM_ADMIN") && <button className="btn primary" onClick={run} disabled={running}><Play size={15} /> {running ? "Running..." : "Run reconciliation"}</button>} />

      <div className="kpi-grid three">
        <div className="kpi success"><div><span>Matched</span><b>{c?.matched ?? "-"}</b></div></div>
        <div className="kpi warning"><div><span>Unmatched</span><b>{c?.unmatched ?? "-"}</b></div></div>
        <div className="kpi danger"><div><span>Discrepancies</span><b>{c?.discrepancy ?? "-"}</b></div></div>
      </div>

      <Card title="Recent settlements">
        {settlements.error ? <ErrorState error={settlements.error} onRetry={settlements.reload} /> : settlements.loading && !settlements.data ? <SkeletonRows rows={2} /> :
          settlements.data.items.length === 0 ? <EmptyState title="No settlements yet" text="Capture some payments, then run reconciliation." /> : (
            <div className="settle-grid">
              {settlements.data.items.map((s) => (
                <div className="settle" key={s.id}>
                  <header><b className="mono">{s.reference}</b><small>{dateOnly(s.settlementDate)}</small></header>
                  <div className="settle-net">{money(s.netAmount, s.currency)}</div>
                  <small className="muted">Gross {money(s.grossAmount, s.currency)} · fees {money(s.feeAmount, s.currency)} · {s.paymentCount} payments</small>
                </div>
              ))}
            </div>
          )}
      </Card>

      <Card title="Matching results">
        <Tabs value={status} onChange={(s) => { setStatus(s); setPage(0); }}
          tabs={[["", "All"], ["MATCHED", "Matched", c?.matched], ["UNMATCHED", "Unmatched", c?.unmatched], ["DISCREPANCY", "Discrepancies", c?.discrepancy]]} />
        {records.error ? <ErrorState error={records.error} onRetry={records.reload} /> : records.loading && !records.data ? <SkeletonRows rows={6} /> :
          records.data.items.length === 0 ? <EmptyState title="Nothing here" text="No records for this filter yet." /> : (
            <>
              <div className="table-wrap">
                <table className="table">
                  <thead><tr><th>Payment</th><th>Settlement</th><th className="right">Expected</th><th className="right">Received</th><th className="right">Difference</th><th>Status</th></tr></thead>
                  <tbody>
                    {records.data.items.map((r) => (
                      <tr key={r.id} onClick={() => setOpen(r)} tabIndex={0} onKeyDown={(e) => e.key === "Enter" && setOpen(r)}>
                        <td><b className="mono">{r.paymentReference}</b><small>{r.customerRef}</small></td>
                        <td className="mono">{r.settlementReference || "-"}</td>
                        <td className="right">{money(r.expectedAmount, r.currency)}</td>
                        <td className="right">{r.actualAmount == null ? "-" : money(r.actualAmount, r.currency)}</td>
                        <td className={"right " + (Number(r.difference) ? "neg" : "")}>{money(r.difference, r.currency)}</td>
                        <td><StatusBadge status={r.status} /></td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              <Pagination page={records.data.page} totalPages={records.data.totalPages} total={records.data.total} onChange={setPage} />
            </>
          )}
      </Card>

      {open && (
        <Modal title={`Record ${open.paymentReference}`} onClose={() => setOpen(null)}>
          <dl className="facts">
            <div><dt>Status</dt><dd><StatusBadge status={open.status} /></dd></div>
            <div><dt>Settlement</dt><dd className="mono">{open.settlementReference || "none"}</dd></div>
            <div><dt>Expected</dt><dd>{money(open.expectedAmount, open.currency)}</dd></div>
            <div><dt>Received</dt><dd>{open.actualAmount == null ? "-" : money(open.actualAmount, open.currency)}</dd></div>
            <div><dt>Difference</dt><dd>{money(open.difference, open.currency)}</dd></div>
            <div><dt>Reconciled</dt><dd>{dateTime(open.createdAt)}</dd></div>
          </dl>
          {open.note && <div className="alert warn">{open.note}</div>}
        </Modal>
      )}
    </>
  );
}
