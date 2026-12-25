// The only way the console reads or changes anything: /v1/admin on the same origin. The server checks
// the role on every call; this file only adds the tokens and turns errors into readable messages.
import { headers, reauth, refreshToken } from "./firebase";

export class ApiError extends Error {
  constructor(public status: number, message: string) {
    super(message);
  }
}

const DEMO = import.meta.env.DEV && import.meta.env.VITE_DEMO === "1";

async function once(method: string, path: string, body?: unknown): Promise<Response> {
  if (DEMO) return (await import("./demo")).demoFetch(method, path, body);
  return fetch(`/v1/admin${path}`, {
    method,
    headers: { ...(await headers()), ...(body !== undefined ? { "Content-Type": "application/json" } : {}) },
    body: body !== undefined ? JSON.stringify(body) : undefined,
    credentials: "omit",
    cache: "no-store",
  });
}

export async function api<T>(method: string, path: string, body?: unknown): Promise<T> {
  let r = await once(method, path, body);
  if (r.status === 401) {
    const detail = await r.clone().json().catch(() => ({}));
    if (detail.detail === "reauth") {
      await reauth(); // destructive actions need a sign-in under 10 minutes old
      await refreshToken();
      r = await once(method, path, body);
    }
  }
  if (!r.ok) {
    const d = await r.json().catch(() => ({}));
    const msg = typeof d.detail === "string" ? d.detail : `Request failed (${r.status})`;
    throw new ApiError(r.status, msg);
  }
  return r.json() as Promise<T>;
}

export const get = <T,>(path: string) => api<T>("GET", path);
export const post = <T,>(path: string, body: unknown = {}) => api<T>("POST", path, body);
export const put = <T,>(path: string, body: unknown) => api<T>("PUT", path, body);
export const del = <T,>(path: string, body: unknown = {}) => api<T>("DELETE", path, body);

/** A file's bytes as they are (official content uploads): no JSON, the file's own type. */
export async function putBytes<T>(path: string, data: ArrayBuffer, mime: string, method: "PUT" | "POST" = "PUT"): Promise<T> {
  if (DEMO) return (await (await import("./demo")).demoFetch(method, path, data)).json();
  const r = await fetch(`/v1/admin${path}`, {
    method, headers: { ...(await headers()), "Content-Type": mime }, body: data,
    credentials: "omit", cache: "no-store",
  });
  if (!r.ok) {
    const d = await r.json().catch(() => ({}));
    throw new ApiError(r.status, typeof d.detail === "string" ? d.detail : `Upload failed (${r.status})`);
  }
  return r.json() as Promise<T>;
}

export function qs(params: Record<string, string | number | null | undefined>): string {
  const p = new URLSearchParams();
  for (const [k, v] of Object.entries(params)) if (v !== null && v !== undefined && v !== "") p.set(k, String(v));
  const s = p.toString();
  return s ? `?${s}` : "";
}
