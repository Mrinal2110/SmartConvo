import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { Badge, Card, ErrorBox, Loading, More, PageHeader, ReasonDialog } from "../components/ui";
import { del, get, post, put } from "../lib/api";
import { when } from "../lib/format";
import type { Settings as S, StaffRow } from "../lib/types";

const KINDS = ["publication", "note", "comment", "report"] as const;
const KIND_LABEL = { publication: "Publications", note: "Questions", comment: "Comments", report: "Reports" } as const;

export function Settings({ toast, me }: { toast: (m: string) => void; me: string }) {
  const q = useQuery({ queryKey: ["settings"], queryFn: () => get<S>("/settings") });
  return (
    <>
      <PageHeader title="Settings" sub="Changes apply within a minute on every server and are written to the audit log." />
      {q.isLoading && <Loading />}
      {q.error && <ErrorBox error={q.error} />}
      {q.data && (
        <div className="grid gap-3">
          <Switches s={q.data} toast={toast} />
          <Preview s={q.data} toast={toast} />
          <Legal s={q.data} toast={toast} />
          {q.data.editable && <Staff toast={toast} me={me} />}
          <More title="Moderation thresholds" sub="Auto-hide, new-account limits, strikes">
            <Thresholds s={q.data} toast={toast} />
          </More>
          <More title="Data and services" sub="Retention, Google Analytics, App Check">
            <Info s={q.data} />
          </More>
        </div>
      )}
    </>
  );
}

export function useSave(toast: (m: string) => void) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (body: Partial<Pick<S, "moderation" | "switches" | "home" | "ink_button" | "motion" | "files" | "chat" | "access" | "legal">> & { reason?: string }) => put<{ changed: string[] }>("/settings", body),
    onSuccess: (r) => {
      qc.invalidateQueries({ queryKey: ["settings"] });
      qc.invalidateQueries({ queryKey: ["audit"] });
      toast(r.changed.length ? "Saved." : "Nothing changed.");
    },
  });
}

function Switches({ s, toast }: { s: S; toast: (m: string) => void }) {
  const save = useSave(toast);
  const [ask, setAsk] = useState<null | keyof S["switches"]>(null);
  const rows: { key: keyof S["switches"]; title: string; body: string }[] = [
    { key: "publishing_paused", title: "Pause publishing", body: "No new communities or publications. Reading, following and questions keep working." },
    { key: "usage_paused", title: "Pause analytics intake", body: "The apps' usage events are accepted and dropped. Nothing new is stored." },
    { key: "premium_gate", title: "Lock Home and Community", body: "Off: everyone signed in gets both. On: Home shows a few posts, then asks for the person's details. Community opens only for people you allow in Users. Owners and admins of a community are allowed when you turn this on. My Space is never locked." },
  ];
  return (
    <Card title="Pause switches">
      <ul className="divide-y divide-hairline">
        {rows.map((r) => (
          <li key={r.key} className="flex items-start justify-between gap-4 py-3">
            <div>
              <div className="font-medium flex items-center gap-2">{r.title}{s.switches[r.key] && <Badge tone="danger">On</Badge>}</div>
              <div className="text-sm muted">{r.body}</div>
            </div>
            <input type="checkbox" className="toggle toggle-error mt-1" checked={s.switches[r.key]} disabled={!s.editable || save.isPending}
              aria-label={r.title} onChange={() => setAsk(r.key)} />
          </li>
        ))}
      </ul>
      {save.error && <ErrorBox error={save.error} />}
      <ReasonDialog open={!!ask} danger={!!ask && !s.switches[ask]} title={ask && s.switches[ask] ? "Turn this off?" : "Turn this on?"}
        confirm={ask && s.switches[ask] ? "Turn off" : "Turn on"} busy={save.isPending} onCancel={() => setAsk(null)}
        onConfirm={({ note }) => { save.mutate({ switches: { ...s.switches, [ask!]: !s.switches[ask!] }, reason: note }); setAsk(null); }} />
    </Card>
  );
}

