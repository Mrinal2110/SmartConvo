import { Hash } from "lucide-react";
import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { Card, Rows, Tile, Tiles, Tree } from "../components/charts";
import { Empty, Find, Head, Loaded, Pager, Seg, useDesk, useSettled } from "../components/ui";
import { get, put, qs } from "../lib/api";
import { ago, hashtag, num, plural, when } from "../lib/format";
import { postsAt, useTagStats } from "../lib/stats";
import { COMMUNITY_KINDS, type Hashtag, type HashtagGroup, type Word } from "../lib/types";
import { app } from "../lib/brand";

type Show = "charts" | "pinned" | "hidden" | "words";
const ROWS = 10;

/** Groups as boxes, then the hashtags of one group, then their posts. */
export function Hashtags({ query }: { query: URLSearchParams }) {
  const { act } = useDesk();
  const [show, setShow] = useState<Show>("charts");
  const [group, setGroup] = useState(query.get("group") ?? "");
  const [text, setText] = useState(query.get("q") ?? "");
  const [page, setPage] = useState(0);
  const q = useSettled(text.replace("#", "").trim()), stats = useTagStats(), s = stats.data;
  const table = show === "pinned" || show === "hidden" || (show === "charts" && !!q);
  const list = useQuery({
    queryKey: ["hashtags", show, q], placeholderData: keepPreviousData, enabled: table,
    queryFn: () => get<{ items: Hashtag[]; total: number; editable: boolean }>(`/hashtags${qs({ kind: "all", show: show === "charts" ? "all" : show, q })}`),
  });
  const items = list.data?.items ?? [], at = Math.min(page, Math.max(0, Math.ceil(items.length / ROWS) - 1)), rows = items.slice(at * ROWS, at * ROWS + ROWS);
  const change = (t: Pick<Hashtag, "id" | "tag" | "pinned" | "hidden">, body: { pinned?: boolean; hidden?: boolean }, done: string) =>
    act(() => put(`/hashtags/${encodeURIComponent(t.id)}`, body), `${done} ${hashtag(t.tag)}`,
      () => put(`/hashtags/${encodeURIComponent(t.id)}`, { pinned: t.pinned, hidden: t.hidden }));
  const turn = (x: Show) => { setShow(show === x ? "charts" : x); setPage(0); setText(""); };
  const g = s?.groups.find((x) => x.name === group) ?? s?.groups[0];
  return (
    <>
      <Head title="Hashtags" sub={s ? `Click a group to see its hashtags, and a hashtag to see its posts. Counted ${when(s.at)}.` : "Counting"}><Find label="Find a hashtag" value={text} onChange={(v) => { setText(v); setPage(0); if (show !== "words") setShow("charts"); }} /></Head>
      <Loaded q={stats}>{s && <Tiles>
        <Tile name="In use" value={s.used} sub={`in ${plural(s.groups.length, "group")}`} on={show === "charts"} onClick={() => { setShow("charts"); setText(""); }} />
        <Tile name="Pinned" value={s.pinned} sub="Come first in the app" on={show === "pinned"} onClick={() => turn("pinned")} />
        <Tile name="Hidden" value={s.hidden} sub="Never reach a phone" on={show === "hidden"} onClick={() => turn("hidden")} />
        <Tile name="Words to decide" value={s.words} hot sub="Not in the list yet" on={show === "words"} onClick={() => turn("words")} />
      </Tiles>}</Loaded>
      {show === "words" ? <Words find={q} /> : table ? <Loaded q={list}>
        {items.length ? (
          <table className="stack">
            <thead><tr><th>Hashtag</th><th>Used most in</th><th className="n">Posts</th><th className="n" /></tr></thead>
            <tbody>{rows.map((t) => (
              <tr key={t.id} className={t.hidden ? "off" : ""}>
                <td><a className="link" href={`#${postsAt({ hashtag: t.tag })}`}>{hashtag(t.tag)}</a> <span className="meta">{t.pinned ? "Pinned" : t.hidden ? "Hidden" : ""}</span></td>
                <td className="hide">{COMMUNITY_KINDS[t.kind]}</td><td className="n num">{num(t.uses)}</td>
                <td className="n wide">{list.data!.editable && <>
                  {!t.hidden && <button className="b q" onClick={() => change(t, { pinned: !t.pinned }, t.pinned ? "Unpinned" : "Pinned")}>{t.pinned ? "Unpin" : "Pin"}</button>}
                  <button className="b q" onClick={() => change(t, t.hidden ? { hidden: false } : { hidden: true, pinned: false }, t.hidden ? "Showed" : "Hid")}>{t.hidden ? "Show" : "Hide"}</button>
                </>}</td>
              </tr>
            ))}</tbody>
          </table>
        ) : <Empty>{q ? "No hashtags match." : `No ${show} hashtags.`}</Empty>}
        <Pager page={at} size={ROWS} shown={rows.length} total={items.length} more={(at + 1) * ROWS < items.length} onPage={setPage} />
      </Loaded> : s && <div className="cards">
        <Card title="Groups" note={s.read < s.used ? `The ${num(s.read)} most used of ${num(s.used)}` : "A bigger box has more posts"} wide>
          <Tree parts={s.groups.map((x) => ({ key: x.name, name: x.name, value: x.uses }))} unit="posts" picked={g?.name} onPick={setGroup} high={430} /></Card>
        {g && <Card title={g.name} note={`${plural(g.count, "hashtag")}, ${num(g.uses)} posts`}>
          <Rows parts={g.tags.slice(0, 10).map((t) => ({ key: t.tag, name: hashtag(t.tag), value: t.uses }))} onPick={(k) => { location.hash = postsAt({ hashtag: k }); }} />
          {g.count > 10 && <p className="meta" style={{ marginTop: 10 }}>The 10 most used. Find any other by name above.</p>}</Card>}
      </div>}
    </>
  );
}

