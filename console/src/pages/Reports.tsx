import type { ReactNode } from "react";
import { File } from "../components/File";
import { Drawer, KV } from "../components/ui";
import { canHide, reasonsLine, useModeration, useRoom } from "../lib/desk";
import { left, plural, when } from "../lib/format";
import type { RemovalRequest, ReportItem } from "../lib/types";

const KIND = { publication: "Post", community: "Community", photo: "Profile photo", comment: "Comment", person: "Person" } as const;

export function ReportDrawer({ r, onClose }: { r: ReportItem; onClose: () => void }) {
  const { open, admin } = useRoom();
  const m = useModeration();
  const uid = r.owner_uid ?? (r.target === "photo" || r.target === "person" ? r.id : null), owner = r.owner_name || (r.owner_username ? `@${r.owner_username}` : "No name");
  const hidden = r.auto_hidden || r.status === "hidden";
  return (
    <Drawer title={r.target === "comment" ? "A comment" : r.title ?? "No title"} sub={`${KIND[r.target]} · ${plural(r.count, "report")} · ${when(r.first_at)}`} onClose={onClose}>
      {r.urgent && r.due_at && <Hours due={r.due_at}>{r.target === "person" || r.target === "community" ? STAFF : r.reasons.intimate || r.reasons.flagged ? ALONE : CHILD}</Hours>}
      {r.target === "comment" && <div><h3 style={{ marginBottom: 8 }}>The comment</h3><p className="quote">“{r.text}”</p></div>}
      <div>
        <h3 style={{ marginBottom: 8 }}>What people said</h3>
        {r.details.map((d, i) => <p className="quote" key={i}>“{d}”</p>)}
        <p className="meta" style={{ marginTop: 8 }}>{reasonsLine(r.reasons)}{r.details.length ? "." : ". Nobody added a note."} Who reported it is never shown, not even to you.</p>
      </div>
      {r.target === "publication" && <File pid={r.id} />}
      {r.target === "photo" && (
        <div className="pages"><h3 style={{ marginBottom: 8 }}>Photo</h3>
          {r.photo_url ? <img src={r.photo_url} alt="The reported profile photo" referrerPolicy="no-referrer" style={{ maxWidth: 260 }} /> : <p className="meta">There is no photo now.</p>}
        </div>
      )}
      <KV rows={[
        r.target === "publication" && ["Community", r.community ?? "–"],
        r.target === "comment" && ["Under the post", r.title ?? "–"],
        [r.target === "comment" ? "Written by" : r.target === "person" ? "Person" : "Owner", uid && admin ? <button className="link" onClick={() => open({ kind: "person", uid })}>{owner}</button> : owner],
        ["Strikes", r.owner_strikes],
        r.target !== "person" && ["Now", r.auto_hidden ? <mark>Hidden by reports</mark> : hidden ? <mark>Hidden by staff</mark> : "Still up"],
      ]} />
      <div className="acts2"><button className="b" onClick={() => m.keep([r])}>Ignore</button>{canHide(r) && <button className="b" onClick={() => m.hide(r)}>Hide for now</button>}<button className="b stop" onClick={() => m.removeReported(r)}>{r.target === "person" ? "Give a strike" : "Remove"}</button></div>
    </Drawer>
  );
}

/** What happens by itself when nobody decides (cloud: admin/overdue.py). */
export function Hours({ due, children }: { due: string; children: ReactNode }) {
  return <p><mark>{left(due)}</mark> <span className="meta">Decide by {new Date(due).toLocaleString("en-US", { weekday: "short", month: "short", day: "numeric", hour: "numeric", minute: "2-digit" })}. {children}</span></p>;
}
const ALONE = "If nobody decides by then, it is taken down by itself.";
const CHILD = "If nobody decides by then, it is hidden and stays on this list. The law wants a person to look at it.";
const STAFF = "Nothing happens by itself here: a person has to decide.";

export const ASKED: Record<RemovalRequest["kind"], string> = {
  intimate: "Nude or sexual, shown without agreement", child: "Harms or sexualises a child", copyright: "A copy of their work", other: "Something else",
};
/** Only our own pages and web links open from here: the address was typed by a stranger. */
const web = (link: string) => /^https:\/\//i.test(link);

export function RequestDrawer({ r, onClose }: { r: RemovalRequest; onClose: () => void }) {
  const m = useModeration();
  const answer = `mailto:${encodeURIComponent(r.email)}?subject=${encodeURIComponent(`Your request ${r.id}`)}`;
  return (
    <Drawer title={ASKED[r.kind]} sub={`Request ${r.id} · ${when(r.created_at)}`} onClose={onClose}>
      {r.due_at && <Hours due={r.due_at}>{!r.publication_id ? STAFF : r.kind === "child" ? CHILD : ALONE}</Hours>}
      <div><h3 style={{ marginBottom: 8 }}>What they wrote</h3><p className="quote">“{r.about}”</p></div>
      {r.publication_id && <File pid={r.publication_id} />}
      <KV rows={[
        ["Where", web(r.link) ? <a className="link" href={r.link} target="_blank" rel="noopener noreferrer">{r.link}</a> : r.link],
        ["Post", r.publication_id ? `${r.post_title ?? "No title"}${r.post_status === "removed" ? ", already removed" : ""}` : "The link names no post here"],
        ["Name", r.name], ["Email", <a className="link" href={answer}>{r.email}</a>],
        !!r.work && ["Their work", r.work], !!r.address && ["Address", r.address], !!r.phone && ["Phone", r.phone],
        ["Signed", r.signature],
      ]} />
      {r.kind === "child" && <p className="meta">If this shows a child in a sexual way, it must also be reported to the CyberTipline of NCMEC (report.cybertip.org). Don’t download it or send it to anybody else.</p>}
      <div className="acts2"><button className="b" onClick={() => m.request(r, false)}>Refuse</button><button className="b stop" onClick={() => m.request(r, true)}>{r.publication_id ? "Take down" : "Mark as done"}</button></div>
    </Drawer>
  );
}
