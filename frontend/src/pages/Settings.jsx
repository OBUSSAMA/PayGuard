import { useState } from "react";
import { Copy, KeyRound, Plus, Trash2 } from "lucide-react";
import { api } from "../api";
import { useAuth } from "../auth";
import {
  Avatar, Badge, Card, EmptyState, EnvBadge, ErrorState, IdChip, Modal, PageHeader, RoleBadge, SkeletonRows, Tabs, dateTime, roleLabel, useLoad, useToast,
} from "../components/ui.jsx";

const ROLES = ["MERCHANT_ADMIN", "MERCHANT_ANALYST", "FRAUD_REVIEWER", "SUPPORT", "PLATFORM_ADMIN"];

export default function Settings() {
  const { user, can } = useAuth();
  const admin = can("MERCHANT_ADMIN", "PLATFORM_ADMIN");
  const [tab, setTab] = useState("profile");
  const tabs = [["profile", "Profile & merchant"], ...(admin || can("SUPPORT") ? [["team", "Team & roles"]] : []), ...(admin ? [["keys", "API keys"], ["webhooks", "Webhooks"]] : [])];
  return (
    <>
      <PageHeader title="Settings" subtitle="Your account, your merchant and its integrations." />
      <Tabs value={tab} onChange={setTab} tabs={tabs} />
      {tab === "profile" && <Profile user={user} />}
      {tab === "team" && <Team admin={admin} me={user} />}
      {tab === "keys" && <Keys />}
      {tab === "webhooks" && <Webhooks />}
    </>
  );
}

function Profile({ user }) {
  const m = useLoad(() => api("/api/merchants/me"), []);
  return (
    <div className="grid-2">
      <Card title="Your account">
        <div className="profile">
          <Avatar name={user.fullName} size={64} />
          <div><b>{user.fullName}</b><span>{user.email}</span><RoleBadge role={user.role} /></div>
        </div>
        <dl className="facts">
          <div><dt>User ID</dt><dd><IdChip value={user.id} /></dd></div>
          <div><dt>Role</dt><dd>{roleLabel(user.role)}</dd></div>
          <div><dt>Last sign-in</dt><dd>{dateTime(user.lastLoginAt)}</dd></div>
        </dl>
      </Card>
      <Card title="Merchant (tenant)">
        {m.loading ? <SkeletonRows rows={3} /> : m.error ? <ErrorState error={m.error} onRetry={m.reload} /> : (
          <>
            <div className="profile"><div className="merchant-logo">{m.data.name[0]}</div><div><b>{m.data.name}</b><span className="mono">{m.data.shortId}</span><EnvBadge env={m.data.environment} /></div></div>
            <dl className="facts">
              <div><dt>Merchant ID</dt><dd><IdChip value={m.data.id} /></dd></div>
              <div><dt>Team size</dt><dd>{m.data.userCount} users</dd></div>
              <div><dt>Created</dt><dd>{dateTime(m.data.createdAt)}</dd></div>
              <div><dt>Environment</dt><dd>{m.data.environment === "SANDBOX" ? "Sandbox: simulated gateway, test data" : "Production"}</dd></div>
            </dl>
          </>
        )}
      </Card>
    </div>
  );
}

