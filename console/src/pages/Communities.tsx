import { useInfiniteQuery } from "@tanstack/react-query";
import { X } from "lucide-react";
import { useState } from "react";
import { Card, Rows, Tile, Tiles } from "../components/charts";
import { Drawer, Empty, Find, Head, KV, Loaded, Pager, Seg, Tick, usePages, useSettled } from "../components/ui";
import { get, qs } from "../lib/api";
import { read } from "../lib/controls";
import { OURS, reasonText, useModeration, useRoom } from "../lib/desk";
import { num, plural, when } from "../lib/format";
import { useCommunityStats } from "../lib/stats";
import { COMMUNITY_KINDS, type Community, type CommunityKind, type Page } from "../lib/types";
import { app } from "../lib/brand";
import { type Draft, SettingRow, useMark, useSettings } from "./Controls";
import { useNewCommunity } from "./Post";
import { useTickRequests } from "./Waiting";

type Show = "all" | "ours" | "asked" | "verified" | "hidden" | "removed";
const SIZE = 10;
const wantsTick = (c: Community) => !c.verified && c.status === "active" && !!c.check?.proof;
const kindName = (k?: string) => COMMUNITY_KINDS[k as CommunityKind] ?? "–";
export const stateName = (s: string | null) =>
  ({ active: "Up", ready: "Up", hidden: "Hidden", removed: "Removed", withdrawn: "Taken down by owner", draft: "Not posted", waiting: "Waiting for you", private: "Kept private by owner", failed: "Failed" })[s ?? ""] ?? s ?? "–";

/** [write] opens Post with this community chosen. */
export function Communities({ find, start, at, draft, setDraft, write }: { find: string; start: string; at: string; draft: Draft; setDraft: (d: Draft) => void; write: (id: string) => void }) {
  const { admin, open } = useRoom();
  const newCommunity = useNewCommunity();
  const [show, setShow] = useState<Show>("all");
  const [text, setText] = useState(find);
  const [kind, setKind] = useState(Object.hasOwn(COMMUNITY_KINDS, start) ? start : "");
  const q = useSettled(text.trim()), stats = useCommunityStats(), s = stats.data, asked = useTickRequests().data;
  const listed = show !== "all" || !!kind || !!q || (!!s && s.total <= SIZE);
  const list = useInfiniteQuery({
    queryKey: ["communities", show, kind, q], enabled: listed,
    queryFn: ({ pageParam }) => get<Page<Community>>(`/library/communities${qs({
      q, cursor: pageParam, kind, status: show === "removed" || show === "hidden" ? show : "", tick: show === "asked" || show === "verified" ? show : "", ours: show === "ours" ? "true" : "" })}`),
    initialPageParam: "", getNextPageParam: (p) => p.next ?? undefined,
  });
  const items = list.data?.pages.flatMap((p) => p.items) ?? [];
  const { page, rows, more, setPage } = usePages(list, items);
  const turn = (x: Show) => { setShow(show === x ? "all" : x); setKind(""); setText(""); setPage(0); };
  return (
    <>
      <Head title="Communities" sub={s ? `Click a number or a kind to see its communities. Counted ${when(s.at)}.` : "Counting"}><Find label="Find a community" value={text} onChange={setText} />
        {admin && <button className="b k" onClick={() => newCommunity(() => { setText(""); setShow("ours"); })}>New community</button>}</Head>
      <Loaded q={stats}>{s && <>
        <Tiles>
          <Tile name="Communities" value={s.total} sub={plural(s.follows, "subscription")} on={show === "all"} onClick={() => { setShow("all"); setKind(""); setText(""); setPage(0); }} />
          <Tile name="Want the tick" value={asked?.length} hot sub="They gave a link to check" on={show === "asked"} onClick={() => turn("asked")} />
          <Tile name="Verified" value={s.verified} sub="Have the tick" on={show === "verified"} onClick={() => turn("verified")} />
          <Tile name="Hidden" value={s.hidden} sub="By reports or staff" on={show === "hidden"} onClick={() => turn("hidden")} />
          <Tile name="Removed" value={s.removed} sub="By staff" on={show === "removed"} onClick={() => turn("removed")} />
        </Tiles>
        <div className="cards half">
          <Card title="Kinds of community"><Rows parts={s.kinds.map((k) => ({ key: k.kind, name: COMMUNITY_KINDS[k.kind], value: k.count })).sort((a, b) => b.value - a.value)} picked={kind} onPick={(k) => { setShow("all"); setText(""); setPage(0); setKind(kind === k ? "" : k); }} /></Card>
          <Card title="Most subscribers"><Rows parts={s.top.map((c) => ({ key: c.handle, name: c.name, value: c.followers }))} onPick={(h) => { setShow("all"); setKind(""); setPage(0); setText(h); }} empty="No communities yet." /></Card>
        </div>
      </>}</Loaded>
      <div className="bulk"><Seg label="Whose" value={show === "ours" ? "ours" : "all"} onChange={(v) => { setShow(v as Show); setPage(0); }} options={[["all", "Everyone’s"], ["ours", `Made by ${app()}`]]} />
        {kind && <button className="b" onClick={() => setKind("")} aria-label={`Clear ${kindName(kind)}`}>{kindName(kind)}<X className="i" aria-hidden /></button>}</div>
      {!listed ? <p className="hint">Choose a number or a kind above, or search, to see communities here.</p> : <Loaded q={list}>
        {items.length ? (
          <table className="stack">
            <thead><tr><th>Community</th><th>Kind</th><th>Run by</th><th className="n">Subscribers</th><th className="n">Posts</th><th className="n">State</th>{admin && <th />}</tr></thead>
            <tbody>{rows.map((c) => (
              <tr key={c.id}>
                <td><button className="link" onClick={() => open({ kind: "community", item: c })}>{c.name}</button> {c.verified && <Tick />}<br /><span className="meta">@{c.handle}</span></td>
                <td className="hide">{kindName(c.kind)}</td><td className="hide">{(c.owner === OURS && app()) || c.owner_name || c.owner || "–"}</td>
                <td className="n num hide">{num(c.followers)}</td><td className="n num hide">{num(c.publications)}</td>
                <td className="n">{wantsTick(c) ? <mark>Wants tick</mark> : stateName(c.status)}</td>
                {admin && <td className="n wide">{canPost(c) && <button className="b" aria-label={`Post in ${c.name}`} onClick={() => write(c.id)}>Post here</button>}</td>}
              </tr>
            ))}</tbody>
          </table>
        ) : <Empty>{q ? `No community matches “${q}”.` : show === "ours" ? "You haven’t made a community yet." : "No communities here."}</Empty>}
        <Pager page={page} size={SIZE} shown={rows.length} total={kind && !q ? s?.kinds.find((k) => k.kind === kind)?.count : null} more={more} busy={list.isFetchingNextPage} onPage={setPage} />
      </Loaded>}
      {admin && <Each at={at} draft={draft} setDraft={setDraft} />}
    </>
  );
}

