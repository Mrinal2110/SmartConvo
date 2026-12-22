import { File } from "../components/File";
import { Drawer, Empty, Head, KV, Loaded } from "../components/ui";
import { reasonsLine, useModeration, useRoom } from "../lib/desk";
import { plural, when } from "../lib/format";
import type { ReportItem } from "../lib/types";
import { useReports } from "./Waiting";

const KIND = { publication: "Post", community: "Community", photo: "Profile photo" } as const;

export function Reports() {
  const q = useReports();
  return (
    <>
      <Head title="Reports" sub="Open the item before you decide. Who reported it is never shown, not even to you." />
      <Loaded q={q}>
        {q.data?.items.length ? <ul className="reg">{q.data.items.map((r) => <ReportRow key={r.target + r.id} r={r} />)}</ul> : <Empty>No open reports.</Empty>}
      </Loaded>
    </>
  );
}

export function ReportRow({ r }: { r: ReportItem }) {
  const { open } = useRoom();
  const m = useModeration();
  return (
    <li>
      <div className="t">
        <button className="link" onClick={() => open({ kind: "report", item: r })}>{r.title ?? "No title"}</button>
        <span className="meta">{KIND[r.target]} · {reasonsLine(r.reasons)} · {when(r.first_at)}{r.auto_hidden && " · hidden until you decide"}</span>
      </div>
      <div className="acts"><button className="b" onClick={() => m.keep(r)}>Keep</button><button className="b stop" onClick={() => m.removeReported(r)}>Remove</button></div>
    </li>
  );
}

export function ReportDrawer({ r, onClose }: { r: ReportItem; onClose: () => void }) {
  const m = useModeration();
  return (
    <Drawer title={r.title ?? "No title"} sub={`${KIND[r.target]} · ${plural(r.count, "report")} · ${when(r.first_at)}`} onClose={onClose}>
      <div>
        <h3 style={{ marginBottom: 8 }}>What people said</h3>
        {r.details.map((d, i) => <p className="quote" key={i}>“{d}”</p>)}
        <p className="meta" style={{ marginTop: 8 }}>{reasonsLine(r.reasons)}{!r.details.length && ". Nobody added a note."}</p>
      </div>
      {r.target === "publication" && <File pid={r.id} />}
      {r.target === "photo" && (
        <div className="pages"><h3 style={{ marginBottom: 8 }}>Photo</h3>
          {r.photo_url ? <img src={r.photo_url} alt="The reported profile photo" referrerPolicy="no-referrer" style={{ maxWidth: 260 }} /> : <p className="meta">There is no photo now.</p>}
        </div>
      )}
      <KV rows={[
        r.target === "publication" && ["Community", r.community ?? "–"],
        ["Strikes", r.owner_strikes],
        ["Now", r.auto_hidden ? <mark>Hidden</mark> : "Still up"],
      ]} />
      <div className="acts2"><button className="b" onClick={() => m.keep(r)}>Keep</button><button className="b stop" onClick={() => m.removeReported(r)}>Remove</button></div>
    </Drawer>
  );
}
