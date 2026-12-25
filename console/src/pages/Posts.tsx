import { useInfiniteQuery } from "@tanstack/react-query";
import { X } from "lucide-react";
import { useState } from "react";
import { Card, Days, Donut, Rows, span, Tile, Tiles } from "../components/charts";
import { File } from "../components/File";
import { Drawer, Empty, Find, Head, KV, Loaded, Pager, Seg, usePages, useSettled } from "../components/ui";
import { get, qs } from "../lib/api";
import { OURS, reasonText, useModeration, useRoom } from "../lib/desk";
import { bytes, fileType, num, plural, POST_TYPES, type PostType, when } from "../lib/format";
import { ALL, type Choice, chosen, RANGES, typeParts, useChoice, usePostStats } from "../lib/stats";
import type { Page, Publication } from "../lib/types";
import { stateName } from "./Communities";
import { STATES } from "./Overview";
import { app } from "../lib/brand";

const SIZE = 10;

/** Charts first. The list only comes once a choice or a search has made it short enough to mean something. */
export function Posts({ query }: { query: URLSearchParams }) {
  const { open } = useRoom();
  const [c, pick] = useChoice(query);
  const [text, setText] = useState(query.get("q") ?? "");
  const q = useSettled(text.trim()), stats = usePostStats(c), s = stats.data;
  const few = !!s && s.total <= SIZE, listed = chosen(c) || !!q || few;
  const list = useInfiniteQuery({
    queryKey: ["posts", c.type, c.hashtag, c.status, c.first, c.last, q], enabled: listed,
    queryFn: ({ pageParam }) => get<Page<Publication>>(`/library/publications${qs({ q, status: c.status, type: c.type, hashtag: c.hashtag, first: c.first, last: c.last, cursor: pageParam })}`),
    initialPageParam: "", getNextPageParam: (p) => p.next ?? undefined,
  });
  const items = list.data?.pages.flatMap((p) => p.items) ?? [];
  const { page, rows, more, setPage } = usePages(list, items);
  const choose = (x: Partial<Choice>) => { setPage(0); pick(x); };
  const flip = <K extends "type" | "hashtag">(k: K, v: Choice[K]) => choose({ [k]: c[k] === v ? "" : v });
  const chips = [c.type && [POST_TYPES[c.type][0], { type: "" }], c.hashtag && [`#${c.hashtag}`, { hashtag: "" }], c.first && [span(c), { first: "", last: "" }], q && [`“${q}”`, null]].filter(Boolean) as [string, Partial<Choice> | null][];
  const made = s?.days.reduce((t, d) => t + d.count, 0) ?? 0, state = STATES.find(([k]) => k === c.status)![1];
  return (
    <>
      <Head title="Posts" sub={s ? `Click a chart to narrow it down. The other charts and the list follow. Counted ${when(s.at)}.` : "Counting"}><Find label="Find a post" value={text} onChange={(v) => { setText(v); setPage(0); }} />
        <Seg label="Range" value={c.days} onChange={(days) => choose({ days })} options={RANGES} /></Head>
      <Loaded q={stats}>{s && <>
        <Tiles>{STATES.map(([k, name]) => <Tile key={k} name={name} value={s.states[k]} hot={k === "waiting"} on={c.status === k} onClick={() => choose({ status: k })}
          sub={{ ready: "Everyone can see them", waiting: "Staff must look first", hidden: "By reports or staff", removed: "Kept 30 days, then deleted" }[k]} />)}</Tiles>
        {!!chips.length && <div className="chosen"><span className="meta">Showing</span>{chips.map(([name, x]) => <button key={name} className="b" onClick={() => (x ? choose(x) : setText(""))} aria-label={`Clear ${name}`}>{name}<X className="i" aria-hidden /></button>)}
          <button className="link" onClick={() => { setText(""); choose({ ...ALL, days: c.days }); }}>Clear all</button></div>}
        <div className="cards">
          <Card title={`${state}, by day made`} note={`${num(made)} in ${RANGES.find(([n]) => n === c.days)![1]}`}>
            <Days steps={s.days} unit="posts" high={226} picked={c.first} onPick={(d) => choose(c.first === d.first ? { first: "", last: "" } : { first: d.first, last: d.last })} /></Card>
          <Card title="Kinds of post"><Donut parts={typeParts(s)} unit="posts" picked={c.type} onPick={(k) => flip("type", k as PostType)} /></Card>
          <Card title="Hashtags in these posts" note="Most used"><Rows parts={s.hashtags.slice(0, 6).map((t) => ({ key: t.tag, name: `#${t.tag}`, value: t.count }))} picked={c.hashtag} onPick={(k) => flip("hashtag", k)} empty="No hashtags in these posts." /></Card>
        </div>
        {listed ? <section className="listed">
          <div className="sh"><h2>{q ? `Posts that match “${q}”` : plural(s.total, "post")}</h2><span className="meta">Newest first</span></div>
          <Loaded q={list}>
            {items.length ? (
              <table className="stack">
                <thead><tr><th>Post</th><th>By</th><th>Posted</th><th className="n">Opened</th><th className="n">Useful</th><th className="n">Reports</th></tr></thead>
                <tbody>{rows.map((p) => (
                  <tr key={p.id}>
                    <td><button className="link" onClick={() => open({ kind: "post", item: p })}>{p.title || "No title"}</button><br />
                      <span className="meta">{[p.community_name, (p.files ?? 1) > 1 ? `${p.files} files` : fileType(p.kind, p.mime), p.kind === "file" && bytes(p.size_all ?? p.size)].filter(Boolean).join(" · ")}</span></td>
                    <td className="hide">{p.author === OURS ? app() : p.author_name || "–"}</td><td className="hide">{when(p.published_at ?? p.created_at)}</td>
                    <td className="n num hide">{num(p.opened ?? 0)}</td><td className="n num hide">{num(p.useful ?? 0)}</td><td className="n num">{p.reports ? <mark>{num(p.reports)}</mark> : 0}</td>
                  </tr>
                ))}</tbody>
              </table>
            ) : <Empty>{q ? `No post matches “${q}”.` : "No posts here."}</Empty>}
            <Pager page={page} size={SIZE} shown={rows.length} total={q ? null : s.total} more={more} busy={list.isFetchingNextPage} onPage={setPage} />
          </Loaded>
        </section> : <p className="hint">Choose a state, a kind, a hashtag or a day above to see its posts here.</p>}
      </>}</Loaded>
    </>
  );
}

