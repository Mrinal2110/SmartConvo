// dore's own content: official communities (verified from the start, listed first in Discover) and the
// files and text updates posted into them. Uses the same checks as the app (file type, size, SHA-256).
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Badge, Card, Empty, ErrorBox, Loading, PageHeader } from "../components/ui";
import { get, post, putBytes } from "../lib/api";
import { when } from "../lib/format";
import { COMMUNITY_KINDS, type CommunityKind } from "../lib/types";
import type { OfficialCommunity, OfficialItem, OfficialPost, Role } from "../lib/types";

const KINDS = Object.keys(COMMUNITY_KINDS) as CommunityKind[];
const CATEGORIES = ["notes", "book", "notice", "form", "other"] as const;
const FILE_TYPES: Record<string, string> = {
  pdf: "application/pdf", txt: "text/plain", jpg: "image/jpeg", jpeg: "image/jpeg", png: "image/png",
  docx: "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
};

async function sha256(buf: ArrayBuffer): Promise<string> {
  const h = await crypto.subtle.digest("SHA-256", buf);
  return [...new Uint8Array(h)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

export function Official({ role, toast }: { role: Role; toast: (t: string) => void }) {
  const q = useQuery({ queryKey: ["official"], queryFn: () => get<{ items: OfficialItem[] }>("/official") });
  const admin = role === "admin";
  return (
    <>
      <PageHeader title="Official content"
        sub="dore's own communities and posts. They are verified from the start and show first in Discover for everyone." />
      {admin && <NewCommunity toast={toast} />}
      {q.isLoading && <Loading />}
      {q.error && <ErrorBox error={q.error} />}
      {q.data && q.data.items.length === 0 && <Empty>No official communities yet.</Empty>}
      <div className="grid gap-3 mt-4">
        {q.data?.items.map((it) => <CommunityCard key={it.community.id} it={it} admin={admin} toast={toast} />)}
      </div>
    </>
  );
}

function NewCommunity({ toast }: { toast: (t: string) => void }) {
  const qc = useQueryClient();
  const [f, setF] = useState({ handle: "", name: "", description: "", kind: "books" });
  const m = useMutation({
    mutationFn: () => post<{ community: OfficialCommunity }>("/official/communities", f),
    onSuccess: (r) => { toast(`Created @${r.community.handle}`); setF({ handle: "", name: "", description: "", kind: "books" }); qc.invalidateQueries({ queryKey: ["official"] }); },
  });
  return (
    <Card title="New official community">
      <form className="grid gap-3 lg:grid-cols-2" onSubmit={(e) => { e.preventDefault(); m.mutate(); }}>
        <label className="grid gap-1 text-sm">Name
          <input className="input input-sm w-full" required minLength={2} maxLength={80} value={f.name}
            onChange={(e) => setF({ ...f, name: e.target.value })} placeholder="dore guides" /></label>
        <label className="grid gap-1 text-sm">Handle
          <input className="input input-sm w-full" required maxLength={31} value={f.handle}
            onChange={(e) => setF({ ...f, handle: e.target.value })} placeholder="dore_guides" /></label>
        <label className="grid gap-1 text-sm lg:col-span-2">Description
          <textarea className="textarea textarea-sm w-full" maxLength={500} value={f.description}
            onChange={(e) => setF({ ...f, description: e.target.value })} /></label>
        <label className="grid gap-1 text-sm">Kind
          <select className="select select-sm w-full" value={f.kind} onChange={(e) => setF({ ...f, kind: e.target.value })}>
            {KINDS.map((k) => <option key={k} value={k}>{COMMUNITY_KINDS[k]}</option>)}
          </select></label>
        <div className="flex items-end">
          <button className="btn btn-primary btn-sm" disabled={m.isPending}>
            {m.isPending && <span className="loading loading-spinner loading-xs" />} Create
          </button>
        </div>
      </form>
      {m.error && <div className="mt-3"><ErrorBox error={m.error} /></div>}
    </Card>
  );
}

function CommunityCard({ it, admin, toast }: { it: OfficialItem; admin: boolean; toast: (t: string) => void }) {
  const c = it.community;
  const [open, setOpen] = useState(false);
  return (
    <Card title={c.name} action={admin && <button className="btn btn-sm" onClick={() => setOpen(!open)}>{open ? "Close" : "Post"}</button>}>
      <p className="text-sm muted">@{c.handle} · {c.kind} · {c.followers} followers · {c.publications} published</p>
      {c.description && <p className="text-sm mt-2">{c.description}</p>}
      {open && <NewPost cid={c.id} toast={toast} done={() => setOpen(false)} />}
      <div className="mt-4">
        {it.publications.length === 0 ? <p className="text-sm muted">Nothing posted yet.</p> : (
          <table className="table table-sm">
            <thead><tr><th>Title</th><th>Type</th><th>Status</th><th>Published</th></tr></thead>
            <tbody>{it.publications.map((p: OfficialPost) => (
              <tr key={p.id}><td>{p.title}</td><td>{p.kind === "text" ? "Text" : p.mime ?? "File"}</td>
                <td><Badge tone={p.status === "ready" ? "ok" : "warn"}>{p.status === "ready" ? "Live" : p.status}</Badge></td>
                <td className="tabular-nums">{when(p.published_at)}</td></tr>
            ))}</tbody>
          </table>
        )}
      </div>
    </Card>
  );
}

function NewPost({ cid, toast, done }: { cid: string; toast: (t: string) => void; done: () => void }) {
  const qc = useQueryClient();
  const [kind, setKind] = useState<"text" | "file">("text");
  const [f, setF] = useState({ title: "", text: "", description: "", category: "notes", notify: true });
  const [file, setFile] = useState<File | null>(null);
  const m = useMutation({
    mutationFn: async () => {
      const base = { title: f.title, description: f.description, category: f.category, notify: f.notify };
      if (kind === "text") return post(`/official/communities/${cid}/publications`, { ...base, kind: "text", text: f.text });
      if (!file) throw new Error("Choose a file");
      const ext = file.name.split(".").pop()?.toLowerCase() ?? "";
      const mime = FILE_TYPES[ext];
      if (!mime) throw new Error("PDF, TXT, DOCX, JPEG or PNG only");
      if (file.size > 25 * 1024 * 1024) throw new Error("Files up to 25 MB");
      const buf = await file.arrayBuffer();
      const draft = await post<{ publication: OfficialPost }>(`/official/communities/${cid}/publications`,
        { ...base, kind: "file", mime, size: buf.byteLength, sha256: await sha256(buf) });
      await putBytes(`/official/publications/${draft.publication.id}/content`, buf, mime);
      return post(`/official/publications/${draft.publication.id}/publish`);
    },
    onSuccess: () => { toast("Published"); qc.invalidateQueries({ queryKey: ["official"] }); done(); },
  });
  return (
    <form className="grid gap-3 mt-4 p-4 border hairline rounded-box" onSubmit={(e) => { e.preventDefault(); m.mutate(); }}>
      <div className="flex gap-2">
        {(["text", "file"] as const).map((k) => (
          <button type="button" key={k} className={`btn btn-xs ${kind === k ? "btn-primary" : ""}`} onClick={() => setKind(k)}>
            {k === "text" ? "Text update" : "File"}</button>
        ))}
      </div>
      <label className="grid gap-1 text-sm">Title
        <input className="input input-sm w-full" required minLength={2} maxLength={140} value={f.title}
          onChange={(e) => setF({ ...f, title: e.target.value })} /></label>
      {kind === "text" ? (
        <label className="grid gap-1 text-sm">Text
          <textarea className="textarea w-full h-32" required maxLength={20000} value={f.text}
            onChange={(e) => setF({ ...f, text: e.target.value })} /></label>
      ) : (
        <label className="grid gap-1 text-sm">File (PDF, TXT, DOCX, JPEG or PNG, up to 25 MB)
          <input type="file" className="file-input file-input-sm w-full" accept=".pdf,.txt,.docx,.jpg,.jpeg,.png"
            onChange={(e) => setFile(e.target.files?.[0] ?? null)} /></label>
      )}
      <label className="grid gap-1 text-sm">Short description (optional)
        <input className="input input-sm w-full" maxLength={600} value={f.description}
          onChange={(e) => setF({ ...f, description: e.target.value })} /></label>
      <div className="flex flex-wrap gap-4 items-center text-sm">
        <label className="flex items-center gap-2">Category
          <select className="select select-sm" value={f.category} onChange={(e) => setF({ ...f, category: e.target.value })}>
            {CATEGORIES.map((k) => <option key={k} value={k}>{k}</option>)}
          </select></label>
        <label className="flex items-center gap-2">
          <input type="checkbox" className="checkbox checkbox-sm" checked={f.notify} onChange={(e) => setF({ ...f, notify: e.target.checked })} />
          Notify followers</label>
      </div>
      {m.error && <ErrorBox error={m.error} />}
      <div><button className="btn btn-primary btn-sm" disabled={m.isPending}>
        {m.isPending && <span className="loading loading-spinner loading-xs" />} Publish</button></div>
    </form>
  );
}
