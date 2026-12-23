// Files dore couldn't understand, and posted code that tried to leave its box.
import { File } from "../components/File";
import { Drawer, KV } from "../components/ui";
import { useModeration, useRoom } from "../lib/desk";
import { bytes, fileType, plural, when } from "../lib/format";
import type { Alarm, WaitingFile } from "../lib/types";

const WHY = { cant_open: "Damaged, or locked with a password", unknown_type: "A type dore doesn’t know" } as const;

export function FileRow({ f }: { f: WaitingFile }) {
  const { open } = useRoom();
  const m = useModeration();
  return (
    <li>
      <div className="t">
        <button className="link" onClick={() => open({ kind: "file", item: f })}>{f.title || "No title"}</button>
        <span className="meta">{WHY[f.reason]} · {f.author_name || f.author} · {when(f.since)}</span>
      </div>
      <div className="acts"><button className="b" onClick={() => m.refuseFile(f)}>Refuse</button><button className="b k" onClick={() => m.postFile(f)}>Post it</button></div>
    </li>
  );
}

export function FileDrawer({ f, onClose }: { f: WaitingFile; onClose: () => void }) {
  const { open } = useRoom();
  const m = useModeration();
  const who = f.author_name || f.author;
  return (
    <Drawer title={f.title || "No title"} sub={`${WHY[f.reason]} · ${when(f.since)}`} onClose={onClose}>
      <div>
        <h3 style={{ marginBottom: 8 }}>What they wrote</h3>
        {f.description ? <p className="quote">{f.description}</p> : <p className="meta">No description.</p>}
      </div>
      <File pid={f.id} />
      <KV rows={[
        ...f.files.map((x) => [f.files.length > 1 ? `File ${x.index + 1}` : "File", `${x.name} · ${fileType(f.kind, x.mime)} · ${bytes(x.size)}`] as const),
        ["Posted by", f.author_uid ? <button className="link" onClick={() => open({ kind: "person", uid: f.author_uid! })}>{who}</button> : who],
        ["Strikes", f.author_strikes],
        ["Now", <mark>Only they and staff can see it</mark>],
      ]} />
      <div className="acts2"><button className="b stop" onClick={() => m.refuseFile(f)}>Refuse</button><button className="b k" onClick={() => m.postFile(f)}>Post it</button></div>
    </Drawer>
  );
}

const TRIED = { phone_files: "read files on the phone", other_app_data: "read another app’s data", start_app: "start another app" } as const;
/** "Tried to read files on the phone and start another app". */
export const tried = (a: Pick<Alarm, "kinds">) =>
  `Tried to ${(Object.keys(a.kinds) as (keyof typeof TRIED)[]).map((k) => TRIED[k]).join(" and ")}`;
const seen = (a: Alarm) => (a.own ? "On the poster’s own phone" : `Reported by ${plural(a.people, "person", "people")}`);
const title = (a: Alarm) => (a.publication_id ? a.title || "No title" : "A file not posted yet");

export function AlarmRow({ a }: { a: Alarm }) {
  const { open } = useRoom();
  return (
    <li>
      <div className="t">
        <button className="link" onClick={() => open({ kind: "alarm", item: a })}>{title(a)}</button>
        <span className="meta"><mark>{tried(a)}</mark> · {a.poster_name || "dore"} · {seen(a)} · {when(a.last_at)}</span>
      </div>
      {/* No quick answer here: a wrong "false alarm" puts a hostile file back on every phone. */}
      <div className="acts"><button className="b" onClick={() => open({ kind: "alarm", item: a })}>Look</button></div>
    </li>
  );
}

export function AlarmDrawer({ a, onClose }: { a: Alarm; onClose: () => void }) {
  const { me, open } = useRoom();
  const m = useModeration();
  const state = [a.hidden && "The post is hidden", a.paused && "They can’t post"].filter(Boolean).join(". ");
  return (
    <Drawer title={title(a)} sub={`${tried(a)} · ${when(a.last_at)}`} onClose={onClose}>
      <p className="sub">{a.own ? "This came from the poster’s own phone, so nobody made it up to harm them."
        : a.people > 1 ? "Different people’s phones reported this. Check the file, because reports can still be made up."
        : "One phone reported this, and one report could be made up. If a second person’s phone reports it, and both accounts are over a week old, the post is hidden and the poster can’t post until you decide."}</p>
      {a.publication_id && a.status !== "removed" && a.status !== "withdrawn" && <File pid={a.publication_id} />}
      <KV rows={[
        ["Posted by", a.poster_uid ? <button className="link" onClick={() => open({ kind: "person", uid: a.poster_uid! })}>{a.poster_name || a.poster_uid.slice(0, 8)}</button> : "dore"],
        ["Strikes", a.poster_strikes],
        ["Seen", seen(a)],
        a.files.some((i) => i > 0) && ["Which file", a.files.map((i) => i + 1).join(", ")],
        ["Now", state ? <mark>{state}</mark> : "Still up. Each phone stopped the file by itself"],
      ]} />
      <div className="acts2">
        <button className="b" onClick={() => m.falseAlarm(a)}>False alarm</button>
        {a.poster_uid && a.poster_uid !== me.uid && <button className="b stop" onClick={() => m.attack(a)}>It was an attack</button>}
      </div>
    </Drawer>
  );
}
