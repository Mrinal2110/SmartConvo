import { useQuery } from "@tanstack/react-query";
import { Empty, Head, Loaded } from "../components/ui";
import { get } from "../lib/api";
import { useModeration, useRoom } from "../lib/desk";
import { num, pct } from "../lib/format";
import type { AccessOptions, Alarm, Community, Overview, Page, ReportItem, Settings, WaitingFile } from "../lib/types";
import { AlarmRow, FileRow } from "./Safety";
import { ReportRow } from "./Reports";

export const useReports = () => useQuery({ queryKey: ["reports"], queryFn: () => get<{ items: ReportItem[] }>("/reports"), refetchInterval: 60_000 });
export const useWaitingFiles = () => useQuery({ queryKey: ["waiting-files"], queryFn: () => get<{ items: WaitingFile[] }>("/waiting-files"), refetchInterval: 60_000 });
export const useAlarms = (admin: boolean) => useQuery({ queryKey: ["alarms"], queryFn: () => get<{ items: Alarm[] }>("/alarms"), refetchInterval: 60_000, enabled: admin });
/** Communities that gave an official link and are still waiting for a yes or no. */
export const useTickRequests = () => useQuery({
  queryKey: ["communities", "asked"], queryFn: () => get<Page<Community>>("/library/communities?tick=asked"), refetchInterval: 60_000,
  select: (p) => p.items.filter((c) => !c.verified && c.status === "active" && !!c.check?.proof),
});

export function Waiting() {
  const { admin } = useRoom();
  const reports = useReports();
  const ticks = useTickRequests();
  const files = useWaitingFiles();
  const alarms = useAlarms(admin);
  const r = reports.data?.items ?? [], t = ticks.data ?? [], f = files.data?.items ?? [], a = alarms.data?.items ?? [];
  const n = r.length + t.length + f.length + a.length;
  const ready = !!reports.data && !!ticks.data && !!files.data && (!admin || !!alarms.data);
  return (
    <>
      <Head title={!ready ? "Waiting" : n ? <><mark>{n} {n > 1 ? "things" : "thing"}</mark> waiting for you</> : "Nothing is waiting"}
        sub={n || !ready ? "Decide here, or open one to see more. Everything you do can be found in Record."
          : "Alarms, files dore can’t understand, reports and requests for the verified tick show up here."} />
      <div className="desk">
        <div>
          <Loaded q={alarms}>
            {!!a.length && <section><div className="sh"><h2>Break-out alarms</h2><span className="meta">Posted code tried to leave its box</span></div>
              <ul className="reg">{a.map((x) => <AlarmRow key={x.id} a={x} />)}</ul></section>}
          </Loaded>
          <Loaded q={files}>
            {!!f.length && <section><div className="sh"><h2>Files to check</h2><span className="meta">dore couldn’t understand these</span></div>
              <ul className="reg">{f.map((x) => <FileRow key={x.id} f={x} />)}</ul></section>}
          </Loaded>
          <Loaded q={reports}>
            {!!r.length && <section><div className="sh"><h2>Reports</h2><span className="meta">Oldest first</span></div>
              <ul className="reg">{r.map((x) => <ReportRow key={x.target + x.id} r={x} />)}</ul></section>}
          </Loaded>
          <Loaded q={ticks}>
            {!!t.length && <section><div className="sh"><h2>Verified tick</h2><span className="meta">Open their link yourself first</span></div>
              <ul className="reg">{t.map((c) => <TickRow key={c.id} c={c} />)}</ul></section>}
          </Loaded>
          {ready && !n && <Empty>You are up to date.</Empty>}
        </div>
        <aside><Week /><Now admin={admin} /></aside>
      </div>
    </>
  );
}

function TickRow({ c }: { c: Community }) {
  const { open } = useRoom();
  const m = useModeration();
  return (
    <li>
      <div className="t">
        <button className="link" onClick={() => open({ kind: "community", item: c })}>{c.name}</button>
        <span className="meta">Wants the verified tick · {c.check?.role || "role not given"} · {c.check?.proof}</span>
      </div>
      <div className="acts"><button className="b" onClick={() => m.tickLater(c)}>Not now</button><button className="b k" onClick={() => m.tick(c, true)}>Verify</button></div>
    </li>
  );
}

function Week() {
  const q = useQuery({ queryKey: ["overview", 7, "all"], queryFn: () => get<Overview>("/overview?days=7&platform=all") });
  const h = q.data?.headline;
  return (
    <section>
      <h2 style={{ marginBottom: 14 }}>Last 7 days</h2>
      <Loaded q={q}>
        {h && <dl className="fig num">
          <div><dt>people a day</dt><dd>{h.active_avg === null ? "–" : num(Math.round(h.active_avg))}</dd></div>
          <div><dt>questions asked</dt><dd>{num(h.questions)}</dd></div>
          <div><dt>got an answer</dt><dd>{h.found_rate === null ? "–" : pct(Math.round(h.found_rate * 100) / 100)}</dd></div>
          <div><dt>new posts</dt><dd>{num(q.data!.community.publication_publish)}</dd></div>
        </dl>}
      </Loaded>
    </section>
  );
}

function Now({ admin }: { admin: boolean }) {
  const s = useQuery({ queryKey: ["settings"], queryFn: () => get<Settings>("/settings") }).data;
  const a = useQuery({ queryKey: ["access", "options"], queryFn: () => get<AccessOptions>("/access/options"), enabled: admin }).data;
  if (!s) return null;
  const { premium_gate: gate, publishing_paused: pub, usage_paused: use } = s.switches;
  return (
    <section style={{ margin: 0 }}>
      <h2 style={{ marginBottom: 6 }}>App now</h2>
      <ul className="state">
        <li><span>Lock</span><b>{gate ? "On" : <mark>Off</mark>}</b></li>
        <li><span>Posting</span><b>{pub ? <mark>Paused</mark> : "Open"}</b></li>
        <li><span>Usage counts</span><b>{use ? <mark>Paused</mark> : "Counting"}</b></li>
        {a && <li><span>In Community</span><b className="num">{gate ? `${num(a.in_community)} of ${num(a.accounts)}` : "Everyone"}</b></li>}
        <li><span>Free posts</span><b className="num">{s.access.preview_posts}</b></li>
      </ul>
      {admin && <p style={{ display: "grid", gap: 8, marginTop: 8, justifyItems: "start" }}>
        <a className="link" href="#switches">Change switches</a><a className="link" href="#people">Give access</a></p>}
    </section>
  );
}