function Team({ admin, me }) {
  const toast = useToast();
  const { data, loading, error, reload } = useLoad(() => api("/api/users"), []);
  const [adding, setAdding] = useState(false);

  const patch = async (u, body) => {
    try { await api(`/api/users/${u.id}`, { method: "PATCH", body }); toast("User updated and logged in the audit trail", "success"); reload(); }
    catch (e) { toast(e.message, "error"); }
  };

  return (
    <Card title="Team members" action={admin && <button className="btn primary sm" onClick={() => setAdding(true)}><Plus size={14} /> Add user</button>}>
      {error ? <ErrorState error={error} onRetry={reload} /> : loading ? <SkeletonRows rows={4} /> : (
        <div className="table-wrap">
          <table className="table static">
            <thead><tr><th>User</th><th>Role</th><th>Status</th><th>Last sign-in</th></tr></thead>
            <tbody>
              {data.map((u) => (
                <tr key={u.id}>
                  <td><div className="who"><Avatar name={u.fullName} size={32} /><div><b>{u.fullName}</b><small>{u.email}</small></div></div></td>
                  <td>{admin && u.id !== me.id ? (
                    <select value={u.role} onChange={(e) => patch(u, { role: e.target.value })} aria-label={`Role of ${u.fullName}`}>{ROLES.map((r) => <option key={r} value={r}>{roleLabel(r)}</option>)}</select>
                  ) : <RoleBadge role={u.role} />}</td>
                  <td>{admin && u.id !== me.id
                    ? <button className="link-btn" onClick={() => patch(u, { active: !u.active })}>{u.active ? <Badge tone="success" dot>Active</Badge> : <Badge tone="neutral" dot>Disabled</Badge>}</button>
                    : <Badge tone={u.active ? "success" : "neutral"} dot>{u.active ? "Active" : "Disabled"}</Badge>}</td>
                  <td className="muted">{dateTime(u.lastLoginAt)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      {adding && <AddUser onClose={() => setAdding(false)} onDone={() => { setAdding(false); reload(); }} />}
    </Card>
  );
}

function AddUser({ onClose, onDone }) {
  const [f, setF] = useState({ fullName: "", email: "", password: "", role: "MERCHANT_ANALYST" });
  const [error, setError] = useState(null);
  const set = (k) => (e) => setF({ ...f, [k]: e.target.value });
  const submit = async (e) => {
    e.preventDefault();
    try { await api("/api/users", { method: "POST", body: f }); onDone(); } catch (err) { setError(err); }
  };
  return (
    <Modal title="Add a team member" onClose={onClose}>
      <form className="form" onSubmit={submit}>
        <label>Full name<input value={f.fullName} onChange={set("fullName")} required /></label>
        <label>Email<input type="email" value={f.email} onChange={set("email")} required /></label>
        <label>Temporary password<input type="password" value={f.password} onChange={set("password")} required />
          {error?.fieldErrors?.password && <em className="err">{error.fieldErrors.password}</em>}</label>
        <label>Role<select value={f.role} onChange={set("role")}>{ROLES.map((r) => <option key={r} value={r}>{roleLabel(r)}</option>)}</select></label>
        {error && !error.fieldErrors && <div className="form-error">{error.message}</div>}
        <button className="btn primary block">Create user</button>
      </form>
    </Modal>
  );
}

function Keys() {
  const toast = useToast();
  const { data, loading, error, reload } = useLoad(() => api("/api/api-keys"), []);
  const [name, setName] = useState("");
  const [secret, setSecret] = useState(null);

  const create = async (e) => {
    e.preventDefault();
    try { const r = await api("/api/api-keys", { method: "POST", body: { name } }); setSecret(r.secret); setName(""); reload(); }
    catch (err) { toast(err.message, "error"); }
  };
  const revoke = async (k) => { await api(`/api/api-keys/${k.id}`, { method: "DELETE" }); toast("Key revoked", "success"); reload(); };

  return (
    <Card title="API keys" action={<small className="muted">Keys are shown once; only a hash is stored.</small>}>
      <form className="inline-form" onSubmit={create}>
        <input placeholder="Key name, e.g. Checkout server" value={name} onChange={(e) => setName(e.target.value)} required maxLength={80} />
        <button className="btn primary"><KeyRound size={15} /> Create key</button>
      </form>
      {error ? <ErrorState error={error} onRetry={reload} /> : loading ? <SkeletonRows rows={2} /> : data.length === 0 ? <EmptyState title="No API keys" text="Create a key for your server integration." /> : (
        <ul className="keys">
          {data.map((k) => (
            <li key={k.id}>
              <KeyRound size={18} /><div><b>{k.name}</b><small className="mono">{k.prefix}••••••••</small></div>
              <span className="muted">{dateTime(k.createdAt)}</span>
              {k.revoked ? <Badge tone="neutral">Revoked</Badge> : <button className="icon-btn" onClick={() => revoke(k)} aria-label="Revoke key"><Trash2 size={16} /></button>}
            </li>
          ))}
        </ul>
      )}
      {secret && (
        <Modal title="Copy your new API key" onClose={() => setSecret(null)}>
          <p className="muted">This is the only time the full key is shown. Store it somewhere safe.</p>
          <div className="secret"><code>{secret}</code><button className="icon-btn" onClick={() => { navigator.clipboard?.writeText(secret); toast("Copied", "success"); }} aria-label="Copy"><Copy size={16} /></button></div>
        </Modal>
      )}
    </Card>
  );
}

function Webhooks() {
  const toast = useToast();
  const { data, loading, error, reload } = useLoad(() => api("/api/merchants/me"), []);
  const [url, setUrl] = useState(null);
  const save = async (e) => {
    e.preventDefault();
    try { await api("/api/merchants/me/webhook", { method: "PUT", body: { webhookUrl: url ?? data.webhookUrl ?? "" } }); toast("Webhook endpoint saved", "success"); reload(); }
    catch (err) { toast(err.fieldErrors?.webhookUrl || err.message, "error"); }
  };
  if (error) return <ErrorState error={error} onRetry={reload} />;
  if (loading) return <SkeletonRows rows={3} />;
  return (
    <div className="grid-2">
      <Card title="Your webhook endpoint">
        <form className="form" onSubmit={save}>
          <label>URL that receives PayGuard events<input value={url ?? data.webhookUrl ?? ""} onChange={(e) => setUrl(e.target.value)} placeholder="https://shop.example.com/payguard/events" /></label>
          <button className="btn primary">Save</button>
        </form>
      </Card>
      <Card title="Gateway → PayGuard">
        <p className="muted">The payment gateway calls this public endpoint. Requests are accepted only with a valid signature and each event id is processed once.</p>
        <div className="secret"><code>POST {location.origin}/api/webhooks/stripe</code></div>
        <dl className="facts">
          <div><dt>Signature header</dt><dd className="mono">Stripe-Signature: t=…,v1=…</dd></div>
          <div><dt>Algorithm</dt><dd>HMAC-SHA256 of "t.payload", 5 min tolerance</dd></div>
          <div><dt>De-duplication</dt><dd>Redis SET NX + database record</dd></div>
        </dl>
        <p className="hint">In SANDBOX use "Simulate capture webhook" on a payment to exercise this whole path.</p>
      </Card>
    </div>
  );
}
