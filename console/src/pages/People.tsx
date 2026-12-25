import { useInfiniteQuery, useQuery } from "@tanstack/react-query";
import { X } from "lucide-react";
import { useState } from "react";
import { Card, Days, Rows, Tile, Tiles } from "../components/charts";
import { Drawer, Empty, Find, Head, KV, Loaded, Pager, Tick, useDesk, usePages, useSettled } from "../components/ui";
import { del, get, post, qs } from "../lib/api";
import { useModeration, useRoom } from "../lib/desk";
import { usePeopleStats } from "../lib/stats";
import { num, plural, PLATFORM_LABEL, when, ROLE_NAME } from "../lib/format";
import type { Audience, Page, Platform, UserRow } from "../lib/types";

export function FindPerson({ find }: { find: string }) {
  return <Directory start={find} />;
}
const whoIs = (p: { name?: string; username?: string | null; uid: string }) => p.name || (p.username ? `@${p.username}` : `Account ${p.uid.slice(0, 6)}`);

// ------------------------------------------------------------------ looking someone up

type Show = "all" | "nodetails" | "off" | "strikes";
const NOWHERE = "Not given";
const ROWS = 10;

function Directory({ start }: { start: string }) {
  const { open } = useRoom();
  const [show, setShow] = useState<Show>("all");
  const [text, setText] = useState(start);
  const [place, setPlace] = useState("");
  const stats = usePeopleStats(true), s = stats.data;
  const joined = useQuery({ queryKey: ["audience", 30], queryFn: () => get<Audience>("/audience?days=30") }).data?.accounts;
  const q = useSettled(text.trim());
  const listed = show !== "all" || !!place || !!q || (!!s && s.total <= ROWS);
  const list = useInfiniteQuery({
    queryKey: ["users", show, place, q],
    queryFn: ({ pageParam }) => get<Page<UserRow>>(`/users${qs({ q, show: show === "all" ? "" : show, place, cursor: pageParam })}`),
    initialPageParam: "", getNextPageParam: (p) => p.next ?? undefined, enabled: listed && q.length !== 1,
  });
  const got = list.data?.pages.flatMap((p) => p.items) ?? [];
  const total = list.data?.pages[0]?.total ?? null;
  const { page, rows, more, setPage } = usePages(list, got, ROWS);
  const turn = (x: Show) => { setShow(show === x ? "all" : x); setPlace(""); setText(""); setPage(0); };
  return (
    <>
      <Head title="People" sub={s ? `Click a number or a country to see its people. Counted ${when(s.at)}.` : "Counting"}><Find label="Name, username or email" value={text} onChange={(v) => { setText(v); setPage(0); }} /></Head>
      <Loaded q={stats}>{s && <>
        <Tiles>
          <Tile name="Accounts" value={joined?.total ?? s.total} sub={joined && `${num(joined.new_in_range)} new in 30 days`} on={show === "all"} onClick={() => { setShow("all"); setPlace(""); setText(""); setPage(0); }} />
          <Tile name="With strikes" value={s.strikes} sub="Something was removed" on={show === "strikes"} onClick={() => turn("strikes")} />
          <Tile name="Disabled" value={joined?.disabled} sub="Can’t sign in" on={show === "off"} onClick={() => turn("off")} />
          <Tile name="No details yet" value={s.read - s.details} sub="Signed in, not finished" on={show === "nodetails"} onClick={() => turn("nodetails")} />
          <Tile name="Came by QR code" value={s.came_by_code} sub="See the QR code page" to="codes" />
        </Tiles>
        <div className="cards">
          <Card title="New accounts" note={joined && `${num(joined.new_in_range)} in 30 days`} wide><Days unit="accounts" steps={(joined?.signups ?? []).map((d) => ({ first: d.day, last: d.day, count: d.count }))} /></Card>
          <Card title="Countries" note={s.read < s.total ? `Of the first ${num(s.read)}` : undefined}><Rows parts={s.places.slice(0, 7).map((p) => ({ key: p.place || NOWHERE, name: p.place || NOWHERE, value: p.count }))} picked={place}
            onPick={(k) => { if (k === NOWHERE) return turn("nodetails"); setShow("all"); setText(""); setPage(0); setPlace(place === k ? "" : k); }} /></Card>
        </div>
      </>}</Loaded>
      {place && <div className="chosen"><span className="meta">Showing</span><button className="b" onClick={() => setPlace("")} aria-label={`Clear ${place}`}>{place}<X className="i" aria-hidden /></button></div>}
      {!listed ? <p className="hint">Choose a number or a country above, or search, to see people here.</p> : <Loaded q={list}>
        {rows.length ? <>
          <table className="stack">
            <thead><tr><th>Name</th><th>Country</th><th>Joined</th><th className="n">Files</th></tr></thead>
            <tbody>{rows.map((u) => (
              <tr key={u.uid} className={u.disabled ? "off" : ""}>
                <td><button className="link" onClick={() => open({ kind: "person", uid: u.uid })}>{whoIs(u)}</button> {u.role && <span className="meta">{ROLE_NAME[u.role]}</span>}<br />
                  <span className="meta">{[u.username ? `@${u.username}` : u.email_masked, u.strikes ? plural(u.strikes, "strike") : "", u.disabled ? "disabled" : "", u.came_by ? "QR code" : ""].filter(Boolean).join(" · ")}</span></td>
                <td className="hide">{u.place || <span className="meta">Not given</span>}</td><td className="hide">{when(u.created_at)}</td>
                <td className="n num hide">{num(u.space?.files ?? 0)}</td>
              </tr>
            ))}</tbody>
          </table>
          <Pager page={page} size={ROWS} shown={rows.length} total={total} more={more} busy={list.isFetchingNextPage} onPage={setPage} />
        </> : <Empty>{q ? `Nobody matches “${q}”.` : "Nobody here."}</Empty>}
      </Loaded>}
    </>
  );
}

