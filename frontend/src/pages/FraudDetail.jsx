import { Link, useParams } from "react-router-dom";
import { ArrowLeft } from "lucide-react";
import { api } from "../api";
import { Badge, Card, DecisionBadge, ErrorState, Gauge, PageHeader, SkeletonRows, StatusBadge, dateTime, money, useLoad } from "../components/ui.jsx";

export default function FraudDetail() {
  const { id } = useParams();
  const { data: a, loading, error, reload } = useLoad(() => api(`/api/fraud/assessments/${id}`), [id]);
  const model = useLoad(() => api("/api/fraud/model"), []);

  if (error) return <ErrorState error={error} onRetry={reload} />;
  if (loading || !a) return <SkeletonRows rows={6} />;

  return (
    <>
      <Link to="/fraud" className="back"><ArrowLeft size={15} /> Fraud review</Link>
      <PageHeader title={`Assessment · ${a.paymentReference}`} subtitle={`${money(a.amount, a.currency)} · customer ${a.customerRef}`}
        actions={<StatusBadge status={a.paymentStatus} />} />

      <div className="grid-2">
        <Card title="Risk score">
          <div className="gauge-box">
            <Gauge score={a.score} size={280} />
            <DecisionBadge decision={a.decision} />
            <small className="muted">Model {a.modelVersion} {a.cacheHit && "· score served from Redis cache"}</small>
            <div className="band-legend"><span className="ok">0.00-0.29 APPROVE</span><span className="warn">0.30-0.69 REVIEW</span><span className="bad">0.70-1.00 BLOCK</span></div>
          </div>
        </Card>

        <Card title="Why this score">
          <ul className="reasons big">{a.reasons.map((r) => <li key={r}>{r}</li>)}</ul>
          <h4 className="section-title">Features the model saw</h4>
          <dl className="facts">
            <div><dt>Amount</dt><dd>{money(a.features.amount, a.currency)}</dd></div>
            <div><dt>Hour (UTC)</dt><dd>{String(a.features.hourOfDay).padStart(2, "0")}:00</dd></div>
            <div><dt>Velocity (1h)</dt><dd>{a.features.velocity1h}</dd></div>
            <div><dt>Created</dt><dd>{dateTime(a.createdAt)}</dd></div>
          </dl>
          <p className="hint">Only non-personal signals are scored and cached: no names, no card data.</p>
          {model.data && <p className="hint"><b>Model:</b> {model.data.algorithm}, {model.data.trainingNote}</p>}
        </Card>
      </div>

      <div className="grid-2">
        <Card title="Review decision">
          {a.reviewStatus === "NOT_REQUIRED" && <p className="muted">No manual review was needed for this score.</p>}
          {a.reviewStatus === "PENDING" && <p className="muted">Waiting in the review queue. <Link className="link" to="/fraud">Go to the queue</Link></p>}
          {(a.reviewStatus === "APPROVED" || a.reviewStatus === "BLOCKED") && (
            <div className="decided big">
              <Badge tone={a.reviewStatus === "APPROVED" ? "success" : "danger"}>{a.reviewStatus}</Badge>
              <p>Decided by <b>{a.reviewedByName}</b> on {dateTime(a.reviewedAt)}</p>
              {a.reviewNote && <blockquote>{a.reviewNote}</blockquote>}
            </div>
          )}
          <h4 className="section-title">Audit history</h4>
          {a.reviewHistory.length === 0 ? <p className="muted">No audit entries yet.</p> : (
            <ul className="feed">{a.reviewHistory.map((h) => (
              <li key={h.id}><span className="feed-dot" /><div><b>{h.action.replace(/_/g, " ").toLowerCase()}</b><small>{h.actorEmail} ({h.actorRole}) · {dateTime(h.createdAt)}</small></div></li>
            ))}</ul>
          )}
        </Card>

        <Card title="Payment timeline" action={<Link className="link" to="/payments">All payments</Link>}>
          <ol className="timeline">
            {a.timeline.map((e, i) => (
              <li key={i}><i /><div><b>{e.type.replace(/_/g, " ").toLowerCase()}</b><span>{e.message}</span><small>{e.actorName} · {dateTime(e.createdAt)}</small></div></li>
            ))}
          </ol>
        </Card>
      </div>
    </>
  );
}
