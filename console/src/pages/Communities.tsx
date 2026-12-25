import { useInfiniteQuery } from "@tanstack/react-query";
import { useState } from "react";
import { Drawer, Empty, Find, Head, KV, Loaded, Seg, Tick, useSettled } from "../components/ui";
import { get, qs } from "../lib/api";
import { read } from "../lib/controls";
import { OURS, reasonText, useModeration, useRoom } from "../lib/desk";
import { num, when } from "../lib/format";
import { COMMUNITY_KINDS, type Community, type CommunityKind, type Page } from "../lib/types";
import { app } from "../lib/brand";
import { type Draft, SettingRow, useMark, useSettings } from "./Controls";
import { useNewCommunity } from "./Post";

type Show = "all" | "ours" | "asked" | "verified" | "removed";
const wantsTick = (c: Community) => !c.verified && c.status === "active" && !!c.check?.proof;
const kindName = (k?: string) => COMMUNITY_KINDS[k as CommunityKind] ?? "–";
export const stateName = (s: string | null) =>
  ({ active: "Up", ready: "Up", hidden: "Hidden", removed: "Removed", withdrawn: "Taken down by owner", draft: "Not posted", waiting: "Waiting for you", private: "Kept private by owner", failed: "Failed" })[s ?? ""] ?? s ?? "–";

/** [write] opens Post with this community chosen. */
export function Communities({ find, at, draft, setDraft, write }: { find: string; at: string; draft: Draft; setDraft: (d: Draft) => void; write: (id: string) => void }) {
  const { admin, open } = useRoom();
  const newCommunity = useNewCommunity();
  const [show, setShow] = useState<Show>("all");
  const [text, setText] = useState(find);
  const q = useSettled(text.trim());
  const list = useInfiniteQuery({
    queryKey: ["communities", show, q],
    queryFn: ({ pageParam }) => get<Page<Community>>(`/library/communities${qs({
      q, cursor: pageParam, status: show === "removed" ? "removed" : "", tick: show === "asked" || show === "verified" ? show : "", ours: show === "ours" ? "true" : "" })}`),
    initialPageParam: "", getNextPageParam: (p) => p.next ?? undefined,
  });
  const items = list.data?.pages.flatMap((p) => p.items) ?? [];
  return (
    <>
      <Head title="Communities" sub={`Yours and everyone’s. You can make any number for ${app()} and post in them.`}><Find label="Find a community" value={text} onChange={setText} />
        {admin && <button className="b k" onClick={() => newCommunity(() => { setText(""); setShow("ours"); })}>New community</button>}</Head>
      {admin && <Each at={at} draft={draft} setDraft={setDraft} />}
      <div className="bulk"><Seg label="Show" value={show} onChange={setShow} options={[["all", "All"], ["ours", "Yours"], ["asked", "Wants tick"], ["verified", "Verified"], ["removed", "Removed"]]} /></div>
      <Loaded q={list}>
        {items.length ? (
          <table className="stack">
            <thead><tr><th>Community</th><th>Kind</th><th>Run by</th><th className="n">Subscribers</th><th className="n">Posts</th><th className="n">State</th>{admin && <th />}</tr></thead>
            <tbody>{items.map((c) => (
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
        {list.hasNextPage && <div className="more"><button className="b" disabled={list.isFetchingNextPage} onClick={() => list.fetchNextPage()}>Show older</button></div>}
      </Loaded>
    </>
  );
}

/** The most communities one person can make. It joins the other app changes, so it goes live with Publish. */
function Each({ at, draft, setDraft }: { at: string; draft: Draft; setDraft: (d: Draft) => void }) {
  const s = useSettings().data, key = "moderation.communities_total";
  useMark(at, !!s);
  if (!s || read(s, key) === undefined) return null;
  return <div style={{ marginBottom: 20, borderBottom: "1px solid var(--rule)" }}><SettingRow id={key} s={s} draft={draft} setDraft={setDraft} /></div>;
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
