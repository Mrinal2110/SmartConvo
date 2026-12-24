import { keepPreviousData, useInfiniteQuery, useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { Drawer, Empty, Find, Head, KV, Loaded, Pager, Problem, Seg, Switch, Tick, useDesk, usePages, useSettled } from "../components/ui";
import { del, get, post, put, qs } from "../lib/api";
import { useAccess, useModeration, useRoom } from "../lib/desk";
import { num, plural, PLATFORM_LABEL, when } from "../lib/format";
import type { AccessOptions, Group, GroupFull, Match, Matched, Page, Person, Platform, UserRow } from "../lib/types";

export function GiveAccess({ group }: { group: string }) {
  return <><Head title="Give access" sub="Only admins have Community until you give it. Everyone else has Home and My Space." /><Give key={group} saveTo={group} /></>;
}
export function FindPerson({ find }: { find: string }) {
  return <><Head title="Find a person" sub="Open one to see details, strikes and actions." /><Directory start={find} /></>;
}
export function GroupsPage() {
  return <><Head title="Groups" sub="Turn a whole round of testers on or off." /><Groups /></>;
}

const whoIs = (p: { name?: string; username?: string | null; uid: string }) => p.name || (p.username ? `@${p.username}` : `Account ${p.uid.slice(0, 6)}`);
const useGroups = () => useQuery({ queryKey: ["access", "groups"], queryFn: () => get<{ items: Group[] }>("/access/groups") });

// ------------------------------------------------------------------ choosing many people at once

type Say = { order: NonNullable<Match["order"]>; limit: number; place: string; days: string; did: NonNullable<Match["did"]>; seed: number };
const MAX = 500;
/** Up to this many names are shown before "Show more". */
const NAMES = 24;

function Give({ saveTo }: { saveTo: string }) {
  const give = useAccess();
  const options = useQuery({ queryKey: ["access", "options"], queryFn: () => get<AccessOptions>("/access/options") });
  const groups = useGroups();
  const [on, setOn] = useState(true);
  const what = "community";
  const [by, setBy] = useState<Match["by"]>("filter");
  const [say, setSay] = useState<Say>({ order: "new", limit: 50, place: "", days: "", did: "", seed: 1 });
  const [paste, setPaste] = useState("");
  const [typed, setTyped] = useState("");
  const [picked, setPicked] = useState<Person[]>([]);
  const [out, setOut] = useState<string[]>([]);
  const [all, setAll] = useState(false);
  const [save, setSave] = useState(saveTo);
  const [name, setName] = useState("");
  const [busy, setBusy] = useState(false);

  const list = [...new Set(paste.split(/[\s,;]+/).map((x) => x.replace(/^@|[<>"']/g, "")).filter(Boolean))];
  const body: Match = by === "filter"
    ? { what, on, by, order: say.order, limit: say.limit, place: say.place, joined_days: say.days === "" ? null : Number(say.days), did: say.did, seed: say.seed }
    : by === "list" ? { what, on, by, list: list.slice(0, MAX) } : { what, on, by, q: typed.trim(), limit: 6 };
  const ready = by === "filter" ? say.limit > 0 : by === "list" ? list.length > 0 : typed.trim().length > 1;
  const asked = useSettled(JSON.stringify(body));
  const found = useQuery({
    queryKey: ["access", "match", asked], enabled: ready, placeholderData: keepPreviousData,
    queryFn: () => post<Matched>("/access/match", JSON.parse(asked)),
  });
  const fresh = asked === JSON.stringify(body) && !found.isPlaceholderData && !found.isFetching;
  const match = ready ? found.data : undefined;
  const people = by === "name" ? picked : match?.people ?? [];
  const go = people.filter((p) => !out.includes(p.uid));
  const settled = by === "name" || fresh;
  const late = go.filter((p) => !p.details).length;
  const shown = all || people.length <= NAMES + 4 ? people : people.slice(0, NAMES);

  const reset = () => { setOut([]); setAll(false); };
  const change = (x: Partial<Say>) => { setSay({ ...say, ...x }); reset(); };
  const clear = () => { setPicked([]); setTyped(""); setPaste(""); reset(); };
  const list_ = groups.data?.items ?? [];
  const target = on ? list_.find((g) => g.id === save) : undefined;
  const run = async () => {
    setBusy(true);
    const ok = await give(what, on, go.map((p) => p.uid), go.length === 1 ? whoIs(go[0]!) : `${num(go.length)} people`,
      !on || !save ? {} : target ? { group: target.id } : { new_group: name.trim() || `Round ${list_.length + 1}` });
    setBusy(false);
    if (ok) { clear(); setSave(""); setName(""); }
  };
  const verb = on ? "Give" : "Take", prep = on ? "to" : "from";
  return (
    <section>
      <div className="pickbar">
        <Seg label="Give or take away" value={on ? "give" : "take"} onChange={(v) => { setOn(v === "give"); setPicked([]); reset(); }} options={[["give", "Give"], ["take", "Take away"]]} />
        <Seg label="How to choose" value={by} onChange={(v) => { setBy(v); reset(); }} options={[["filter", "Describe them"], ["list", "Paste a list"], ["name", "Type names"]]} />
      </div>
      {by === "filter" ? (
        <p className="say">
          {verb} Community {prep}{" "}
          <input aria-label="How many" type="text" inputMode="numeric" maxLength={3} value={say.limit || ""} onChange={(e) => change({ limit: Math.min(MAX, parseInt(e.target.value) || 0) })} />{" "}
          <select aria-label="Which" value={say.order} onChange={(e) => change({ order: e.target.value as Say["order"] })}>
            <option value="new">newest</option><option value="active">most active</option><option value="old">earliest</option><option value="random">random</option></select>{" "}
          people from <select aria-label="Place" value={say.place} onChange={(e) => change({ place: e.target.value })}>
            <option value="">anywhere</option>{options.data?.places.map((p) => <option key={p}>{p}</option>)}</select>{" "}
          who joined <select aria-label="Joined" value={say.days} onChange={(e) => change({ days: e.target.value })}>
            <option value="">any time</option><option value="1">in the last day</option><option value="7">in the last 7 days</option><option value="30">in the last 30 days</option></select>{" "}
          <select aria-label="Did" value={say.did} onChange={(e) => change({ did: e.target.value as Say["did"] })}>
            <option value="">with no other rule</option><option value="week">and opened dore this week</option><option value="files">and added files</option><option value="details">and gave their details</option></select>
        </p>
      ) : (
        <>
          <div className="bulk"><span>{verb} Community {prep} these people</span></div>
          {by === "list" ? (
            <label className="lb">Emails or usernames, in any order<textarea className="f" rows={4} spellCheck={false} value={paste} onChange={(e) => { setPaste(e.target.value); reset(); }} /></label>
          ) : (
            <>
              <label className="lb" style={{ maxWidth: 420 }}>Name or username<input className="f" type="search" autoComplete="off" value={typed} onChange={(e) => setTyped(e.target.value)} /></label>
              {ready && match && <Suggestions people={match.people.filter((p) => !picked.some((x) => x.uid === p.uid))} pick={(p) => { setPicked([...picked, p]); setTyped(""); }} />}
            </>
          )}
        </>
      )}
      <div className="res" aria-busy={!settled}>
        {!!found.error && ready && <Problem error={found.error} retry={() => found.refetch()} />}
        <div className="top" aria-live="polite">
          <b>{go.length ? <mark>{plural(go.length, "person", "people")}</mark> : ready && !settled ? "Looking" : "Nobody yet"}</b>
          <span className="meta">{[
            by === "filter" && match && `${num(match.matches)} match`,
            people.length > go.length && `${people.length - go.length} left out`,
            by === "list" && !!match?.already && `${num(match.already)} ${on ? "already have it" : "don’t have it"}`,
            by === "list" && list.length > MAX && `only the first ${MAX} are read`,
            on && !!late && `${num(late)} get in once they give their details`,
          ].filter(Boolean).join(" · ")}</span>
          {by === "filter" && say.order === "random" && <button className="link" onClick={() => change({ seed: say.seed + 1 })}>Pick others</button>}
          {by !== "filter" && !!people.length && <button className="link" onClick={clear}>Start over</button>}
        </div>
        {by === "list" && !!match?.missing.length && <p style={{ marginTop: 8 }}><b style={{ fontWeight: 600 }}>Not found:</b> {match.missing.slice(0, 6).join(", ")}{match.missing.length > 6 && ` and ${match.missing.length - 6} more`}</p>}
        {people.length ? <><p className="meta" style={{ marginTop: 8 }}>Tap a name to leave it out.</p>
          <div className="chips">
            {shown.map((p) => (
              <button key={p.uid} aria-pressed={!out.includes(p.uid)} title={`${p.place || "No place given"}, joined ${when(p.created_at)}`}
                onClick={() => setOut(out.includes(p.uid) ? out.filter((x) => x !== p.uid) : [...out, p.uid])}>{whoIs(p)}</button>
            ))}
            {people.length > shown.length && <button className="more" onClick={() => setAll(true)}>Show {people.length - shown.length} more</button>}
          </div></> : <div style={{ height: 18 }} />}
        <div className="give">
          {on && <label className="lb">Group<select className="f" value={save} onChange={(e) => setSave(e.target.value)}>
            <option value="">Don’t save</option><option value="new">New group</option>{list_.map((g) => <option key={g.id} value={g.id}>{g.name}</option>)}</select></label>}
          {on && save === "new" && <label className="lb">Group name<input className="f" maxLength={40} value={name} placeholder={`Round ${list_.length + 1}`} onChange={(e) => setName(e.target.value)} /></label>}
          <button className={`b ${on ? "k" : "kstop"}`} disabled={!go.length || !settled || busy} onClick={run}>{busy ? "Working" : `${on ? "Give to" : "Take from"} ${go.length || ""}`}</button>
        </div>
      </div>
    </section>
  );
}

function Suggestions({ people, pick }: { people: Person[]; pick: (p: Person) => void }) {
  if (!people.length) return <p className="meta" style={{ marginTop: 8 }}>Nobody by that name to choose.</p>;
  return <div className="chips" style={{ marginBottom: 0 }}>{people.map((p) => <button key={p.uid} onClick={() => pick(p)}>{whoIs(p)} <span className="meta">{p.place}</span></button>)}</div>;
}

// ------------------------------------------------------------------ groups

type Change = { community?: boolean; remove_uids?: string[] };
function useGroupChange() {
  const { act } = useDesk();
  return (id: string, body: Change, done: string) => {
    let undo = "";
    return act(async () => { undo = (await put<{ undo: string }>(`/access/groups/${id}`, body)).undo; }, done, () => post("/access/undo", { undo }));
  };
}
function GroupSwitch({ g }: { g: Group }) {
  const change = useGroupChange();
  return <Switch label={`Community for ${g.name}`} on={g.community}
    onChange={(on) => change(g.id, { community: on }, `${on ? "Gave" : "Took"} Community ${on ? "to" : "from"} ${g.name}, ${plural(g.count, "person", "people")}`)} />;
}

function Groups() {
  const { open } = useRoom();
  const q = useGroups();
  return (
      <Loaded q={q}>
        {q.data?.items.length ? <>
          <div className="grps"><div className="gh meta" aria-hidden="true"><span /><span>Community</span></div></div>
          <ul className="grps">{q.data.items.map((g) => (
            <li key={g.id}><div><button className="link" onClick={() => open({ kind: "group", id: g.id })}>{g.name}</button><br />
              <span className="meta">{plural(g.count, "person", "people")}</span></div>
              <GroupSwitch g={g} /></li>
          ))}</ul><p style={{ marginTop: 14 }}><a className="link" href="#people">Choose people for a new group</a></p></> : <Empty>Choose people under <a className="link" href="#people">Give access</a> and save them as a group.</Empty>}
      </Loaded>
  );
}

export function GroupDrawer({ id, onClose }: { id: string; onClose: () => void }) {
  const { ask, act } = useDesk();
  const change = useGroupChange();
  const [all, setAll] = useState(false);
  const q = useQuery({ queryKey: ["access", "groups", id], queryFn: () => get<GroupFull>(`/access/groups/${id}`) });
  const g = q.data;
  const remove = () => ask({
    title: `Delete ${g!.name}?`, yes: "Delete", stop: true,
    body: "The people stay. Anyone who had Community only through this group loses it.",
    run: async () => {
      let undo = "";
      const ok = await act(async () => { undo = (await del<{ undo: string }>(`/access/groups/${id}`)).undo; }, `Deleted the group ${g!.name}`, () => post("/access/undo", { undo }));
      if (!ok) throw new Error("The group is still there. Try again.");
      onClose();
    },
  });
  return (
    <Drawer title={g?.name ?? "Group"} sub={g && plural(g.count, "person", "people")} onClose={onClose}>
      <Loaded q={q}>{g && <>
        <div className="gates"><h3>Community</h3><GroupSwitch g={g} /></div>
        <div>
          <h3>People</h3>
          {g.people.length ? <><p className="meta">Tap a name to take that person out of the group.</p>
            <div className="chips">
              {(all ? g.people : g.people.slice(0, 40)).map((p) => <button key={p.uid} title={p.place || "No place given"} onClick={() => change(g.id, { remove_uids: [p.uid] }, `Took ${whoIs(p)} out of ${g.name}`)}>{whoIs(p)}</button>)}
              {!all && g.people.length > 40 && <button className="more" onClick={() => setAll(true)}>Show {g.people.length - 40} more</button>}
            </div></> : <p className="meta">Nobody is in it yet.</p>}
        </div>
        <div className="acts2"><a className="b" style={{ color: "inherit", textDecoration: "none" }} href={`#people?group=${g.id}`} onClick={onClose}>Add people</a><button className="b stop" onClick={remove}>Delete group</button></div>
      </>}</Loaded>
    </Drawer>
  );
}

// ------------------------------------------------------------------ looking someone up

type Show = "all" | "community" | "none" | "nodetails" | "off";
const ROWS = 10;

function Directory({ start }: { start: string }) {
  const { open } = useRoom();
  const give = useAccess();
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
        <Seg label="Show" value={show} onChange={(v) => { setShow(v); setPage(0); }} options={[["all", "Everyone"], ["community", "In Community"], ["none", "Not in"], ["nodetails", "No details"], ["off", "Disabled"]]} /></div>
      <Loaded q={list}>
        {rows.length ? <>
          <table className="stack">
            <thead><tr><th>Name</th><th>Place</th><th>Joined</th><th className="n">Files</th><th className="n">Community</th></tr></thead>
            <tbody>{rows.map((u) => (
              <tr key={u.uid} className={u.disabled ? "off" : ""}>
                <td><button className="link" onClick={() => open({ kind: "person", uid: u.uid })}>{whoIs(u)}</button> {u.role && <span className="meta">{u.role === "admin" ? "Admin" : "Moderator"}</span>}<br />
                  <span className="meta">{[u.username ? `@${u.username}` : u.email_masked, u.strikes ? plural(u.strikes, "strike") : "", u.disabled ? "disabled" : "", u.came_by ? "QR code" : ""].filter(Boolean).join(" · ")}</span></td>
                <td className="hide">{u.place || <span className="meta">Not given</span>}</td><td className="hide">{when(u.created_at)}</td>
                <td className="n num hide">{num(u.space?.files ?? 0)}</td>
                <td className="n">{!u.disabled && <Switch label={`Community for ${whoIs(u)}`} on={u.role === "admin" || !!u.community} disabled={u.role === "admin"} onChange={(on) => give("community", on, [u.uid], whoIs(u))} />}</td>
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
  const give = useAccess();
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
        {!u.disabled && u.role !== "admin" && (
          <div className="gates"><div><h3>Community</h3><p className="meta">{!u.community ? "They don’t see Community at all." : u.details_given ? "They can subscribe, post and make communities." : "Opens once they give their details."}</p></div>
            <Switch label="Community" on={!!u.community} onChange={(on) => give("community", on, [uid], who)} /></div>
        )}
        <PersonTick u={u} who={who} />
        <div><h3 style={{ marginBottom: 10 }}>Details they registered with</h3><KV rows={[
          ["Email", seen.email ?? (u.email_masked ? <>{u.email_masked} <button className="link" onClick={() => reveal("email")}>Show</button></> : "None")],
          !!u.registration?.mobile_masked && ["Mobile", seen.mobile ?? <>{u.registration.mobile_masked} <button className="link" onClick={() => reveal("mobile")}>Show</button></>],
          ["Place", place || "Not given yet"], ["Joined", when(u.created_at)],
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