/** Words outside the list that posts keep using or people typed. An admin puts one in the list or ignores it. */
function Words({ find }: { find: string }) {
  const { act, ask } = useDesk();
  const [show, setShow] = useState<"open" | "ignored">("open");
  const [page, setPage] = useState(0);
  const words = useQuery({ queryKey: ["hashtags", "backlog", show], queryFn: () => get<{ items: Word[]; editable: boolean }>(`/hashtags/backlog?show=${show}`) });
  const list = useQuery({ queryKey: ["hashtag list"], queryFn: () => get<{ groups: HashtagGroup[] }>("/hashtags/list"), staleTime: 600_000 });
  const run = find.replaceAll(" ", "").toLowerCase();
  const items = (words.data?.items ?? []).filter((w) => w.tag.replaceAll(" ", "").includes(run));
  const at = Math.min(page, Math.max(0, Math.ceil(items.length / ROWS) - 1)), here = items.slice(at * ROWS, at * ROWS + ROWS);
  const save = (w: Word, body: { group?: string; state?: "open" | "ignored" }) => put(`/hashtags/backlog/${encodeURIComponent(w.id)}`, body);
  const add = (w: Word) => ask({
    title: `Add ${hashtag(w.tag)} to the list`, yes: "Add", body: `${app()} can then pick it for new posts, and people see it while a live post has it.`,
    extra: <label className="lb">Group<select className="f" name="group" required>{list.data?.groups.map((g) => <option key={g.name}>{g.name}</option>)}</select></label>,
    run: async ({ fields }) => { await act(() => save(w, { group: String(fields.get("group")) }), `Added ${hashtag(w.tag)}`, () => save(w, { state: "open" })); },
  });
  const said = (w: Word) => [w.posts && `Used often in ${plural(w.posts, "post")}`, w.typed && `Typed as a hashtag ${w.typed === 1 ? "once" : `${num(w.typed)} times`}`].filter(Boolean).join(". ");
  return (
    <>
      <div className="bulk"><Seg label="Which words" value={show} onChange={setShow} options={[["open", "To decide"], ["ignored", "Ignored"]]} />
        <span className="meta">Words that are not in the list yet. {app()} never picks them by itself.</span></div>
      <Loaded q={words}>{here.length ? <ul className="its">{here.map((w) => (
        <li key={w.id} className="it nochk5"><Hash className="i" aria-hidden />
          <div className="o"><span><b>{hashtag(w.tag)}</b></span><em>{said(w)}</em></div><span className="ago">{ago(w.last)}</span>
          <div className="acts">{words.data!.editable && <>
            <button className="b" onClick={() => add(w)}>Add</button>
            <button className="b" onClick={() => act(() => save(w, { state: show === "open" ? "ignored" : "open" }), show === "open" ? `Ignored ${hashtag(w.tag)}` : `Put ${hashtag(w.tag)} back`, () => save(w, { state: show }))}>{show === "open" ? "Ignore" : "Put back"}</button>
          </>}</div></li>))}</ul> : <Empty>{run ? "No words match." : show === "open" ? "Nothing to decide." : "Nothing ignored."}</Empty>}
        <Pager page={at} size={ROWS} shown={here.length} total={items.length} more={(at + 1) * ROWS < items.length} onPage={setPage} /></Loaded>
    </>
  );
}