/** How much of Home a person sees before giving their details (Bru, 22 Dec). The server stops there, not only the app. */
function Preview({ s, toast }: { s: S; toast: (m: string) => void }) {
  const save = useSave(toast);
  const [n, setN] = useState(s.access.preview_posts);
  useEffect(() => setN(s.access.preview_posts), [s.access.preview_posts]);
  const [lo, hi] = s.bounds.preview_posts ?? [10, 30];
  const ok = Number.isInteger(n) && n >= lo && n <= hi;
  return (
    <Card title="Before registration">
      <label className="block max-w-sm">
        <span className="text-sm font-medium">Posts shown on Home</span>
        <input type="number" className="input input-sm w-full mt-1 tabular-nums" min={lo} max={hi} value={n} disabled={!s.editable}
          onChange={(e) => setN(Number(e.target.value))} />
        <span className="text-xs muted">The newest posts for the hashtags they picked, {lo} to {hi}. This matters only while the lock is on.</span>
      </label>
      {save.error && <div className="mt-3"><ErrorBox error={save.error} /></div>}
      {s.editable && (
        <div className="flex justify-end mt-4">
          <button className="btn btn-primary btn-sm" disabled={!ok || n === s.access.preview_posts || save.isPending}
            onClick={() => save.mutate({ access: { preview_posts: n } })}>Save</button>
        </div>
      )}
    </Card>
  );
}

/** The Privacy policy and the Terms: public pages, read before signing in. The first text is a draft to edit. */
function Legal({ s, toast }: { s: S; toast: (m: string) => void }) {
  const save = useSave(toast);
  const [t, setT] = useState(s.legal);
  useEffect(() => setT(s.legal), [s.legal]);
  const dirty = t.privacy !== s.legal.privacy || t.terms !== s.legal.terms;
  const ok = !!t.privacy.trim() && !!t.terms.trim();
  return (
    <Card title="Privacy policy and terms">
      <p className="text-sm muted mb-4">Shown before signing in and in the app's Settings. Start a line with # to make it a heading. The first text is a draft: have a lawyer read it before the app is public.</p>
      <div className="grid gap-4 lg:grid-cols-2">
        {([["privacy", "Privacy policy"], ["terms", "Terms"]] as const).map(([k, label]) => (
          <label key={k} className="block">
            <span className="text-sm font-medium">{label}</span>
            <textarea className="textarea w-full mt-1 text-sm" rows={14} maxLength={40000} value={t[k]} disabled={!s.editable} onChange={(e) => setT({ ...t, [k]: e.target.value })} />
          </label>
        ))}
      </div>
      {save.error && <div className="mt-3"><ErrorBox error={save.error} /></div>}
      {s.editable && (
        <div className="flex justify-end mt-4">
          <button className="btn btn-primary btn-sm" disabled={!dirty || !ok || save.isPending} onClick={() => save.mutate({ legal: t })}>Save</button>
        </div>
      )}
    </Card>
  );
}

function Thresholds({ s, toast }: { s: S; toast: (m: string) => void }) {
  const save = useSave(toast);
  const [m, setM] = useState(s.moderation);
  useEffect(() => setM(s.moderation), [s.moderation]);
  const dirty = JSON.stringify(m) !== JSON.stringify(s.moderation);
  const field = (key: "auto_hide_reports" | "new_account_days" | "strict_after_strikes" | "communities_total", label: string, help: string) => (
    <label className="block">
      <span className="text-sm font-medium">{label}</span>
      <input type="number" className="input input-sm w-full mt-1 tabular-nums" min={s.bounds[key][0]} max={s.bounds[key][1]}
        value={m[key]} disabled={!s.editable} onChange={(e) => setM({ ...m, [key]: Number(e.target.value) })} />
      <span className="text-xs muted">{help}</span>
    </label>
  );
  return (
    <Card title="Moderation thresholds">
      <div className="grid md:grid-cols-2 gap-5">
        {field("auto_hide_reports", "Hide after reports", "Distinct reporters before an unverified item is hidden for review.")}
        {field("new_account_days", "New account period (days)", "Accounts younger than this get the lower daily limits.")}
        {field("strict_after_strikes", "Strikes before lower limits", "Upheld reports before an account gets the lower limits again.")}
        {field("communities_total", "Communities for each account", "In all, not each day. Ones that were removed count too.")}
      </div>
      <div className="overflow-x-auto mt-6">
        <table className="table table-sm">
          <thead><tr><th>Daily limit</th>{KINDS.map((k) => <th key={k} className="text-right">{KIND_LABEL[k]}</th>)}</tr></thead>
          <tbody>{(["limits_new", "limits_old"] as const).map((g) => (
            <tr key={g}>
              <td>{g === "limits_new" ? "New or struck accounts" : "Other accounts"}</td>
              {KINDS.map((k) => (
                <td key={k} className="text-right">
                  <input type="number" aria-label={`${g} ${k}`} className="input input-xs w-20 text-right tabular-nums" min={0} max={1000}
                    value={m[g][k]} disabled={!s.editable} onChange={(e) => setM({ ...m, [g]: { ...m[g], [k]: Number(e.target.value) } })} />
                </td>
              ))}
            </tr>
          ))}</tbody>
        </table>
      </div>
      {save.error && <div className="mt-3"><ErrorBox error={save.error} /></div>}
      {s.editable && (
        <div className="flex justify-end gap-2 mt-4">
          <button className="btn btn-ghost btn-sm" disabled={!dirty} onClick={() => setM(s.moderation)}>Undo changes</button>
          <button className="btn btn-primary btn-sm" disabled={!dirty || save.isPending} onClick={() => save.mutate({ moderation: m })}>Save</button>
        </div>
      )}
    </Card>
  );
}

