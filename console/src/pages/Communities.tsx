import { BadgeCheck } from "lucide-react";
import { useInfiniteQuery } from "@tanstack/react-query";
import { useState } from "react";
import { Drawer, Empty, Find, Head, KV, Loaded, Seg, useSettled } from "../components/ui";
import { get, qs } from "../lib/api";
import { DORE, reasonText, useModeration, useRoom } from "../lib/desk";
import { num, when } from "../lib/format";
import { COMMUNITY_KINDS, type Community, type CommunityKind, type Page } from "../lib/types";

type Show = "all" | "asked" | "verified" | "removed";
const wantsTick = (c: Community) => !c.verified && c.status === "active" && !!c.check?.proof;
const kindName = (k?: string) => COMMUNITY_KINDS[k as CommunityKind] ?? "–";
export const stateName = (s: string | null) =>
  ({ active: "Up", ready: "Up", hidden: "Hidden", removed: "Removed", withdrawn: "Taken down by owner", draft: "Not posted", waiting: "Waiting for you", private: "Kept private by owner", failed: "Failed" })[s ?? ""] ?? s ?? "–";
const Tick = () => <BadgeCheck className="i" style={{ verticalAlign: -4 }} aria-label="Verified" />;

export function Communities({ find }: { find: string }) {
  const { open } = useRoom();
  const [show, setShow] = useState<Show>("all");
  const [text, setText] = useState(find);
  const q = useSettled(text.trim());
  const list = useInfiniteQuery({
    queryKey: ["communities", show, q],
    queryFn: ({ pageParam }) => get<Page<Community>>(`/library/communities${qs({
      q, cursor: pageParam, status: show === "removed" ? "removed" : "", tick: show === "asked" || show === "verified" ? show : "" })}`),
    initialPageParam: "", getNextPageParam: (p) => p.next ?? undefined,
  });
  const items = list.data?.pages.flatMap((p) => p.items) ?? [];
  return (
    <>
      <Head title="Communities" sub="Who runs each one, what they said to get the tick, and whether it is up."><Find label="Find a community" value={text} onChange={setText} /></Head>
      <div className="bulk"><Seg label="Show" value={show} onChange={setShow} options={[["all", "All"], ["asked", "Wants tick"], ["verified", "Verified"], ["removed", "Removed"]]} /></div>
      <Loaded q={list}>
        {items.length ? (
          <table className="stack">
            <thead><tr><th>Community</th><th>Kind</th><th>Run by</th><th className="n">Followers</th><th className="n">Posts</th><th className="n">State</th></tr></thead>
            <tbody>{items.map((c) => (
              <tr key={c.id}>
                <td><button className="link" onClick={() => open({ kind: "community", item: c })}>{c.name}</button> {c.verified && <Tick />}<br /><span className="meta">@{c.handle}</span></td>
                <td className="hide">{kindName(c.kind)}</td><td className="hide">{(c.owner === DORE && "dore") || c.owner_name || c.owner || "–"}</td>
                <td className="n num hide">{num(c.followers)}</td><td className="n num hide">{num(c.publications)}</td>
                <td className="n">{wantsTick(c) ? <mark>Wants tick</mark> : stateName(c.status)}</td>
              </tr>
            ))}</tbody>
          </table>
        ) : <Empty>{q ? `No community matches “${q}”.` : "No communities here."}</Empty>}
        {list.hasNextPage && <div className="more"><button className="b" disabled={list.isFetchingNextPage} onClick={() => list.fetchNextPage()}>Show older</button></div>}
      </Loaded>
    </>
  );
}

export function CommunityDrawer({ c, onClose }: { c: Community; onClose: () => void }) {
  const { admin, open } = useRoom();
  const m = useModeration();
  const owner = (c.owner === DORE && "dore") || c.owner_name || c.owner || "–";
  return (
    <Drawer title={<>{c.name} {c.verified && <Tick />}</>} sub={`@${c.handle} · ${kindName(c.kind)} · ${stateName(c.status)}`} onClose={onClose}>
      {c.description && <p>{c.description}</p>}
      {c.check && (
        <div>
          <h3 style={{ marginBottom: 10 }}>What they said about themselves</h3>
          <KV rows={[["Role", c.check.role || "Not given"], ["Official link", c.check.proof || "Not given"]]} />
          <p className="meta" style={{ marginTop: 8 }}>Open the link yourself before you verify. dore hasn’t checked it.</p>
        </div>
      )}
      <KV rows={[
        ["Run by", admin && c.owner_uid && c.owner !== DORE ? <button className="link" onClick={() => open({ kind: "person", uid: c.owner_uid! })}>{owner}</button> : owner],
        ["Followers", num(c.followers)],
        ["Posts", <a className="link" href={`#posts?q=${encodeURIComponent(c.name)}`} onClick={onClose}>{num(c.publications)}</a>],
        ["Made", when(c.created_at)],
        c.status === "removed" && ["Removed", `${when(c.removed_at)}. ${reasonText(c.removed_reason)}`],
      ]} />
      <div className="acts2">
        {c.status === "removed" ? <button className="b k" onClick={() => m.putBack("community", c.id, c.name)}>Put back</button> : <>
          {c.verified ? <button className="b" onClick={() => m.tick(c, false)}>Take tick away</button> : <button className="b k" onClick={() => m.tick(c, true)}>Verify</button>}
          <button className="b stop" onClick={() => m.removeCommunity(c)}>Remove community</button>
        </>}
      </div>
    </Drawer>
  );
}
