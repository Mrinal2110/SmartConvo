import { Hash } from "lucide-react";
import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { Empty, Find, Head, Loaded, Pager, Seg, useDesk, useSettled } from "../components/ui";
import { get, put, qs } from "../lib/api";
import { ago, hashtag, num, plural } from "../lib/format";
import { COMMUNITY_KINDS, type Hashtag, type HashtagGroup, type Word } from "../lib/types";
import { app } from "../lib/brand";

type Show = "all" | "pinned" | "hidden" | "words";
const PAGE = 25, ROWS = 10;

export function Hashtags() {
  const { act } = useDesk();
  const [show, setShow] = useState<Show>("all");
  const [kind, setKind] = useState("all");
  const [text, setText] = useState("");
  const [cap, setCap] = useState(PAGE);
  const q = useSettled(text.replace("#", "").trim());
  const list = useQuery({
    queryKey: ["hashtags", kind, show, q], placeholderData: keepPreviousData, enabled: show !== "words",
    queryFn: () => get<{ items: Hashtag[]; total: number; editable: boolean }>(`/hashtags${qs({ kind, show, q })}`),
  });
  const items = [...(list.data?.items ?? [])].sort((a, b) => Number(b.pinned) - Number(a.pinned) || b.uses - a.uses);
  const change = (t: Hashtag, body: { pinned?: boolean; hidden?: boolean }, done: string) =>
    act(() => put(`/hashtags/${encodeURIComponent(t.id)}`, body), `${done} ${hashtag(t.tag)}`,
      () => put(`/hashtags/${encodeURIComponent(t.id)}`, { pinned: t.pinned, hidden: t.hidden }));
  return (
    <>
      <Head title="Hashtags" sub="People see a hashtag while at least one live post has it. Pinned ones come first. Hidden ones never reach a phone."><Find label="Find a hashtag" value={text} onChange={setText} /></Head>
      <div className="bulk">
        <Seg label="Show" value={show} onChange={setShow} options={[["all", "All"], ["pinned", "Pinned"], ["hidden", "Hidden"], ["words", "Backlog"]]} />
        {show !== "words" && <select className="f" aria-label="Kind of community" style={{ width: 180 }} value={kind} onChange={(e) => setKind(e.target.value)}>
          <option value="all">Every kind</option>{Object.entries(COMMUNITY_KINDS).map(([k, n]) => <option key={k} value={k}>{n}</option>)}
        </select>}
      </div>
      {show === "words" ? <Words find={q} /> : <Loaded q={list}>
        {items.length ? (
          <table className="stack">
            <thead><tr><th>Hashtag</th><th>Kind</th><th className="n">Files</th><th className="n" /></tr></thead>
            <tbody>{items.slice(0, cap).map((t) => (
              <tr key={t.id} className={t.hidden ? "off" : ""}>
                <td><b style={{ fontWeight: 600 }}>{hashtag(t.tag)}</b> <span className="meta">{t.pinned ? "Pinned" : t.hidden ? "Hidden" : ""}</span></td>
                <td className="hide">{COMMUNITY_KINDS[t.kind]}</td><td className="n num">{num(t.uses)}</td>
                <td className="n wide">{list.data!.editable && <>
                  {!t.hidden && <button className="b q" onClick={() => change(t, { pinned: !t.pinned }, t.pinned ? "Unpinned" : "Pinned")}>{t.pinned ? "Unpin" : "Pin"}</button>}
                  <button className="b q" onClick={() => change(t, t.hidden ? { hidden: false } : { hidden: true, pinned: false }, t.hidden ? "Showed" : "Hid")}>{t.hidden ? "Show" : "Hide"}</button>
                </>}</td>
              </tr>
            ))}</tbody>
          </table>
        ) : <Empty>{q || show !== "all" || kind !== "all" ? "No hashtags match." : "No hashtags yet. They appear as soon as something is uploaded."}</Empty>}
        {items.length > cap && <div className="more"><button className="b" onClick={() => setCap(cap + PAGE * 2)}>Show more</button></div>}
      </Loaded>}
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