const SIGN_IN: Record<string, string> = { "google.com": "Google", phone: "Phone", password: "Email", anonymous: "Guest" };

export function PersonDrawer({ uid, onClose }: { uid: string; onClose: () => void }) {
  const { me } = useRoom();
  const { ask, act, say } = useDesk();
  const [seen, setSeen] = useState<string | null>(null);
  const q = useQuery({ queryKey: ["user", uid], queryFn: () => get<UserRow>(`/users/${uid}`) });
  const u = q.data;
  const who = u ? whoIs({ ...u, name: u.name || [u.registration?.first_name, u.registration?.last_name].filter(Boolean).join(" ") }) : "Person";
  const reveal = () => ask({
    title: `Show ${who}’s email?`, body: "Your reason is kept in Record.", note: "Reason", noteNeeded: true, yes: "Show",
    run: async ({ note }) => { const r = await post<{ email?: string }>(`/users/${uid}/reveal-email`, { reason: note }); setSeen(r.email || "None"); },
  });
  const step = (path: string, reason: string) => post(`/users/${uid}/${path}`, { reason });
  const disable = () => ask({
    title: `Disable ${who}?`, body: "They are signed out everywhere and can’t sign in. Their posts stay up.", note: "Reason", noteNeeded: true, yes: "Disable", stop: true,
    run: async ({ note }) => { await step("disable", note); say(`Disabled ${who}`, () => step("enable", "Undone right away")); },
  });
  const typed = u?.username || uid.slice(0, 8);
  const erase = () => ask({
    title: `Erase ${who}?`, type: typed, note: "Reason", noteNeeded: true, yes: "Erase", stop: true,
    body: u!.communities?.length ? `Their account goes for good, with ${plural(u!.communities.length, "community", "communities")} they run and every post in them. This can’t be undone.`
      : "Their account, details, posts and comments are deleted for good. This can’t be undone.",
    run: async ({ note }) => { await del(`/users/${uid}`, { confirm: uid, reason: note }); onClose(); say(`Erased ${who}`); },
  });
  const phone = u && Object.entries(u.usage).sort((a, b) => (b[1]?.last_seen ?? "").localeCompare(a[1]?.last_seen ?? ""))[0];
  return (
    <Drawer title={<>{who} {u?.tick?.on && <Tick />}</>} onClose={onClose} sub={u && [u.username && `@${u.username}`, u.role && ROLE_NAME[u.role], u.disabled && "disabled"].filter(Boolean).join(" · ")}>
      <Loaded q={q}>{u && <>
        <PersonTick u={u} who={who} />
        <div><h3 style={{ marginBottom: 10 }}>Details they registered with</h3><KV rows={[
          ["Email", seen ?? (u.email_masked ? <>{u.email_masked} <button className="link" onClick={() => reveal()}>Show</button></> : "None")],
          ["Country", u.registration?.country || u.place || "Not given yet"], ["Joined", when(u.created_at)],
          u.came_by !== undefined && ["Came by", u.came_by ? "QR code" : "Another way"],
          ["Signs in with", u.providers.map((p) => SIGN_IN[p] ?? p).join(", ") || "–"],
          ["App", phone ? `${PLATFORM_LABEL[phone[0] as Platform]} ${phone[1]?.app_version ?? ""}, ${when(phone[1]?.last_seen)}` : "Doesn’t share usage"],
        ]} /></div>
        <div><h3 style={{ marginBottom: 10 }}>Activity</h3><KV rows={[
          ["Posts", num(u.publications ?? 0)],
          ["Communities", u.communities?.length ? u.communities.map((c) => <a key={c.id} className="link" style={{ display: "block" }} href={`#communities?q=${encodeURIComponent(c.handle)}`} onClick={onClose}>@{c.handle}</a>) : "None"],
          !!u.space && ["My Space", <span className="num">{plural(u.space.files, "file")}, {plural(u.space.pages, "page")}, {plural(u.space.words, "word")}, {plural(u.space.pictures, "picture")}, {plural(u.space.tables, "table")}, {plural(u.space.topics, "topic")}</span>],
          ["Strikes", <>{u.strikes} {u.strikes > 0 && <button className="link" onClick={() => act(() => step("strikes/reset", "Cleared from People"), `Cleared ${who}’s strikes`)}>Clear</button>}</>],
        ]} /></div>
        {uid === me.uid ? <p className="meta">This is you, so you can’t disable or erase it here.</p> : (
          <div className="acts2">
            {u.disabled ? <button className="b" onClick={() => act(() => step("enable", "Enabled from People"), `Enabled ${who}`)}>Enable account</button>
              : <button className="b stop" onClick={disable}>Disable account</button>}
            <button className="b stop" onClick={erase}>Erase everything</button>
          </div>
        )}
      </>}</Loaded>
    </Drawer>
  );
}

