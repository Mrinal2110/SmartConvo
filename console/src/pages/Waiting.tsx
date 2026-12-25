// Everything that waits for a yes or no, one line each: who, what they did, how long ago, and the actions beside it.
import { ChevronRight, FileText, Flag, type LucideIcon, Mail, BadgeCheck, EyeOff, TriangleAlert } from "lucide-react";
import { useQuery } from "@tanstack/react-query";
import { type ReactNode, useEffect, useState } from "react";
import { Empty, Head, Loaded, Meter, Pager, Seg } from "../components/ui";
import { get } from "../lib/api";
import { FREE, useCapacity, useSpeed, wait } from "../lib/capacity";
import { type Opened, canHide, reasonLabel, useModeration, useRoom } from "../lib/desk";
import { ago, big, bytes, left, plural } from "../lib/format";
import type { Alarm, Community, Page, RemovalRequest, ReportItem, TickRow, WaitingFile } from "../lib/types";
import { useSettings } from "./Controls";
import { ASKED } from "./Reports";
import { tried } from "./Safety";
import { app } from "../lib/brand";

export const useReports = () => useQuery({ queryKey: ["reports"], queryFn: () => get<{ items: ReportItem[] }>("/reports"), refetchInterval: 60_000 });
/** From people without an account: the public page "Remove content". */
export const useRequests = () => useQuery({ queryKey: ["removal-requests"], queryFn: () => get<{ items: RemovalRequest[] }>("/removal-requests"), refetchInterval: 60_000 });
export const useWaitingFiles = () => useQuery({ queryKey: ["waiting-files"], queryFn: () => get<{ items: WaitingFile[] }>("/waiting-files"), refetchInterval: 60_000 });
export const useAlarms = (admin: boolean) => useQuery({ queryKey: ["alarms"], queryFn: () => get<{ items: Alarm[] }>("/alarms"), refetchInterval: 60_000, enabled: admin });
/** People who applied for the tick. */
export const usePeopleTicks = () => useQuery({ queryKey: ["ticks", "asked"], queryFn: () => get<{ items: TickRow[] }>("/ticks?show=asked"), refetchInterval: 60_000 });
/** Communities that gave an official link and are still waiting for a yes or no. */
export const useTickRequests = () => useQuery({
  queryKey: ["communities", "asked"], queryFn: () => get<Page<Community>>("/library/communities?tick=asked"), refetchInterval: 60_000,
  select: (p) => p.items.filter((c) => !c.verified && c.status === "active" && !!c.check?.proof),
});

type Kind = "flag" | "alarm" | "request" | "file" | "report" | "tick";
type Thing = { kind: "alarm"; x: Alarm } | { kind: "file"; x: WaitingFile } | { kind: "flag"; x: WaitingFile } | { kind: "report"; x: ReportItem } | { kind: "request"; x: RemovalRequest } | { kind: "tick"; x: TickRow } | { kind: "tick"; community: true; x: Community };
export type Item = Thing & {
  id: string; reason: string; at: string; did: string; hidden?: boolean;
  /** Must be decided by then, or it is taken down by itself. These come first of all. */
  due?: string | null;
  /** Whose doing it is. key groups one person's things together. */
  by: { key: string; name: string; username: string; strikes: number; uid?: string | null };
};
const KINDS: Record<Kind, [string, LucideIcon]> = { alarm: ["Alarms", TriangleAlert], flag: ["Flagged pictures", EyeOff], request: ["Removal requests", Mail], file: ["Files to check", FileText], report: ["Reports", Flag], tick: ["Tick requests", BadgeCheck] };
const ORDER: Kind[] = ["alarm", "flag", "request", "file", "report", "tick"];
const NAMES: Record<string, string> = { flag: "Looks nude or sexual", alarm: "Break-out alarm", file: `${app()} can’t open it`, tick: "Applied for the tick", copyright: "Copied work", request: "Asked to remove something" };
const reasonName = (r: string) => NAMES[r] ?? reasonLabel(r);
const SAID: Record<string, string> = { flagged: "it looks nude or sexual", intimate: "nude or sexual, shown without agreement", minor: "harm to a child", underage: "under 18", copyright: "copied work", impersonation: "someone else’s identity", spam: "spam", abuse: "abuse or hate", privacy: "private information", other: "something else" };
const people = (n: number) => plural(n, "person", "people");