function Staff({ toast, me }: { toast: (m: string) => void; me: string }) {
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ["staff"], queryFn: () => get<{ items: StaffRow[] }>("/staff") });
  const [email, setEmail] = useState("");
  const [role, setRole] = useState<"moderator" | "admin">("moderator");
  const [revoke, setRevoke] = useState<StaffRow | null>(null);
  const refresh = (msg: string) => { qc.invalidateQueries({ queryKey: ["staff"] }); qc.invalidateQueries({ queryKey: ["audit"] }); toast(msg); };
  const grant = useMutation({ mutationFn: () => post("/staff", { email: email.trim(), role }),
    onSuccess: () => { setEmail(""); refresh(`Role granted. They need to sign in to the console again.`); } });
  const rev = useMutation({ mutationFn: (uid: string) => del(`/staff/${uid}`), onSuccess: () => { setRevoke(null); refresh("Role revoked."); } });
  return (
    <Card title="Staff">
      {q.isLoading && <Loading />}
      {q.data && (
        <table className="table table-sm">
          <thead><tr><th>Email</th><th>Role</th><th>Since</th><th /></tr></thead>
          <tbody>{q.data.items.filter((s) => s.active).map((s) => (
            <tr key={s.uid}>
              <td>{s.email}</td>
              <td><Badge tone={s.role === "admin" ? "gold" : "plain"}>{s.role}</Badge></td>
              <td className="muted">{when(s.granted_at)}</td>
              <td className="text-right">{s.uid !== me && <button className="btn btn-ghost btn-xs" onClick={() => setRevoke(s)}>Revoke</button>}</td>
            </tr>
          ))}</tbody>
        </table>
      )}
      <form className="flex flex-wrap gap-2 mt-4 items-end" onSubmit={(e) => { e.preventDefault(); grant.mutate(); }}>
        <label className="flex-1 min-w-56">
          <span className="text-sm font-medium">Add someone</span>
          <input className="input input-sm w-full mt-1" type="email" required placeholder="Their Google account email"
            value={email} onChange={(e) => setEmail(e.target.value)} />
        </label>
        <select className="select select-sm w-36" value={role} onChange={(e) => setRole(e.target.value as "admin" | "moderator")} aria-label="Role">
          <option value="moderator">Moderator</option><option value="admin">Admin</option>
        </select>
        <button className="btn btn-primary btn-sm" disabled={grant.isPending || !email.trim()}>Grant</button>
      </form>
      <p className="text-xs muted mt-2">They must have signed in to DoRe with Google once. Granting or revoking asks you to sign in again first.</p>
      {(grant.error || rev.error) && <div className="mt-3"><ErrorBox error={grant.error || rev.error} /></div>}
      <ReasonDialog open={!!revoke} danger title={`Revoke ${revoke?.email ?? ""}?`} confirm="Revoke" busy={rev.isPending}
        body="They lose console access on their next click, and their sessions end." onCancel={() => setRevoke(null)}
        onConfirm={() => revoke && rev.mutate(revoke.uid)} />
    </Card>
  );
}

function Info({ s }: { s: S }) {
  const i = s.info;
  return (
    <Card title="Data and services">
      <dl className="grid sm:grid-cols-[16rem_1fr] gap-y-2 text-sm">
        <dt className="muted">Usage events kept</dt><dd>{i.usage_retention_days} days, then deleted automatically</dd>
        <dt className="muted">Audit log kept</dt><dd>{i.audit_retention_days} days</dd>
        <dt className="muted">Removed files kept</dt><dd>{i.removed_hold_days} days, so takedowns can be undone</dd>
        <dt className="muted">Google Analytics forwarding</dt><dd>{i.ga4_forwarding ? `On for ${i.ga4_platforms.join(", ")}` : "Off"}</dd>
        <dt className="muted">App Check</dt><dd className="capitalize">{i.appcheck_mode}</dd>
      </dl>
      <p className="text-xs muted mt-3">These are set when the server is deployed, not here.</p>
    </Card>
  );
}
