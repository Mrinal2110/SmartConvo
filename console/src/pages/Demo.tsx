// Demo data: made-up communities and posts (tagged demo, skipped by the learning loop) so Home, Discover and
// keywords have something to show while there are few real users. Loading and removing run in ~40 s steps.
import { useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Badge, Card, ErrorBox, Loading, PageHeader, ReasonDialog } from "../components/ui";
import { get, post } from "../lib/api";
import { num } from "../lib/format";
import type { DemoStatus, Role } from "../lib/types";

type Step = { done: boolean; counts: DemoStatus["counts"] };

export function Demo({ role, toast }: { role: Role; toast: (m: string) => void }) {
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ["demo"], queryFn: () => get<DemoStatus>("/demo") });
  const [running, setRunning] = useState<null | "load" | "remove">(null);
  const [steps, setSteps] = useState(0);
  const [err, setErr] = useState<unknown>(null);
  const [ask, setAsk] = useState<null | "load" | "remove">(null);
  const admin = role === "admin";

  async function run(action: "load" | "remove", reason: string) {
    setRunning(action); setSteps(0); setErr(null);
    try {
      for (let i = 0; i < 40; i++) {
        const r = await post<Step>(`/demo/${action}`, { reason });
        setSteps(i + 1);
        qc.setQueryData<DemoStatus>(["demo"], (d) => (d ? { ...d, counts: r.counts } : d));
        if (r.done) break;
      }
      toast(action === "load" ? "Demo data loaded." : "Demo data removed.");
      ["demo", "content", "library", "audit"].forEach((k) => qc.invalidateQueries({ queryKey: [k] }));
    } catch (e) {
      setErr(e);
    } finally {
      setRunning(null);
    }
  }

  const c = q.data?.counts;
  return (
    <>
      <PageHeader title="Demo data" sub="Made-up communities and posts for testing. Tagged demo, never used for learning, removable in one step." />
      {q.isLoading && <Loading />}
      {q.error && <ErrorBox error={q.error} />}
      {q.data && c && (
        <div className="grid gap-5">
          <Card title="In the cloud now">
            <div className="grid sm:grid-cols-4 gap-5">
              <Count label="Communities" value={c.communities} of={q.data.plan.communities} />
              <Count label="Posts" value={c.publications} of={q.data.plan.publications} />
              <Count label="Follows" value={c.follows} />
              {c.users !== undefined && <Count label="Made-up people" value={c.users} />}
              <div className="flex items-end">{c.publications ? <Badge tone="warn">Demo data is showing in the apps</Badge> : <Badge tone="ok">No demo data</Badge>}</div>
            </div>
          </Card>
          <Card title="What it adds">
            <ul className="text-sm grid gap-1 list-disc pl-5">
              <li>{q.data.plan.communities} made-up communities: schools, residents' societies, coaching centres, libraries, farmers' groups, clinics, job boards and ward offices.</li>
              <li>{q.data.plan.publications} posts (PDF notices and text updates) that use the app's keywords, with likes and saves.</li>
              <li>Every signed-in account follows all of them, and the most recent one gets "My demo notes" with 60 made-up followers.</li>
            </ul>
            {admin && (
              <div className="flex flex-wrap gap-2 mt-5">
                <button className="btn btn-primary btn-sm" disabled={!!running} onClick={() => setAsk("load")}>
                  {running === "load" ? `Loading… step ${steps}` : c.publications ? "Add anything missing" : "Load demo data"}
                </button>
                <button className="btn btn-error btn-outline btn-sm" disabled={!!running || !c.publications} onClick={() => setAsk("remove")}>
                  {running === "remove" ? `Removing… step ${steps}` : "Remove all demo data"}
                </button>
              </div>
            )}
            {running && <p className="text-xs muted mt-3">Big jobs run in steps of about 40 seconds. Keep this page open.</p>}
            {!!err && <div className="mt-3"><ErrorBox error={err} /></div>}
          </Card>
          {admin && <GiveAccount toast={toast} />}
        </div>
      )}
      <ReasonDialog open={!!ask} danger={ask === "remove"} title={ask === "remove" ? "Remove all demo data?" : "Load demo data?"}
        body={ask === "remove" ? "Every demo community, post and follow goes, with saves and reactions on them. Real data stays." : "Adds the made-up communities and posts to the live cloud. Anything already there is skipped."}
        confirm={ask === "remove" ? "Remove" : "Load"} onCancel={() => setAsk(null)}
        onConfirm={({ note }) => { const a = ask!; setAsk(null); run(a, note); }} />
    </>
  );
}

function Count({ label, value, of }: { label: string; value: number; of?: number }) {
  return (
    <div>
      <div className="eyebrow">{label}</div>
      <div className="text-3xl tabular-nums mt-1">{num(value)}</div>
      {of !== undefined && <div className="text-xs muted">of {num(of)} in the plan</div>}
    </div>
  );
}

/** Give one tester account the demo data (Bru: "add dummy users to the new testing accounts"). */
function GiveAccount({ toast }: { toast: (m: string) => void }) {
  const qc = useQueryClient();
  const [username, setUsername] = useState("");
  const [busy, setBusy] = useState<null | "link" | "people">(null);
  const [err, setErr] = useState<unknown>(null);
  const [last, setLast] = useState<string | null>(null);
  const name = username.trim().replace(/^@/, "").toLowerCase();
  async function go(action: "link" | "people") {
    setBusy(action); setErr(null); setLast(null);
    try {
      const r = await post<{ result: Record<string, unknown> }>(`/demo/account/${action}`, { username: name, reason: `demo ${action} for @${name}` });
      const msg = action === "link" ? `@${name} now follows every demo community and owns "My demo notes".`
        : `@${name} now has 60 made-up followers and 40 friends.`;
      setLast(msg); toast(msg);
      ["demo", "content", "audit"].forEach((k) => qc.invalidateQueries({ queryKey: [k] }));
      void r;
    } catch (e) { setErr(e); } finally { setBusy(null); }
  }
  return (
    <Card title="Give a tester account the demo data">
      <p className="text-sm muted mb-3">Type the account's @username from the app. Both steps can be repeated; nothing is added twice.</p>
      <div className="flex flex-wrap items-center gap-2">
        <input className="input input-sm input-bordered w-64" placeholder="@username" value={username} aria-label="Tester username"
          onChange={(e) => setUsername(e.target.value)} />
        <button className="btn btn-sm btn-primary" disabled={!name || !!busy} onClick={() => go("link")}>
          {busy === "link" ? "Linking…" : "Follow all demo communities"}</button>
        <button className="btn btn-sm btn-outline" disabled={!name || !!busy} onClick={() => go("people")}>
          {busy === "people" ? "Adding…" : "Add 60 made-up people (followers + friends)"}</button>
      </div>
      {last && <p className="text-sm mt-3">{last}</p>}
      {!!err && <div className="mt-3"><ErrorBox error={err} /></div>}
    </Card>
  );
}