/** The most communities one person can make. It joins the other app changes, so it goes live with Publish. */
function Each({ at, draft, setDraft }: { at: string; draft: Draft; setDraft: (d: Draft) => void }) {
  const s = useSettings().data, key = "moderation.communities_total";
  useMark(at, !!s);
  if (!s || read(s, key) === undefined) return null;
  return <div style={{ marginTop: 28, borderBottom: "1px solid var(--rule)" }}><SettingRow id={key} s={s} draft={draft} setDraft={setDraft} /></div>;
}

/** Only the app's own communities: nobody posts in other people's from here. */
const canPost = (c: Community) => c.owner === OURS && c.status === "active";

export function CommunityDrawer({ c, onClose, write }: { c: Community; onClose: () => void; write: (id: string) => void }) {
  const { admin, open } = useRoom();
  const m = useModeration();
  const owner = (c.owner === OURS && app()) || c.owner_name || c.owner || "–";
  return (
    <Drawer title={<>{c.name} {c.verified && <Tick />}</>} sub={`@${c.handle} · ${kindName(c.kind)} · ${stateName(c.status)}`} onClose={onClose}>
      {c.description && <p>{c.description}</p>}
      {c.check && (
        <div>
          <h3 style={{ marginBottom: 10 }}>What they said about themselves</h3>
          <KV rows={[["Role", c.check.role || "Not given"], ["Official link", c.check.proof || "Not given"]]} />
          <p className="meta" style={{ marginTop: 8 }}>Open the link yourself before you give the tick. {app()} hasn’t checked it.</p>
        </div>
      )}
      <KV rows={[
        ["Run by", admin && c.owner_uid && c.owner !== OURS ? <button className="link" onClick={() => open({ kind: "person", uid: c.owner_uid! })}>{owner}</button> : owner],
        ["Subscribers", num(c.followers)],
        ["Posts", <a className="link" href={`#posts?q=${encodeURIComponent(c.name)}`} onClick={onClose}>{num(c.publications)}</a>],
        ["Made", when(c.created_at)],
        c.status === "removed" && ["Removed", `${when(c.removed_at)}. ${reasonText(c.removed_reason)}`],
      ]} />
      <div className="acts2">
        {c.status === "removed" ? <button className="b k" onClick={() => m.putBack("community", c.id, c.name)}>Put back</button> : <>
          {admin && canPost(c) && <button className="b k" onClick={() => { onClose(); write(c.id); }}>Post here</button>}
          {c.owner === OURS ? null : c.verified ? <button className="b" onClick={() => m.tick(c, false)}>Take tick away</button> : <button className="b k" onClick={() => m.tick(c, true)}>Give the tick</button>}
          <button className="b stop" onClick={() => m.removeCommunity(c)}>Remove community</button>
        </>}
      </div>
    </Drawer>
  );
}
