import { Link } from "react-router-dom";
import { Area, AreaChart, Bar, BarChart, CartesianGrid, Cell, Pie, PieChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import { ArrowUpRight, Banknote, CheckCircle2, CircleSlash, Eye, Sparkles } from "lucide-react";
import { api } from "../api";
import { useAuth } from "../auth";
import { Card, EmptyState, ErrorState, PageHeader, Skeleton, ago, money, pct, useLoad, useToast } from "../components/ui.jsx";

const DECISION_COLORS = { APPROVE: "#16a34a", REVIEW: "#f59e0b", BLOCK: "#dc2626" };
const BAND_COLORS = ["#16a34a", "#84cc16", "#f59e0b", "#f97316", "#dc2626"];

const Kpi = ({ icon, label, value, hint, tone }) => (
  <div className={`kpi ${tone || ""}`}>
    <div className="kpi-icon">{icon}</div>
    <div><span>{label}</span><b>{value}</b>{hint && <small>{hint}</small>}</div>
  </div>
);

export default function Dashboard() {
  const { user, can } = useAuth();
  const toast = useToast();
  const { data, loading, error, reload } = useLoad(() => api("/api/dashboard/summary"), []);

  const seed = async () => {
    try { await api("/api/demo/seed", { method: "POST" }); toast("Demo data added", "success"); reload(); }
    catch (e) { toast(e.message, "error"); }
  };

  if (error) return <ErrorState error={error} onRetry={reload} />;

  return (
    <>
      <PageHeader title={`Good to see you, ${user.fullName.split(" ")[0]}`}
        subtitle={`${user.merchantName} · ${user.environment} workspace overview (last 30 days)`}
        actions={<Link className="btn primary" to="/payments?new=1">New payment</Link>} />

      {loading || !data ? (
        <div className="kpi-grid">{Array.from({ length: 6 }).map((_, i) => <Skeleton key={i} h={92} r={14} />)}</div>
      ) : data.totalPayments === 0 ? (
        <Card><EmptyState icon={<Sparkles size={28} />} title="No payments yet"
          text="Create your first payment, or load synthetic demo data to explore the dashboard, fraud review and reconciliation."
          action={can("MERCHANT_ADMIN", "PLATFORM_ADMIN") && <button className="btn primary" onClick={seed}>Load demo data</button>} /></Card>
      ) : (
        <>
          {data.pendingReviews > 0 && (
            <Link to="/fraud" className="alert warn">
              <Eye size={18} /> <b>{data.pendingReviews} payment{data.pendingReviews > 1 ? "s" : ""}</b> waiting in the fraud review queue
              <span>Review now <ArrowUpRight size={15} /></span>
            </Link>
          )}

          <div className="kpi-grid">
            <Kpi icon={<Banknote size={20} />} label="Total payments" value={data.totalPayments} hint={`${money(data.volumeUsd)} processed`} />
            <Kpi icon={<CheckCircle2 size={20} />} tone="success" label="Approval rate" value={pct(data.approvalRate)} hint="Auto-approved by the model" />
            <Kpi icon={<Eye size={20} />} tone="warning" label="Review rate" value={pct(data.reviewRate)} hint={`${data.pendingReviews} pending`} />
            <Kpi icon={<CircleSlash size={20} />} tone="danger" label="Blocked rate" value={pct(data.blockRate)} hint="Rejected as high risk" />
            <Kpi icon={<Banknote size={20} />} label="Settlements" value={`${data.matched} matched`} hint={`${data.discrepancies} discrepancies · ${data.unmatched} unmatched`} />
          </div>

          <div className="grid-2">
            <Card title="Payments over time" action={<small className="muted">Last 14 days</small>}>
              <div className="chart">
                <ResponsiveContainer width="100%" height={260}>
                  <AreaChart data={data.paymentsOverTime} margin={{ left: -10, right: 8, top: 8 }}>
                    <defs><linearGradient id="gArea" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stopColor="#6366f1" stopOpacity={0.35} /><stop offset="1" stopColor="#6366f1" stopOpacity={0} /></linearGradient></defs>
                    <CartesianGrid strokeDasharray="3 3" stroke="var(--line)" vertical={false} />
                    <XAxis dataKey="date" tickFormatter={(d) => d.slice(5)} stroke="var(--muted)" fontSize={12} />
                    <YAxis stroke="var(--muted)" fontSize={12} allowDecimals={false} />
                    <Tooltip contentStyle={{ background: "var(--surface)", border: "1px solid var(--line)", borderRadius: 10 }} formatter={(v, n) => [n === "volume" ? money(v) : v, n === "volume" ? "Volume (USD)" : "Payments"]} />
                    <Area type="monotone" dataKey="count" stroke="#6366f1" strokeWidth={2.5} fill="url(#gArea)" />
                  </AreaChart>
                </ResponsiveContainer>
              </div>
            </Card>

            <Card title="Fraud decisions">
              <div className="chart">
                <ResponsiveContainer width="100%" height={200}>
                  <PieChart>
                    <Pie data={data.decisions} dataKey="count" nameKey="name" innerRadius={52} outerRadius={80} paddingAngle={3}>
                      {data.decisions.map((d) => <Cell key={d.name} fill={DECISION_COLORS[d.name]} />)}
                    </Pie>
                    <Tooltip contentStyle={{ background: "var(--surface)", border: "1px solid var(--line)", borderRadius: 10 }} />
                  </PieChart>
                </ResponsiveContainer>
                <ul className="legend">{data.decisions.map((d) => <li key={d.name}><i style={{ background: DECISION_COLORS[d.name] }} />{d.name}<b>{d.count}</b></li>)}</ul>
              </div>
            </Card>
          </div>

          <div className="grid-2">
            <Card title="Risk score distribution">
              <div className="chart">
                <ResponsiveContainer width="100%" height={220}>
                  <BarChart data={data.riskBands} margin={{ left: -10, right: 8 }}>
                    <CartesianGrid strokeDasharray="3 3" stroke="var(--line)" vertical={false} />
                    <XAxis dataKey="name" stroke="var(--muted)" fontSize={12} />
                    <YAxis stroke="var(--muted)" fontSize={12} allowDecimals={false} />
                    <Tooltip contentStyle={{ background: "var(--surface)", border: "1px solid var(--line)", borderRadius: 10 }} />
                    <Bar dataKey="count" radius={[6, 6, 0, 0]}>{data.riskBands.map((_, i) => <Cell key={i} fill={BAND_COLORS[i]} />)}</Bar>
                  </BarChart>
                </ResponsiveContainer>
              </div>
            </Card>

            <Card title="Recent activity" action={can("MERCHANT_ADMIN", "PLATFORM_ADMIN", "SUPPORT") && <Link className="link" to="/audit">View audit log</Link>}>
              <ul className="feed">
                {data.recentActivity.map((a) => (
                  <li key={a.id}>
                    <span className="feed-dot" />
                    <div><b>{a.action.replace(/_/g, " ").toLowerCase()}</b><small>{a.actorEmail} · {a.details}</small></div>
                    <time>{ago(a.createdAt)}</time>
                  </li>
                ))}
              </ul>
            </Card>
          </div>
        </>
      )}
    </>
  );
}