function report(r: ReportItem): Item {
  const found = !!r.reasons.flagged;
  const reasons = Object.entries(r.reasons).filter(([k]) => k !== "flagged").sort((a, b) => b[1] - a[1]), top = found ? "flagged" : reasons[0]?.[0] ?? "other";
  const said = reasons.map(([k, n], i) => `${i ? n : people(n)} said ${SAID[k] ?? reasonLabel(k).toLowerCase()}`).join(", ") || SAID.flagged!.replace(/^it/, "The check says it");
  const uid = r.owner_uid ?? (r.target === "photo" || r.target === "person" ? r.id : undefined);
  const what = r.target === "photo" ? "has a profile photo" : r.target === "person" ? "was reported" : r.target === "comment" ? `wrote “${r.text}”` : `${r.target === "community" ? "runs" : "posted"} “${r.title || "No title"}”`;
  return {
    kind: "report", x: r, id: `${r.target}:${r.id}`, reason: top, at: r.first_at, hidden: r.auto_hidden || r.status === "hidden",
    due: r.urgent ? r.due_at : null,
    did: `${what}. ${said}`,
    by: { key: uid ?? r.owner ?? r.id, name: r.owner_name || (r.target === "photo" ? r.title ?? "" : "") || "No name", username: r.owner_username ?? "", strikes: r.owner_strikes, uid },
  };
}
const request = (r: RemovalRequest): Item => ({
  kind: "request", x: r, id: `request:${r.id}`, reason: "request", at: r.created_at, due: r.due_at,
  did: `asked on the web page to remove something. ${ASKED[r.kind]}`,
  by: { key: r.email, name: r.name, username: "", strikes: 0 },
});
const file = (f: WaitingFile): Item => ({
  kind: f.reason === "flagged" ? "flag" : "file", x: f, id: `file:${f.id}`, reason: f.reason === "flagged" ? "flag" : "file", at: f.since, due: f.due_at, hidden: f.reason === "flagged",
  did: `wants to post “${f.title || "No title"}”. ${f.reason === "flagged" ? "It has a picture that looks nude or sexual" : f.reason === "not_checked" ? "Its pictures couldn’t be checked" : f.reason === "cant_open" ? "It is damaged, or locked with a password" : `${app()} doesn’t know this type`}`,
  by: { key: f.author_uid ?? f.author, name: f.author_name || f.author, username: f.author_username ?? "", strikes: f.author_strikes, uid: f.author_uid },
});
const alarm = (a: Alarm): Item => ({
  kind: "alarm", x: a, id: `alarm:${a.id}`, reason: "alarm", at: a.last_at, hidden: a.hidden,
  did: `${a.publication_id ? `posted “${a.title || "No title"}”` : "has a file not posted yet"}. Its code ${tried(a).replace("Tried", "tried")}`,
  by: { key: a.poster_uid ?? app(), name: a.poster_name || app(), username: a.poster_username ?? "", strikes: a.poster_strikes, uid: a.poster_uid },
});
export const personTick = (t: TickRow): Item => ({
  kind: "tick", x: t, id: `tick:${t.uid}`, reason: "tick", at: t.at ?? "", did: `applied for the tick. “${t.say}”${t.proof ? ` ${t.proof}` : ""}`,
  by: { key: t.uid, name: t.name || "No name", username: t.username ?? "", strikes: t.strikes, uid: t.uid },
});
export const communityTick = (c: Community): Item => ({
  kind: "tick", community: true, x: c, id: `community-tick:${c.id}`, reason: "tick", at: c.created_at, did: `applied for the tick for ${c.name}. ${[c.check?.role, c.check?.proof].filter(Boolean).join(", ")}`,
  by: { key: c.owner_uid ?? c.owner ?? c.id, name: c.owner_name || "No name", username: "", strikes: 0, uid: c.owner_uid },
});

/** All of it, oldest first in each kind. ready: every list has arrived. */
export function useWaiting() {
  const { admin } = useRoom();
  const q = { alarm: useAlarms(admin), file: useWaitingFiles(), report: useReports(), request: useRequests(), tick: usePeopleTicks(), groups: useTickRequests() };
  const items = [
    ...(admin ? q.alarm.data?.items ?? [] : []).map(alarm), ...(q.request.data?.items ?? []).map(request), ...(q.file.data?.items ?? []).map(file), ...(q.report.data?.items ?? []).map(report),
    ...(q.tick.data?.items ?? []).map(personTick), ...(q.groups.data ?? []).map(communityTick),
  ].sort((a, b) => Number(!a.due) - Number(!b.due) || (a.due && b.due ? a.due.localeCompare(b.due) : 0) || ORDER.indexOf(a.kind) - ORDER.indexOf(b.kind) || a.at.localeCompare(b.at));
  const used = [q.file, q.report, q.request, q.tick, q.groups, ...(admin ? [q.alarm] : [])];
  return { items, ready: used.every((x) => !!x.data), isLoading: used.some((x) => x.isLoading), error: used.find((x) => x.error)?.error ?? null, refetch: () => used.forEach((x) => void x.refetch()) };
}

