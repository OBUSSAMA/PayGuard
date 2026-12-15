import { useState } from "react";
import { Link } from "react-router-dom";
import { Check, FlaskConical, ShieldBan } from "lucide-react";
import { api, qs } from "../api";
import { useAuth } from "../auth";
import {
  Card, DecisionBadge, EmptyState, ErrorState, Gauge, Modal, PageHeader, Pagination, SkeletonRows, StatusBadge, Tabs,
  dateTime, money, useLoad, useToast, Badge,
} from "../components/ui.jsx";

export default function FraudReview() {
  const { can } = useAuth();
  const toast = useToast();
  const [tab, setTab] = useState("PENDING");
  const [page, setPage] = useState(0);
  const [deciding, setDeciding] = useState(null); // { id, choice }
  const { data, loading, error, reload } = useLoad(
    () => api("/api/fraud/assessments" + qs({ page, size: 8, reviewStatus: tab })), [tab, page]);
  const counts = useLoad(() => api("/api/dashboard/summary"), []);

  const canDecide = can("FRAUD_REVIEWER", "MERCHANT_ADMIN", "PLATFORM_ADMIN");

  return (
    <>
      <PageHeader title="Fraud review" subtitle="Transactions the model was not sure about wait here for a human decision." />
      <div className="grid-main-side">
        <div>
          <Tabs value={tab} onChange={(t) => { setTab(t); setPage(0); }}
            tabs={[["PENDING", "Pending", counts.data?.pendingReviews], ["DECIDED", "Decided"]]} />
          {error ? <ErrorState error={error} onRetry={reload} /> : loading && !data ? <SkeletonRows rows={4} /> : data.items.length === 0 ? (
            <Card><EmptyState title={tab === "PENDING" ? "Queue is clear" : "No decisions yet"}
              text={tab === "PENDING" ? "No payment is waiting for review. Create a payment of around 1,500 to send one here." : "Reviewed cases will appear here with the reviewer's identity."} /></Card>
          ) : (
            <div className="cases">
              {data.items.map((a) => (
                <article key={a.id} className={`case ${a.decision.toLowerCase()}`}>
                  <Gauge score={a.score} size={130} />
                  <div className="case-body">
                    <header>
                      <Link className="case-link" to={`/fraud/${a.id}`}><b className="mono">{a.paymentReference}</b></Link>
                      <StatusBadge status={a.paymentStatus} />
                    </header>
                    <div className="case-amount">{money(a.amount, a.currency)} <small>· {a.customerRef}</small></div>
                    <ul className="reasons">{a.reasons.map((r) => <li key={r}>{r}</li>)}</ul>
                    {a.reviewStatus === "PENDING" ? (
                      canDecide ? (
                        <div className="case-actions">
                          <button className="btn success" onClick={() => setDeciding({ id: a.id, choice: "APPROVE", ref: a.paymentReference })}><Check size={15} /> Approve</button>
                          <button className="btn danger" onClick={() => setDeciding({ id: a.id, choice: "BLOCK", ref: a.paymentReference })}><ShieldBan size={15} /> Block</button>
                        </div>
                      ) : <small className="muted">Your role can view but not decide.</small>
                    ) : (
                      <div className="decided">
                        <Badge tone={a.reviewStatus === "APPROVED" ? "success" : "danger"}>{a.reviewStatus}</Badge>
                        <small>by <b>{a.reviewedByName}</b> · {dateTime(a.reviewedAt)}{a.reviewNote ? ` · "${a.reviewNote}"` : ""}</small>
                      </div>
                    )}
                  </div>
                </article>
              ))}
              <Pagination page={data.page} totalPages={data.totalPages} total={data.total} onChange={setPage} />
            </div>
          )}
        </div>
        <WhatIf />
      </div>

      {deciding && <DecisionModal d={deciding} onClose={() => setDeciding(null)}
        onDone={() => { setDeciding(null); toast("Decision recorded and added to the audit trail", "success"); reload(); counts.reload(); }} />}
    </>
  );
}

function DecisionModal({ d, onClose, onDone }) {
  const [note, setNote] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const approve = d.choice === "APPROVE";
  const submit = async () => {
    setBusy(true);
    try { await api(`/api/fraud/review-queue/${d.id}/decision`, { method: "POST", body: { decision: d.choice, note } }); onDone(); }
    catch (e) { setError(e); } finally { setBusy(false); }
  };
  return (
    <Modal title={`${approve ? "Approve" : "Block"} ${d.ref}`} onClose={onClose}>
      <div className="form">
        <p className="muted">{approve ? "The payment will be sent to the gateway for authorization." : "The payment will be rejected and the merchant team alerted."} Your name is stored with the decision.</p>
        <label>Note (optional)<textarea rows={3} value={note} onChange={(e) => setNote(e.target.value)} maxLength={300} placeholder="Why this decision?" /></label>
        {error && <div className="form-error">{error.message}</div>}
        <button className={`btn block ${approve ? "success" : "danger"}`} disabled={busy} onClick={submit}>{busy ? "Saving..." : approve ? "Confirm approval" : "Confirm block"}</button>
      </div>
    </Modal>
  );
}

// "What-if" scorer: calls the stateless scoring API so anyone can see how the model reacts.
function WhatIf() {
  const [f, setF] = useState({ amount: 1500, hourOfDay: 14, velocity1h: 0 });
  const [res, setRes] = useState(null);
  const [err, setErr] = useState(null);
  const run = async () => {
    setErr(null);
    try { setRes(await api("/api/fraud/score", { method: "POST", body: { amount: Number(f.amount), hourOfDay: Number(f.hourOfDay), velocity1h: Number(f.velocity1h) } })); }
    catch (e) { setErr(e); }
  };
  const set = (k) => (e) => setF({ ...f, [k]: e.target.value });
  return (
    <Card title={<span className="with-icon"><FlaskConical size={16} /> Try the scoring model</span>}>
      <div className="form compact">
        <label>Amount<input type="number" value={f.amount} onChange={set("amount")} /></label>
        <label>Hour of day (UTC): {f.hourOfDay}<input type="range" min="0" max="23" value={f.hourOfDay} onChange={set("hourOfDay")} /></label>
        <label>Payments from this customer in the last hour: {f.velocity1h}<input type="range" min="0" max="8" value={f.velocity1h} onChange={set("velocity1h")} /></label>
        <button className="btn" onClick={run}>Score it</button>
        {err && <div className="form-error">{err.message}</div>}
        {res && (
          <div className="whatif-res">
            <Gauge score={res.score} size={170} />
            <DecisionBadge decision={res.decision} />
            <ul className="reasons">{res.reasons.map((r) => <li key={r}>{r}</li>)}</ul>
            <small className="muted">Model {res.modelVersion} {res.cacheHit ? "· served from Redis cache" : ""}</small>
          </div>
        )}
      </div>
    </Card>
  );
}
