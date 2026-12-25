// Files folenzo couldn't understand, and posted code that tried to leave its box.
import { File } from "../components/File";
import { Drawer, KV } from "../components/ui";
import { Hours } from "./Reports";
import { useModeration, useRoom } from "../lib/desk";
import { bytes, fileType, plural, when } from "../lib/format";
import type { Alarm, WaitingFile } from "../lib/types";
import { app } from "../lib/brand";

const WHY = { cant_open: "Damaged, or locked with a password", unknown_type: `A type ${app()} doesn’t know`, flagged: "Looks nude or sexual", not_checked: "Its pictures couldn’t be checked" } as const;

export function FileDrawer({ f, onClose }: { f: WaitingFile; onClose: () => void }) {
  const { open } = useRoom();
  const m = useModeration();
  const who = f.author_name || f.author, flagged = f.reason === "flagged";
  return (
    <Drawer title={f.title || "No title"} sub={`${WHY[f.reason]} · ${when(f.since)}`} onClose={onClose}>
      {flagged && f.due_at && <Hours due={f.due_at}>Nobody but the person who posted it can see it. If nobody decides by then, it is taken down by itself, and you can put it back for 30 days.</Hours>}
      {flagged && <p className="meta">The check can’t tell how old somebody is or whether they agreed. If this shows a child in a sexual way, take it down and report it to the CyberTipline of NCMEC (report.cybertip.org). Don’t download it or send it to anybody else.</p>}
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
      <div className="acts2"><button className="b stop" onClick={() => m.refuseFiles([f])}>{flagged ? "Take down" : "Refuse"}</button><button className="b k" onClick={() => m.postFiles([f])}>{flagged ? "It’s fine, post it" : "Post it"}</button></div>
    </Drawer>
  );
}

const TRIED = { phone_files: "read files on the phone", other_app_data: "read another app’s data", start_app: "start another app" } as const;
/** "Tried to read files on the phone and start another app". */
export const tried = (a: Pick<Alarm, "kinds">) =>
  `Tried to ${(Object.keys(a.kinds) as (keyof typeof TRIED)[]).map((k) => TRIED[k]).join(" and ")}`;
const seen = (a: Alarm) => (a.own ? "On the poster’s own phone" : `Reported by ${plural(a.people, "person", "people")}`);
const title = (a: Alarm) => (a.publication_id ? a.title || "No title" : "A file not posted yet");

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
        ["Posted by", a.poster_uid ? <button className="link" onClick={() => open({ kind: "person", uid: a.poster_uid! })}>{a.poster_name || a.poster_uid.slice(0, 8)}</button> : app()],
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