const opened = (w: Item): Opened => w.kind === "tick" ? ("community" in w ? { kind: "community", item: w.x } : { kind: "person", uid: w.x.uid }) : { kind: w.kind === "flag" ? "file" : w.kind, item: w.x } as Opened;

/** Alarms, flagged pictures, removal requests and urgent reports are looked at one by one. */
const alone = (w: Item) => w.kind === "alarm" || w.kind === "request" || !!w.due;
/** What can be done to all of these at once: only when they are of one kind. */
function useBulk() {
  const m = useModeration();
  return (L: Item[]): { name: string; stop?: boolean; run: () => void }[] | null => {
    const kind = L[0]?.kind;
    if (!kind || L.some((w) => alone(w) || w.kind !== kind)) return null;
    if (kind === "report") { const R = L.map((w) => w.x as ReportItem); return [{ name: "Ignore", run: () => m.keep(R) }, { name: "Remove", stop: true, run: () => (R.length > 1 ? m.removeAll(R) : m.removeReported(R[0]!)) }]; }
    if (kind === "file") { const F = L.map((w) => w.x as WaitingFile); return [{ name: "Refuse", stop: true, run: () => m.refuseFiles(F) }, { name: "Post", run: () => m.postFiles(F) }]; }
    const go = (on: boolean) => () => m.ticks(L.filter((w) => !("community" in w)).map((w) => w.x as TickRow), L.filter((w) => "community" in w).map((w) => w.x as Community), on);
    return [{ name: "Not now", run: go(false) }, { name: "Approve", run: go(true) }];
  };
}

/** One line. Without onPick it has no box to choose it with. */
export function Row({ w, on, onPick }: { w: Item; on?: boolean; onPick?: (on: boolean) => void }) {
  const { open, admin } = useRoom();
  const m = useModeration();
  const Icon = KINDS[w.kind][1], see = () => open(opened(w)), can = w.kind !== "tick" || "community" in w || admin;
  const { by } = w, pick = onPick && !alone(w);
  let acts: ReactNode;
  if (w.kind === "alarm" || w.kind === "request" || w.kind === "flag" || w.due) acts = <button className="b k" onClick={see}>Look</button>; // no quick answer: a wrong "false alarm" puts a hostile file back on every phone
  else if (w.kind === "file") acts = <><button className="b stop" onClick={() => m.refuseFiles([w.x])}>Refuse</button><button className="b" onClick={() => m.postFiles([w.x])}>Post it</button></>;
  else if (w.kind === "report") acts = <><button className="b" onClick={() => m.keep([w.x])}>Ignore</button>
    {canHide(w.x) && <button className="b opt" onClick={() => m.hide(w.x)}>Hide</button>}<button className="b stop" onClick={() => m.removeReported(w.x)}>{w.x.target === "person" ? "Strike" : "Remove"}</button></>;
  else if ("community" in w) acts = <><button className="b" onClick={() => m.tickLater(w.x)}>Not now</button><button className="b" onClick={() => m.tick(w.x, true)}>Approve</button></>;
  else acts = <><button className="b" onClick={() => m.personLater(w.x)}>Not now</button><button className="b" onClick={() => m.personTick(w.x, true)}>Approve</button></>;
  const words = <><span><b>{by.name}</b> <span className="meta">{[by.username && `@${by.username}`, by.strikes > 0 && plural(by.strikes, "strike")].filter(Boolean).join(" · ")}</span>{w.due && <> <mark style={{ fontSize: 12, margin: 0 }}>{left(w.due)}</mark></>}{w.hidden && <> <mark style={{ fontSize: 12, margin: 0 }}>Hidden</mark></>}</span><em>{w.did}</em></>;
  return (
    <li className={`it ${on ? "on" : ""} ${w.kind === "alarm" ? "al" : ""} ${pick ? "" : "nochk"}`}>
      {pick ? <input type="checkbox" className="check" aria-label={`Choose: ${by.name} ${w.did}`} checked={!!on} onChange={(e) => onPick(e.target.checked)} /> : <span />}
      <Icon className="i" aria-hidden />
      {can ? <button className="o" title={w.did} onClick={see}>{words}</button> : <div className="o" title={w.did}>{words}</div>}
      <span className="ago num">{ago(w.at)}</span><div className="acts">{acts}</div>
    </li>
  );
}

