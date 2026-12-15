import { useEffect, useState } from "react";
import { Link, useSearchParams } from "react-router-dom";
import { Ban, Check, CopyCheck, Plus, RefreshCcw, Search, Undo2, Webhook } from "lucide-react";
import { api, qs } from "../api";
import { useAuth } from "../auth";
import {
  Badge, Card, DecisionBadge, Drawer, EmptyState, ErrorState, Gauge, IdChip, Modal, PageHeader, Pagination, RiskChip,
  SkeletonRows, StatusBadge, EnvBadge, dateTime, money, useLoad, useToast,
} from "../components/ui.jsx";

const STATUSES = ["CREATED", "PENDING", "AUTHORIZED", "CAPTURED", "FAILED", "REFUNDED", "CANCELLED"];

export default function Payments() {
  const [params, setParams] = useSearchParams();
  const [page, setPage] = useState(0);
  const [q, setQ] = useState("");
  const [status, setStatus] = useState("");
  const [decision, setDecision] = useState("");
  const [selected, setSelected] = useState(null);
  const [creating, setCreating] = useState(params.get("new") === "1");
  const { can } = useAuth();

  // debounce the search box
  const [query, setQuery] = useState("");
  useEffect(() => { const t = setTimeout(() => { setQuery(q); setPage(0); }, 300); return () => clearTimeout(t); }, [q]);

  const { data, loading, error, reload } = useLoad(
    () => api("/api/payments" + qs({ page, size: 12, status, decision, q: query })), [page, status, decision, query]);

  const closeCreate = () => { setCreating(false); if (params.get("new")) setParams({}); };

  return (
    <>
      <PageHeader title="Payments" subtitle="Every payment, its fraud decision and its full timeline."
        actions={can("MERCHANT_ADMIN", "MERCHANT_ANALYST", "PLATFORM_ADMIN") &&
          <button className="btn primary" onClick={() => setCreating(true)}><Plus size={16} /> New payment</button>} />

      <Card>
        <div className="filters">
          <label className="search"><Search size={16} /><input placeholder="Search reference, customer, description" value={q} onChange={(e) => setQ(e.target.value)} /></label>
          <select value={status} onChange={(e) => { setStatus(e.target.value); setPage(0); }} aria-label="Status">
            <option value="">All statuses</option>{STATUSES.map((s) => <option key={s}>{s}</option>)}
          </select>
          <select value={decision} onChange={(e) => { setDecision(e.target.value); setPage(0); }} aria-label="Fraud decision">
            <option value="">All decisions</option><option>APPROVE</option><option>REVIEW</option><option>BLOCK</option>
          </select>
        </div>

        {error ? <ErrorState error={error} onRetry={reload} /> : loading && !data ? <SkeletonRows rows={8} /> : data.items.length === 0 ? (
          <EmptyState title="No payments match" text="Try a different filter, or create a new payment." />
        ) : (
          <>
            <div className="table-wrap">
              <table className="table">
                <thead><tr><th>Reference</th><th>Customer</th><th className="right">Amount</th><th>Status</th><th>Risk</th><th>Created</th></tr></thead>
                <tbody>
                  {data.items.map((p) => (
                    <tr key={p.id} onClick={() => setSelected(p.id)} tabIndex={0} onKeyDown={(e) => e.key === "Enter" && setSelected(p.id)}>
                      <td><b className="mono">{p.reference}</b><small>{p.description || "-"}</small></td>
                      <td>{p.customerRef}</td>
                      <td className="right"><b>{money(p.amount, p.currency)}</b></td>
                      <td><StatusBadge status={p.status} /></td>
                      <td><div className="risk-cell"><RiskChip score={p.fraudScore} decision={p.fraudDecision} /><DecisionBadge decision={p.fraudDecision} /></div></td>
                      <td className="muted">{dateTime(p.createdAt)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <Pagination page={data.page} totalPages={data.totalPages} total={data.total} onChange={setPage} />
          </>
        )}
      </Card>

      {selected && <PaymentDrawer id={selected} onClose={() => setSelected(null)} onChanged={reload} />}
      {creating && <CreatePayment onClose={closeCreate} onCreated={(p) => { reload(); setSelected(p.id); }} />}
    </>
  );
}

// ---------------------------------------------------------------- drawer
function PaymentDrawer({ id, onClose, onChanged }) {
  const { can } = useAuth();
  const toast = useToast();
  const { data: p, loading, error, reload } = useLoad(() => api(`/api/payments/${id}`), [id]);
  const [busy, setBusy] = useState(false);

  const act = async (path, okMessage) => {
    setBusy(true);
    try {
      const res = await api(path, { method: "POST" });
      toast(typeof okMessage === "function" ? okMessage(res) : okMessage, "success");
      reload(); onChanged();
    } catch (e) { toast(e.message, "error"); } finally { setBusy(false); }
  };

  return (
    <Drawer title={p ? p.reference : "Payment"} subtitle={p ? `${p.merchantName} · ${p.merchantShortId}` : ""} onClose={onClose}>
      {error ? <ErrorState error={error} onRetry={reload} /> : loading || !p ? <SkeletonRows rows={6} /> : (
        <>
          <div className="drawer-hero">
            <div><span className="muted">Amount</span><b>{money(p.amount, p.currency)}</b></div>
            <div className="stack"><StatusBadge status={p.status} /><EnvBadge env={p.environment} /></div>
          </div>
          {p.failureReason && <div className="alert danger-soft">{p.failureReason}</div>}

          {p.fraudScore != null && (
            <div className="fraud-box">
              <Gauge score={p.fraudScore} size={170} />
              <div>
                <DecisionBadge decision={p.fraudDecision} />
                <p className="muted">Scored synchronously before any money moved.</p>
                {p.fraudAssessmentId && <Link className="link" to={`/fraud/${p.fraudAssessmentId}`}>Open fraud assessment</Link>}
              </div>
            </div>
          )}

          <dl className="facts">
            <div><dt>Customer</dt><dd>{p.customerRef}</dd></div>
            <div><dt>Description</dt><dd>{p.description || "-"}</dd></div>
            <div><dt>Created by</dt><dd>{p.createdByName || "-"}</dd></div>
            <div><dt>Reviewed by</dt><dd>{p.reviewedByName || "-"}</dd></div>
            <div><dt>Created</dt><dd>{dateTime(p.createdAt)}</dd></div>
            <div><dt>Gateway ref</dt><dd><IdChip value={p.gatewayRef} /></dd></div>
          </dl>

          {can("MERCHANT_ADMIN", "MERCHANT_ANALYST", "PLATFORM_ADMIN", "SUPPORT") && (
            <dl className="facts ids">
              <div><dt>Idempotency key</dt><dd><IdChip value={p.idempotencyKey} /></dd></div>
              <div><dt>Correlation ID</dt><dd><IdChip value={p.correlationId} /></dd></div>
            </dl>
          )}

          <h4 className="section-title">Timeline</h4>
          <ol className="timeline">
            {p.events.map((e, i) => (
              <li key={i}><i /><div><b>{e.type.replace(/_/g, " ").toLowerCase()}</b><span>{e.message}</span><small>{e.actorName} · {dateTime(e.createdAt)}</small></div></li>
            ))}
          </ol>

          <div className="drawer-actions">
            {p.status === "AUTHORIZED" && p.environment === "SANDBOX" && can("MERCHANT_ADMIN", "MERCHANT_ANALYST", "PLATFORM_ADMIN") && (
              <>
                <button className="btn" disabled={busy} onClick={() => act(`/api/payments/${p.id}/simulate-webhook`, (r) => `Webhook ${r.first.toLowerCase()}: payment captured`)}><Webhook size={15} /> Simulate capture webhook</button>
                <button className="btn" disabled={busy} onClick={() => act(`/api/payments/${p.id}/simulate-webhook?duplicate=true`, (r) => `1st: ${r.first}, 2nd: ${r.second} (de-duplicated)`)}><CopyCheck size={15} /> Send it twice</button>
              </>
            )}
            {(p.status === "AUTHORIZED" || p.status === "PENDING") && can("MERCHANT_ADMIN", "MERCHANT_ANALYST", "PLATFORM_ADMIN") &&
              <button className="btn" disabled={busy} onClick={() => act(`/api/payments/${p.id}/cancel`, "Payment cancelled")}><Ban size={15} /> Cancel</button>}
            {p.status === "CAPTURED" && can("MERCHANT_ADMIN", "PLATFORM_ADMIN") &&
              <button className="btn danger" disabled={busy} onClick={() => act(`/api/payments/${p.id}/refund`, "Payment refunded")}><Undo2 size={15} /> Refund</button>}
          </div>
        </>
      )}
    </Drawer>
  );
}

// ---------------------------------------------------------------- create form
function CreatePayment({ onClose, onCreated }) {
  const toast = useToast();
  const [form, setForm] = useState({ amount: "", currency: "USD", description: "", customerRef: "" });
  const [key, setKey] = useState(() => crypto.randomUUID());
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState(null);
  const [result, setResult] = useState(null);
  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });

  const send = async () => {
    setBusy(true); setError(null);
    try {
      const body = { ...form, amount: Number(form.amount) };
      const { data, replayed } = await api("/api/payments", { method: "POST", body, headers: { "Idempotency-Key": key }, meta: true });
      setResult({ payment: data, replayed });
      onCreated?.(data);
      if (replayed) toast("Same Idempotency-Key: the ORIGINAL payment was returned, nothing was charged twice.", "success", "Replay detected");
    } catch (e) { setError(e); } finally { setBusy(false); }
  };

  const submit = (e) => { e.preventDefault(); setResult(null); send(); };
  const p = result?.payment;

  return (
    <Modal title="New payment" onClose={onClose}>
      {!p ? (
        <form onSubmit={submit} className="form" noValidate>
          <div className="row">
            <label>Amount<input type="number" step="0.01" min="0.5" value={form.amount} onChange={set("amount")} placeholder="0.00" required autoFocus />
              {error?.fieldErrors?.amount && <em className="err">{error.fieldErrors.amount}</em>}</label>
            <label>Currency<select value={form.currency} onChange={set("currency")}><option>USD</option><option>EUR</option><option>GBP</option><option>MAD</option></select></label>
          </div>
          <label>Customer reference<input value={form.customerRef} onChange={set("customerRef")} placeholder="cus_12345" required />
            {error?.fieldErrors?.customerRef && <em className="err">{error.fieldErrors.customerRef}</em>}</label>
          <label>Description<input value={form.description} onChange={set("description")} placeholder="Order #1042" maxLength={200} /></label>
          <div className="idem">
            <span>Idempotency-Key</span><code>{key}</code>
            <button type="button" className="link-btn" onClick={() => setKey(crypto.randomUUID())}><RefreshCcw size={13} /> new key</button>
          </div>
          <p className="hint">Sandbox tips: big amounts (e.g. 1500 or 9000) trigger REVIEW or BLOCK. Amounts ending in .13 are declined by the simulated gateway.</p>
          {error && !error.fieldErrors && <div className="form-error" role="alert">{error.message}</div>}
          <button className="btn primary block" disabled={busy}>{busy ? "Processing..." : "Create payment"}</button>
        </form>
      ) : (
        <div className="result">
          <div className={`result-icon ${p.fraudDecision?.toLowerCase()}`}>{p.status === "FAILED" ? <Ban size={26} /> : <Check size={26} />}</div>
          <h4>{p.status === "PENDING" ? "Sent to fraud review" : p.status === "FAILED" ? "Payment not completed" : "Payment authorized"}</h4>
          <p className="muted">{p.reference} · {money(p.amount, p.currency)}</p>
          <div className="result-row"><span>Fraud score</span><RiskChip score={p.fraudScore} decision={p.fraudDecision} /> <DecisionBadge decision={p.fraudDecision} /></div>
          <div className="result-row"><span>Status</span><StatusBadge status={p.status} /></div>
          {p.failureReason && <div className="alert danger-soft">{p.failureReason}</div>}
          {result.replayed && <Badge tone="info">Replayed response</Badge>}
          <div className="result-actions">
            <button className="btn" onClick={() => send()} disabled={busy}><RefreshCcw size={15} /> Retry with the same key</button>
            <button className="btn primary" onClick={onClose}>Done</button>
          </div>
          <p className="hint">"Retry with the same key" proves idempotency: you get the same payment back, never a second charge.</p>
        </div>
      )}
    </Modal>
  );
}
