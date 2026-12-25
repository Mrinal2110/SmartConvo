import { useInfiniteQuery, useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { Drawer, Empty, Find, Head, KV, Loaded, Pager, Seg, Tick, useDesk, usePages, useSettled } from "../components/ui";
import { del, get, post, qs } from "../lib/api";
import { useModeration, useRoom } from "../lib/desk";
import { num, plural, PLATFORM_LABEL, when } from "../lib/format";
import type { Page, Platform, UserRow } from "../lib/types";

export function FindPerson({ find }: { find: string }) {
  return <><Head title="Find a person" sub="Open one to see details, strikes and actions." /><Directory start={find} /></>;
}
const whoIs = (p: { name?: string; username?: string | null; uid: string }) => p.name || (p.username ? `@${p.username}` : `Account ${p.uid.slice(0, 6)}`);

// ------------------------------------------------------------------ looking someone up

type Show = "all" | "nodetails" | "off";
const ROWS = 10;

function Directory({ start }: { start: string }) {
  const { open } = useRoom();
  const [show, setShow] = useState<Show>("all");
  const [text, setText] = useState(start);
  const q = useSettled(text.trim());
  const list = useInfiniteQuery({
    queryKey: ["users", show, q],
    queryFn: ({ pageParam }) => get<Page<UserRow>>(`/users${qs({ q, show: show === "all" ? "" : show, cursor: pageParam })}`),
    initialPageParam: "", getNextPageParam: (p) => p.next ?? undefined, enabled: q.length !== 1,
  });
  const got = list.data?.pages.flatMap((p) => p.items) ?? [];
  const total = list.data?.pages[0]?.total ?? null;
  const { page, rows, more, setPage } = usePages(list, got, ROWS);
  return (
    <>
      <div className="bulk"><Find label="Name, username or email" value={text} onChange={(v) => { setText(v); setPage(0); }} />
        <Seg label="Show" value={show} onChange={(v) => { setShow(v); setPage(0); }} options={[["all", "Everyone"], ["nodetails", "No details"], ["off", "Disabled"]]} /></div>
      <Loaded q={list}>
        {rows.length ? <>
          <table className="stack">
            <thead><tr><th>Name</th><th>Country</th><th>Joined</th><th className="n">Files</th></tr></thead>
            <tbody>{rows.map((u) => (
              <tr key={u.uid} className={u.disabled ? "off" : ""}>
                <td><button className="link" onClick={() => open({ kind: "person", uid: u.uid })}>{whoIs(u)}</button> {u.role && <span className="meta">{u.role === "admin" ? "Admin" : "Moderator"}</span>}<br />
                  <span className="meta">{[u.username ? `@${u.username}` : u.email_masked, u.strikes ? plural(u.strikes, "strike") : "", u.disabled ? "disabled" : "", u.came_by ? "QR code" : ""].filter(Boolean).join(" · ")}</span></td>
                <td className="hide">{u.place || <span className="meta">Not given</span>}</td><td className="hide">{when(u.created_at)}</td>
                <td className="n num hide">{num(u.space?.files ?? 0)}</td>
              </tr>
            ))}</tbody>
          </table>
          <Pager page={page} size={ROWS} shown={rows.length} total={total} more={more} busy={list.isFetchingNextPage} onPage={setPage} />
        </> : <Empty>{q ? `Nobody matches “${q}”.` : "Nobody here."}</Empty>}
      </Loaded>
    </>
  );
}

const SIGN_IN: Record<string, string> = { "google.com": "Google", phone: "Phone", password: "Email", anonymous: "Guest" };

export function PersonDrawer({ uid, onClose }: { uid: string; onClose: () => void }) {
  const { me } = useRoom();
  const { ask, act, say } = useDesk();
  const [seen, setSeen] = useState<{ email?: string; mobile?: string }>({});
  const q = useQuery({ queryKey: ["user", uid], queryFn: () => get<UserRow>(`/users/${uid}`) });
  const u = q.data;
  const who = u ? whoIs({ ...u, name: u.name || [u.registration?.first_name, u.registration?.last_name].filter(Boolean).join(" ") }) : "Person";
  const reveal = (kind: "email" | "mobile") => ask({
    title: `Show ${who}’s ${kind === "email" ? "email" : "number"}?`, body: "Your reason is kept in Record.", note: "Reason", noteNeeded: true, yes: "Show",
    run: async ({ note }) => { const r = await post<Record<string, string>>(`/users/${uid}/reveal-${kind}`, { reason: note }); setSeen({ ...seen, [kind]: r[kind] || "None" }); },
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
  const place = u?.registration ? [u.registration.city, u.registration.state, u.registration.country].filter(Boolean).join(", ") : u?.place;
  return (
    <Drawer title={<>{who} {u?.tick?.on && <Tick />}</>} onClose={onClose} sub={u && [u.username && `@${u.username}`, u.role && (u.role === "admin" ? "Admin" : "Moderator"), u.disabled && "disabled"].filter(Boolean).join(" · ")}>
      <Loaded q={q}>{u && <>
        <PersonTick u={u} who={who} />
        <div><h3 style={{ marginBottom: 10 }}>Details they registered with</h3><KV rows={[
          ["Email", seen.email ?? (u.email_masked ? <>{u.email_masked} <button className="link" onClick={() => reveal("email")}>Show</button></> : "None")],
          !!u.registration?.mobile_masked && ["Mobile", seen.mobile ?? <>{u.registration.mobile_masked} <button className="link" onClick={() => reveal("mobile")}>Show</button></>],
          ["Country", place || "Not given yet"], ["Joined", when(u.created_at)],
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