const SIZE = 10;
type By = "one" | "who" | "why";

export function Waiting({ picked, setPicked }: { picked: string[]; setPicked: (ids: string[]) => void }) {
  const { admin } = useRoom();
  const all = useWaiting(), bulk = useBulk(), s = useSettings().data;
  const [kind, setKind] = useState<Kind | "all">("all");
  const [by, setBy] = useState<By>("one");
  const [page, setPage] = useState(0);
  const n = all.items.length, kinds = ORDER.filter((k) => all.items.some((w) => w.kind === k));
  const shown = kind !== "all" && !kinds.includes(kind) ? "all" : kind;
  const list = all.items.filter((w) => shown === "all" || w.kind === shown);
  const at = Math.min(page, Math.max(0, Math.ceil(list.length / SIZE) - 1)), here = list.slice(at * SIZE, at * SIZE + SIZE);
  const can = here.filter((w) => !alone(w)), soon = all.items.filter((w) => w.due).length, alarms = all.items.filter((w) => w.kind === "alarm").length;
  const chosen = all.items.filter((w) => picked.includes(w.id)), acts = chosen.length ? bulk(chosen) : null;
  const paused = s ? [!s.switches.premium_gate && "The lock is off, so everyone has everything.", s.switches.publishing_paused && "Posting is paused.", !s.switches.picture_check && "New pictures are not checked.", s.switches.usage_paused && "Usage counts are paused."].filter(Boolean).join(" ") : "";
  // Something decided or gone is no longer chosen.
  useEffect(() => { if (all.ready && chosen.length !== picked.length) setPicked(chosen.map((w) => w.id)); });
  const turn = (f: () => void) => { f(); setPage(0); setPicked([]); };
  return (
    <>
      <Head title={!all.ready ? "Waiting" : n ? <><mark>{plural(n, "thing")}</mark> waiting for you</> : "Nothing is waiting"}
        sub={<>{soon ? `Start with the ${soon > 1 ? `${soon} things` : "one thing"} at the top: decide ${soon > 1 ? "them" : "it"} before the time runs out. After that, sexual pictures are taken down by themselves.` : alarms ? `Start with the ${alarms > 1 ? `${alarms} alarms` : "alarm"}: posted code tried to leave its box.` : n ? "Oldest first in each kind. Tap a line to see more before you decide." : "New reports, files and requests show up here."}{paused && <> <mark>{paused}</mark></>}</>} />
      {admin && <Strip />}
      <Loaded q={all}>
        {!n ? <Empty>You are up to date.</Empty> : <>
          <div className="tabs" role="group" aria-label="Kind">
            {([["all", "All"], ...kinds.map((k) => [k, KINDS[k][0]])] as [Kind | "all", string][]).map(([k, name]) => (
              <button key={k} aria-pressed={k === shown} onClick={() => turn(() => setKind(k))}>{name} <b className="num">{k === "all" ? n : all.items.filter((w) => w.kind === k).length}</b></button>
            ))}
          </div>
          <div className="wbar">
            {by !== "one" ? <span className="meta">Open a line to see each one, or decide for all of them at once.</span> : !!can.length && (
              <label style={{ display: "flex", gap: 12, alignItems: "center", minHeight: 40, cursor: "pointer" }}>
                <input type="checkbox" className="check" checked={can.every((w) => picked.includes(w.id))} onChange={(e) => setPicked(e.target.checked ? can.map((w) => w.id) : [])} />Choose these {can.length}</label>
            )}
            <span className="sp" /><Seg label="Arrange" value={by} onChange={(v) => turn(() => setBy(v))} options={[["one", "One by one"], ["who", "By person"], ["why", "By reason"]]} />
          </div>
          {by === "one" ? <>
            <ul className="its">{here.map((w) => <Row key={w.id} w={w} on={picked.includes(w.id)} onPick={(on) => setPicked(on ? [...picked, w.id] : picked.filter((x) => x !== w.id))} />)}</ul>
            <Pager page={at} size={SIZE} shown={here.length} total={list.length} more={(at + 1) * SIZE < list.length} onPage={(p) => { setPage(p); setPicked([]); }} />
          </> : <Groups list={list} by={by} bulk={bulk} />}
        </>}
      </Loaded>
      {!!chosen.length && (
        <div id="slip"><div role="region" aria-label="Chosen"><div className="bar">
          <div className="t"><b style={{ fontWeight: 650 }}>{chosen.length} chosen</b>{!acts && <span className="meta"> Choose one kind at a time to act on them together.</span>}</div>
          <button className="b q" onClick={() => setPicked([])}>Clear</button>
          {acts?.map((a) => <button key={a.name} className={`b ${a.stop ? "stop" : ""}`} onClick={a.run}>{a.name} {chosen.length}</button>)}
        </div></div></div>
      )}
    </>
  );
}

