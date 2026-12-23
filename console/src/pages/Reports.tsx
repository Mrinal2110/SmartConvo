import { File } from "../components/File";
import { Drawer, KV } from "../components/ui";
import { reasonsLine, useModeration, useRoom } from "../lib/desk";
import { plural, when } from "../lib/format";
import type { ReportItem } from "../lib/types";

const KIND = { publication: "Post", community: "Community", photo: "Profile photo" } as const;

export function ReportDrawer({ r, onClose }: { r: ReportItem; onClose: () => void }) {
  const { open, admin } = useRoom();
  const m = useModeration();
  const uid = r.owner_uid ?? (r.target === "photo" ? r.id : null), owner = r.owner_name || (r.owner_username ? `@${r.owner_username}` : "No name");
  const hidden = r.auto_hidden || r.status === "hidden";
  return (
    <Drawer title={r.title ?? "No title"} sub={`${KIND[r.target]} · ${plural(r.count, "report")} · ${when(r.first_at)}`} onClose={onClose}>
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
        ["Owner", uid && admin ? <button className="link" onClick={() => open({ kind: "person", uid })}>{owner}</button> : owner],
        ["Strikes", r.owner_strikes],
        ["Now", r.auto_hidden ? <mark>Hidden by reports</mark> : hidden ? <mark>Hidden by staff</mark> : "Still up"],
      ]} />
      <div className="acts2"><button className="b" onClick={() => m.keep([r])}>Ignore</button>{!hidden && r.target !== "photo" && <button className="b" onClick={() => m.hide(r)}>Hide for now</button>}<button className="b stop" onClick={() => m.removeReported(r)}>Remove</button></div>
    </Drawer>
  );
}
