import { useState } from "react";
import { useNavigate } from "react-router-dom";
import { ArrowRight, Fingerprint, Radar, ShieldCheck, Zap } from "lucide-react";
import { useAuth } from "../auth";
import { Wordmark } from "../components/Logo.jsx";

const DEMO = [
  ["Merchant admin", "admin@payguard.demo"],
  ["Analyst", "analyst@payguard.demo"],
  ["Fraud reviewer", "reviewer@payguard.demo"],
  ["Support", "support@payguard.demo"],
  ["Platform admin", "platform@payguard.demo"],
];

export default function Login() {
  const { login, register } = useAuth();
  const navigate = useNavigate();
  const [mode, setMode] = useState("login");
  const [form, setForm] = useState({ merchantName: "", fullName: "", email: "", password: "" });
  const [error, setError] = useState(null);
  const [busy, setBusy] = useState(false);
  const set = (k) => (e) => setForm({ ...form, [k]: e.target.value });

  const submit = async (e, creds) => {
    e?.preventDefault();
    setBusy(true); setError(null);
    try {
      if (mode === "login" || creds) await login(creds?.email ?? form.email, creds?.password ?? form.password);
      else await register(form);
      navigate("/dashboard");
    } catch (err) {
      setError(err);
    } finally { setBusy(false); }
  };

  return (
    <div className="auth">
      <section className="auth-brand">
        <Wordmark size={26} light />
        <div className="auth-hero">
          <h1>Accept payments.<br />Stop fraud before it costs you.</h1>
          <p>PayGuard scores every transaction in real time, routes risky ones to human review and keeps a full audit trail of who decided what.</p>
          <ul>
            <li><Radar size={18} /> Real-time fraud scoring with explainable reasons</li>
            <li><Fingerprint size={18} /> Role-based access and a complete audit trail</li>
            <li><Zap size={18} /> Idempotent payments and signed webhooks</li>
            <li><ShieldCheck size={18} /> No card data stored: minimal PCI scope</li>
          </ul>
          <div className="bands" aria-hidden="true">
            <span className="b ok">APPROVE <small>0.00-0.29</small></span>
            <span className="b warn">REVIEW <small>0.30-0.69</small></span>
            <span className="b bad">BLOCK <small>0.70-1.00</small></span>
          </div>
        </div>
        <small className="auth-foot">Guided fintech simulation: demo data only, no real payments.</small>
      </section>

      <section className="auth-form">
        <form onSubmit={submit} className="auth-card" noValidate>
          <div className="auth-tabs">
            <button type="button" className={mode === "login" ? "on" : ""} onClick={() => { setMode("login"); setError(null); }}>Sign in</button>
            <button type="button" className={mode === "register" ? "on" : ""} onClick={() => { setMode("register"); setError(null); }}>Create merchant account</button>
          </div>
          <h2>{mode === "login" ? "Welcome back" : "Start in SANDBOX"}</h2>
          <p className="muted">{mode === "login" ? "Sign in to your PayGuard workspace." : "Create a merchant and its first admin user."}</p>

          {mode === "register" && (
            <>
              <label>Business name<input value={form.merchantName} onChange={set("merchantName")} placeholder="Acme Commerce" required /></label>
              <label>Your full name<input value={form.fullName} onChange={set("fullName")} placeholder="Sofia Martin" required /></label>
            </>
          )}
          <label>Email<input id="email" type="email" value={form.email} onChange={set("email")} placeholder="you@company.com" autoComplete="email" required /></label>
          <label>Password<input id="password" type="password" value={form.password} onChange={set("password")} placeholder={mode === "register" ? "8+ characters, letter and number" : "Your password"} autoComplete={mode === "login" ? "current-password" : "new-password"} required /></label>

          {error && (
            <div className="form-error" role="alert">
              {error.message}
              {error.fieldErrors && <ul>{Object.entries(error.fieldErrors).map(([k, v]) => <li key={k}>{v}</li>)}</ul>}
            </div>
          )}

          <button className="btn primary block" type="submit" disabled={busy}>
            {busy ? "Please wait..." : mode === "login" ? "Sign in" : "Create account"} <ArrowRight size={16} />
          </button>

          {mode === "login" && (
            <div className="demo-box">
              <span>Try a demo account <small>(password Demo@1234)</small></span>
              <div>
                {DEMO.map(([label, email]) => (
                  <button type="button" key={email} disabled={busy} onClick={() => submit(null, { email, password: "Demo@1234" })}>{label}</button>
                ))}
              </div>
            </div>
          )}
        </form>
      </section>
    </div>
  );
}
