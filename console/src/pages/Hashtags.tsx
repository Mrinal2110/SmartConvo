import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { Empty, Find, Head, Loaded, Seg, useDesk, useSettled } from "../components/ui";
import { get, put, qs } from "../lib/api";
import { hashtag, num } from "../lib/format";
import { COMMUNITY_KINDS, type Hashtag } from "../lib/types";

const PAGE = 25;

export function Hashtags() {
  const { act } = useDesk();
  const [show, setShow] = useState<"all" | "pinned" | "hidden">("all");
  const [kind, setKind] = useState("all");
  const [text, setText] = useState("");
  const [cap, setCap] = useState(PAGE);
  const q = useSettled(text.replace("#", "").trim());
  const list = useQuery({
    queryKey: ["hashtags", kind, show, q], placeholderData: keepPreviousData,
    queryFn: () => get<{ items: Hashtag[]; total: number; editable: boolean }>(`/hashtags${qs({ kind, show, q })}`),
  });
  const items = [...(list.data?.items ?? [])].sort((a, b) => Number(b.pinned) - Number(a.pinned) || b.uses - a.uses);
  const change = (t: Hashtag, body: { pinned?: boolean; hidden?: boolean }, done: string) =>
    act(() => put(`/hashtags/${encodeURIComponent(t.id)}`, body), `${done} ${hashtag(t.tag)}`,
      () => put(`/hashtags/${encodeURIComponent(t.id)}`, { pinned: t.pinned, hidden: t.hidden }));
  return (
    <>
      <Head title="Hashtags" sub="dore picks these from every upload. Pinned ones lead the # list. Hidden ones never reach a phone."><Find label="Find a hashtag" value={text} onChange={setText} /></Head>
      <div className="bulk">
        <Seg label="Show" value={show} onChange={setShow} options={[["all", "All"], ["pinned", "Pinned"], ["hidden", "Hidden"]]} />
        <select className="f" aria-label="Kind of community" style={{ width: 180 }} value={kind} onChange={(e) => setKind(e.target.value)}>
          <option value="all">Every kind</option>{Object.entries(COMMUNITY_KINDS).map(([k, n]) => <option key={k} value={k}>{n}</option>)}
        </select>
      </div>
      <Loaded q={list}>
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
      </Loaded>
    </>
  );
}
