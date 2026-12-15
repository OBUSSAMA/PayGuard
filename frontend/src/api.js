// Tiny API client. Sends the access token, refreshes it once when it expires (401), and normalizes errors.
const BASE = import.meta.env.VITE_API_URL || "";
const REFRESH_KEY = "payguard.refresh";

let accessToken = null;
let onSessionLost = () => {};
let refreshing = null;

export const session = {
  setAccess: (t) => { accessToken = t; },
  setRefresh: (t) => (t ? localStorage.setItem(REFRESH_KEY, t) : localStorage.removeItem(REFRESH_KEY)),
  getRefresh: () => localStorage.getItem(REFRESH_KEY),
  onLost: (fn) => { onSessionLost = fn; },
};

async function doRefresh() {
  const refreshToken = session.getRefresh();
  if (!refreshToken) return null;
  const res = await fetch(BASE + "/api/auth/refresh", {
    method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify({ refreshToken }),
  });
  if (!res.ok) return null;
  const data = await res.json();
  accessToken = data.accessToken;
  session.setRefresh(data.refreshToken);
  return data;
}

// One refresh at a time, even when several requests fail together
export function refreshSession() {
  if (!refreshing) refreshing = doRefresh().finally(() => { refreshing = null; });
  return refreshing;
}

export async function api(path, { method = "GET", body, headers = {}, meta = false, retry = true } = {}) {
  const res = await fetch(BASE + path, {
    method,
    headers: {
      ...(body !== undefined ? { "Content-Type": "application/json" } : {}),
      ...(accessToken ? { Authorization: `Bearer ${accessToken}` } : {}),
      ...headers,
    },
    body: body !== undefined ? JSON.stringify(body) : undefined,
  });

  if (res.status === 401 && retry && session.getRefresh() && !path.startsWith("/api/auth/")) {
    const ok = await refreshSession();
    if (ok) return api(path, { method, body, headers, meta, retry: false });
    onSessionLost();
  }
  if (!res.ok) {
    let err = {};
    try { err = await res.json(); } catch { /* not JSON */ }
    throw Object.assign(new Error(err.message || `Request failed (${res.status})`), {
      status: res.status, fieldErrors: err.fieldErrors, correlationId: err.correlationId || res.headers.get("X-Correlation-Id"),
    });
  }
  const data = res.status === 204 ? null : await res.json();
  return meta ? { data, replayed: res.headers.get("Idempotent-Replay") === "true", correlationId: res.headers.get("X-Correlation-Id") } : data;
}

export const qs = (params) => {
  const p = new URLSearchParams();
  Object.entries(params).forEach(([k, v]) => { if (v !== undefined && v !== null && v !== "") p.set(k, v); });
  const s = p.toString();
  return s ? "?" + s : "";
};
