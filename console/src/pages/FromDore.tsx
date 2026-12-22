// dore's own communities: verified from the start and first in Discover. Files are checked like in the app
// (type, size, SHA-256).
import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { Empty, Head, Loaded, Seg, useDesk } from "../components/ui";
import { get, post, putBytes } from "../lib/api";
import { useRoom } from "../lib/desk";
import { fileType, plural, when } from "../lib/format";
import { COMMUNITY_KINDS, type CommunityKind, type OfficialCommunity, type OfficialItem, type OfficialPost } from "../lib/types";

const MIME: Record<string, string> = {
  pdf: "application/pdf", txt: "text/plain", jpg: "image/jpeg", jpeg: "image/jpeg", png: "image/png",
  docx: "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
};
const MAX_MB = 25;

async function send(cid: string, f: FormData) {
  const v = (k: string) => String(f.get(k) ?? "").trim();
  const base = { title: v("title"), description: v("about"), category: "notes", notify: f.has("notify") };
  if (v("kind") === "text") return post(`/official/communities/${cid}/publications`, { ...base, kind: "text", text: v("text") });
  const file = f.get("file") as globalThis.File | null;
  if (!file?.size) throw new Error("Choose a file first.");
  const mime = MIME[file.name.split(".").pop()?.toLowerCase() ?? ""];
  if (!mime) throw new Error("dore takes PDF, Word, text, JPEG and PNG files here.");
  if (file.size > MAX_MB * 1024 * 1024) throw new Error(`Files can be up to ${MAX_MB} MB.`);
  const data = await file.arrayBuffer();
  const sha256 = [...new Uint8Array(await crypto.subtle.digest("SHA-256", data))].map((b) => b.toString(16).padStart(2, "0")).join("");
  const { publication } = await post<{ publication: OfficialPost }>(`/official/communities/${cid}/publications`,
    { ...base, kind: "file", mime, size: data.byteLength, sha256 });
  await putBytes(`/official/publications/${publication.id}/content`, data, mime);
  return post(`/official/publications/${publication.id}/publish`);
}

export function FromDore() {
  const { admin } = useRoom();
  const { ask, say } = useDesk();
  const q = useQuery({ queryKey: ["official"], queryFn: () => get<{ items: OfficialItem[] }>("/official") });
  const create = () => ask({
    title: "New dore community", yes: "Create",
    extra: <>
      <label className="lb">Name<input className="f" name="name" required minLength={2} maxLength={80} /></label>
      <label className="lb">Username<input className="f" name="handle" required maxLength={31} pattern="[a-z0-9_]+" title="Small letters, numbers and _" /></label>
      <label className="lb">Kind<select className="f" name="kind" defaultValue="books">{Object.entries(COMMUNITY_KINDS).map(([k, n]) => <option key={k} value={k}>{n}</option>)}</select></label>
      <label className="lb">About<textarea className="f" name="description" rows={3} maxLength={500} /></label>
    </>,
    run: async ({ fields }) => {
      await post<{ community: OfficialCommunity }>("/official/communities", Object.fromEntries(fields));
      say(`Created ${String(fields.get("name"))}`);
    },
  });
  const newPost = (c: OfficialCommunity) => ask({
    title: `Post in ${c.name}`, yes: "Post", body: "It reaches phones right away.", extra: <PostFields />,
    run: async ({ fields }) => { await send(c.id, fields); say(`Posted in ${c.name}`); },
  });
  return (
    <>
      <Head title="From dore" sub="dore’s own communities. They have the tick from the start and come first in Discover.">
        {admin && <button className="b k" onClick={create}>New community</button>}
      </Head>
      <Loaded q={q}>
        {!q.data?.items.length && <Empty>dore has no communities of its own yet.</Empty>}
        {q.data?.items.map(({ community: c, publications }) => (
          <section key={c.id}>
            <div className="sh"><h2>{c.name}</h2><span className="meta">@{c.handle} · {COMMUNITY_KINDS[c.kind as CommunityKind] ?? c.kind} · {plural(c.followers, "follower")}</span>
              {admin && <button className="link" onClick={() => newPost(c)}>Post something</button>}</div>
            {publications.length ? <ul className="reg">{publications.map((p) => (
              <li key={p.id}><div className="t"><b>{p.title}</b><span className="meta">{fileType(p.kind, p.mime)} · {p.status === "ready" ? when(p.published_at) : "Not finished"}</span></div></li>
            ))}</ul> : <Empty>Nothing posted yet.</Empty>}
          </section>
        ))}
      </Loaded>
    </>
  );
}

function PostFields() {
  const [kind, setKind] = useState<"file" | "text">("file");
  return (
    <>
      <div><Seg label="What to post" value={kind} onChange={setKind} options={[["file", "File"], ["text", "Text"]]} /></div>
      <input type="hidden" name="kind" value={kind} />
      <label className="lb">Title<input className="f" name="title" required minLength={2} maxLength={140} /></label>
      {kind === "file" ? <label className="lb">File, up to {MAX_MB} MB<input className="f" name="file" type="file" required accept=".pdf,.docx,.txt,.jpg,.jpeg,.png" style={{ paddingTop: 8 }} /></label>
        : <label className="lb">Text<textarea className="f" name="text" rows={6} required maxLength={20000} /></label>}
      <label className="lb">Description<textarea className="f" name="about" rows={2} maxLength={600} /></label>
      <label style={{ display: "flex", gap: 10, alignItems: "center" }}><input className="check" type="checkbox" name="notify" defaultChecked />Tell followers</label>
    </>
  );
}
