import { useInfiniteQuery } from "@tanstack/react-query";
import { useState } from "react";
import { File } from "../components/File";
import { Drawer, Empty, Find, Head, KV, Loaded, Pager, Seg, usePages, useSettled } from "../components/ui";
import { get, qs } from "../lib/api";
import { useCapacity } from "../lib/capacity";
import { DORE, reasonText, useModeration, useRoom } from "../lib/desk";
import { bytes, fileType, num, when } from "../lib/format";
import type { Page, Publication } from "../lib/types";
import { stateName } from "./Communities";
import { app } from "../lib/brand";

const SIZE = 10;
type Show = "" | "ready" | "waiting" | "hidden" | "removed";

export function Posts({ find }: { find: string }) {
  const { open, admin } = useRoom();
  const [show, setShow] = useState<Show>("");
  const [text, setText] = useState(find);
  const q = useSettled(text.trim());
  const list = useInfiniteQuery({
    queryKey: ["posts", show, q],
    queryFn: ({ pageParam }) => get<Page<Publication>>(`/library/publications${qs({ q, status: show, cursor: pageParam })}`),
    initialPageParam: "", getNextPageParam: (p) => p.next ?? undefined,
  });
  const items = list.data?.pages.flatMap((p) => p.items) ?? [];
  const ours = useCapacity(admin).data?.data.ours;
  const { page, rows, more, setPage } = usePages(list, items);
  return (
    <>
      <Head title="Posts" sub={`${ours ? `${num(ours.files)} files, ${bytes(ours.bytes)}. ` : ""}A removed post is kept for 30 days, so it can be put back.`}><Find label="Find a post" value={text} onChange={setText} /></Head>
      <div className="bulk"><Seg label="Show" value={show} onChange={setShow} options={[["", "All"], ["ready", "Up"], ["waiting", "Waiting"], ["hidden", "Hidden"], ["removed", "Removed"]]} /></div>
      <Loaded q={list}>
        {items.length ? (
          <table className="stack">
            <thead><tr><th>Post</th><th>Posted</th><th className="n">Size</th><th className="n">Opened</th><th className="n">Useful</th><th className="n">State</th></tr></thead>
            <tbody>{rows.map((p) => (
              <tr key={p.id}>
                <td><button className="link" onClick={() => open({ kind: "post", item: p })}>{p.title || "No title"}</button><br />
                  <span className="meta">{[p.community_name, (p.files ?? 1) > 1 ? `${p.files} files` : fileType(p.kind, p.mime)].filter(Boolean).join(" · ")}</span></td>
                <td className="hide">{when(p.published_at ?? p.created_at)}</td>
                <td className="n num hide">{p.kind === "file" ? bytes(p.size_all ?? p.size) : "–"}</td><td className="n num hide">{num(p.opened ?? 0)}</td><td className="n num hide">{num(p.useful ?? 0)}</td>
                <td className="n">{p.status === "hidden" || p.status === "waiting" ? <mark>{p.status === "hidden" ? "Hidden" : "Waiting"}</mark> : stateName(p.status)}</td>
              </tr>
            ))}</tbody>
          </table>
        ) : <Empty>{q ? `No post matches “${q}”.` : "No posts here."}</Empty>}
        <Pager page={page} size={SIZE} shown={rows.length} more={more} busy={list.isFetchingNextPage} onPage={setPage} />
      </Loaded>
    </>
  );
}

export function PostDrawer({ p, onClose }: { p: Publication; onClose: () => void }) {
  const { admin, open } = useRoom();
  const m = useModeration();
  const ours = p.author === DORE;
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