export function PostDrawer({ p, onClose }: { p: Publication; onClose: () => void }) {
  const { admin, open } = useRoom();
  const m = useModeration();
  const ours = p.author === OURS;
  const author = ours ? app() : p.author_name || p.author || "–";
  const gone = !!p.purged_at;
  return (
    <Drawer title={p.title || "No title"} sub={`${fileType(p.kind, p.mime)}${p.size ? ` · ${bytes(p.size_all ?? p.size)}` : ""} · ${stateName(p.status)}`} onClose={onClose}>
      {gone ? <p className="meta">The file was deleted {when(p.purged_at)}.</p> : p.status !== "draft" && <File pid={p.id} />}
      <KV rows={[
        ["Community", p.community_name ? <a className="link" href={`#communities?q=${encodeURIComponent(p.community_name)}`} onClick={onClose}>{p.community_name}</a> : "–"],
        ["Posted by", admin && p.author_uid && !ours ? <button className="link" onClick={() => open({ kind: "person", uid: p.author_uid! })}>{author}</button> : author],
        ["Posted", when(p.published_at ?? p.created_at)],
        ["Opened", `${num(p.opened ?? 0)} people`], ["Useful", num(p.useful ?? 0)], ["Reposted", num(p.reposts ?? 0)], ["Reports", num(p.reports)],
        ["Saving", p.allow_saving ? "Readers may keep a copy" : "Off"],
        p.status === "removed" && ["Removed", `${when(p.removed_at)}. ${reasonText(p.removed_reason)}`],
        !gone && p.status === "removed" && !!p.purge_after && ["Deleted for good", `${when(p.purge_after)}, unless you put it back`],
      ]} />
      <div className="acts2">
        {p.status === "removed" ? <button className="b k" disabled={gone} onClick={() => m.putBack("publication", p.id, p.title)}>Put back</button>
          : <button className="b stop" onClick={() => m.removePost(p)}>Remove post</button>}
      </div>
    </Drawer>
  );
}