function Groups({ list, by, bulk }: { list: Item[]; by: By; bulk: ReturnType<typeof useBulk> }) {
  const { admin, open } = useRoom();
  const groups = new Map<string, Item[]>();
  for (const w of list) { const k = by === "who" ? w.by.key : w.reason; groups.set(k, [...(groups.get(k) ?? []), w]); }
  const rows = [...groups].sort(([, a], [, b]) => Number(b.some((w) => w.due)) - Number(a.some((w) => w.due)) || Number(b[0]!.kind === "alarm") - Number(a[0]!.kind === "alarm") || b.length - a.length);
  return (
    <div>{rows.map(([k, W]) => {
      const p = by === "who" ? W[0]!.by : null, strikes = Math.max(...W.map((w) => w.by.strikes)), acts = W.length > 1 ? bulk(W) : null;
      const reasons = [...new Set(W.map((w) => w.reason))].map((r) => `${reasonName(r)} ${W.filter((w) => w.reason === r).length}`).join(", ");
      const oldest = ago([...W].sort((a, b) => a.at.localeCompare(b.at))[0]!.at);
      return (
        <details className="wg" key={k}>
          <summary><ChevronRight className="i" /><span className="t"><b>{p ? p.name : reasonName(k)}</b>{p && <> <span className="meta">{[p.username && `@${p.username}`, strikes > 0 && plural(strikes, "strike")].filter(Boolean).join(" · ")}</span></>}
            <em>{p ? reasons : `${people(new Set(W.map((w) => w.by.key)).size)}, oldest ${oldest === "now" ? "just now" : `${oldest} ago`}`}</em></span><span className="n num">{W.length}</span></summary>
          <div className="in">
            {(acts || (p?.uid && admin)) && <div className="all">{acts?.map((a) => <button key={a.name} className={`b ${a.stop ? "stop" : ""}`} onClick={a.run}>{a.name} all {W.length}</button>)}
              {p?.uid && admin && <button className="b q" onClick={() => open({ kind: "person", uid: p.uid! })}>Open person</button>}</div>}
            <ul className="its">{W.map((w) => <Row key={w.id} w={w} />)}</ul>
          </div>
        </details>
      );
    })}</div>
  );
}

/** How full and how fast folenzo is, in four numbers. Each opens its own page. */
function Strip() {
  const c = useCapacity(), sp = useSpeed(7).data;
  const d = c.data?.data, top = c.data?.rows.find((r) => r.full !== null);
  if (!d) return null;
  const slow = sp?.usual !== null && sp?.usual !== undefined ? wait(sp) : null;
  const tiles: [string, string, ReactNode, string, number | null][] = [
    ["caps", "People this month", big(d.ours.people), `of ${big(FREE.mau.cap)} free`, d.ours.people / FREE.mau.cap * 100],
    ["caps", "Files posted", big(d.ours.files), `${bytes(d.ours.bytes)} of 5 GB free`, d.ours.bytes / FREE.store.cap * 100],
    ["caps", "Fullest", top?.name ?? "–", top ? `${top.full! < 1 ? "Under 1" : Math.round(top.full!)}% used${d.connected ? "" : ", of the 2 counted"}` : "", top?.full ?? null],
    ["speed", "Speed", slow ? slow.good ? "Good" : <mark style={{ margin: 0 }}>Slow</mark> : "–", slow ? `Server answers in ${slow.usual}` : "Not measured yet", null],
  ];
  return <div className="strip num">{tiles.map(([to, name, value, note, full]) => <a key={name} href={`#${to}`}><span className="l">{name}</span><b>{value}</b>{full !== null && <Meter full={full} />}<span className="meta">{note}</span></a>)}</div>;
}