/** The tick: what they wrote when they applied, or the switch-off for one they have. */
function PersonTick({ u, who }: { u: UserRow; who: string }) {
  const m = useModeration(), t = u.tick, p = { uid: u.uid, name: who };
  if (!t || u.role === "admin") return u.role === "admin" ? <div className="gates"><div><h3>Tick</h3><p className="meta">Admins always have it.</p></div></div> : null;
  if (t.asked && !t.asked.later && !t.on) return (
    <div><h3 style={{ marginBottom: 8 }}>Applied for the tick</h3><p className="quote">“{t.asked.say}”</p>
      <p className="meta" style={{ marginTop: 8 }}>{t.asked.proof ? `Their link: ${t.asked.proof}. Open it yourself first.` : "They gave no link."}</p>
      <div className="acts2" style={{ marginTop: 12 }}><button className="b" onClick={() => m.personLater(p)}>Not now</button><button className="b k" onClick={() => m.personTick(p, true)}>Approve</button></div></div>
  );
  return (
    <div className="gates"><div><h3>Tick</h3><p className="meta">{t.on ? "Shows beside their name and on their posts." : t.asked?.later ? "They asked, and you said not now." : u.details_given ? "Off. They haven’t applied." : "Off. They haven’t given their details."}</p></div>
      {t.on ? <button className="b stop" onClick={() => m.personTick(p, false)}>Take away</button> : u.details_given && <button className="b" onClick={() => m.personTick(p, true)}>Give the tick</button>}</div>
  );
}
