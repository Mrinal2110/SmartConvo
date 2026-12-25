// Post as folenzo or as yourself: an article, a file, or a code pin. The same rules and checks as a post from a phone.
import { Code, FileText, type LucideIcon, TextAlignStart, X } from "lucide-react";
import { useInfiniteQuery, useQuery } from "@tanstack/react-query";
import { type DragEvent, type FormEvent, useEffect, useMemo, useRef, useState } from "react";
import { Empty, Head, Loaded, Pager, Tick, useDesk, usePages, useSettled } from "../components/ui";
import { del, get, post, putBytes, qs } from "../lib/api";
import { useModeration, useRoom } from "../lib/desk";
import { ago, hashtag, plural } from "../lib/format";
import { holding, repick, same } from "../lib/tags";
import { joined, type Loose, type Pin, pasted, posted, shown, skipped } from "../lib/pin";
import { type Brought, gather, pack } from "../lib/supplies";
import { COMMUNITY_KINDS, type HashtagGroup, type Official, type OfficialCommunity, type OfficialPost, type Page } from "../lib/types";
import { app } from "../lib/brand";

type Kind = "article" | "file" | "code";
const KINDS: [Kind, string, string, LucideIcon][] = [
  ["article", "Article", "Write it here", TextAlignStart], ["file", "File", "PDF, Word, slides, text or picture", FileText], ["code", "Code pin", "Paste code, or drop files or a folder", Code],
];
const MIME: Record<string, string> = {
  pdf: "application/pdf", txt: "text/plain", md: "text/markdown", jpg: "image/jpeg", jpeg: "image/jpeg", png: "image/png", webp: "image/webp", gif: "image/gif",
  docx: "application/vnd.openxmlformats-officedocument.wordprocessingml.document", pptx: "application/vnd.openxmlformats-officedocument.presentationml.presentation",
  ppsx: "application/vnd.openxmlformats-officedocument.presentationml.slideshow",
};
const MAX = 25 * 1024 * 1024, ME = "me", MOST_TAGS = 7, SIZE = 10;

/** What is being written. Kept while staff look at other pages. */
export type Writing = {
  kind: Kind; title: string; text: string; about: string; code: string; tags: string[]; as: string; tell: boolean; file: File | null;
  /** What was dropped or chosen for a code pin, and what came of it after Preview. */
  given: Loose[] | null; pin: Pin | null; brought: Brought | null;
  /** Of [tags], those folenzo picked from the content; and the picks this person took out, which don't come back by themselves. */
  picked: string[]; refused: string[];
};
export const NOTHING: Writing = { kind: "article", title: "", text: "", about: "", code: "", tags: [], as: "", tell: true, file: null, given: null, pin: null, brought: null, picked: [], refused: [] };

export const useOfficial = () => useQuery({ queryKey: ["official"], queryFn: () => get<Official>("/official") });

/** Asks for a name, a kind and a few words, and makes a community of the app's own. There can be any number of them. */
export function useNewCommunity() {
  const { ask, say } = useDesk();
  return (made: (c: OfficialCommunity) => void) => ask({
    title: "New community", yes: "Create", body: `It is ${app()}’s own, with the tick from the start. You can make as many as you like.`,
    extra: <>
      <label className="lb">Name<input className="f" name="name" required minLength={2} maxLength={80} autoComplete="off" /></label>
      <label className="lb">Kind<select className="f" name="kind" defaultValue="other">{Object.entries(COMMUNITY_KINDS).map(([k, n]) => <option key={k} value={k}>{n}</option>)}</select></label>
      <label className="lb">About, if you like<textarea className="f" name="description" rows={3} maxLength={500} /></label>
    </>,
    run: async ({ fields }) => {
      const { community } = await post<{ community: OfficialCommunity }>("/official/communities", { name: fields.get("name"), kind: fields.get("kind"), description: fields.get("description") });
      made(community);
      say(`Created ${community.name}`);
    },
  });
}

async function send(w: Writing, as: string) {
  const base = { title: w.title.trim(), hashtags: w.tags, notify: w.tell, category: "other" };
  const path = as === ME ? "/official/me/publications" : `/official/communities/${as}/publications`;
  if (w.kind === "article") return post(path, { ...base, kind: "text", text: w.text.trim() });
  const pin = w.kind === "code" && w.pin && w.pin.kind !== "no" ? w.pin : null;
  const mime = pin ? (pin.kind === "py" ? "text/x-python" : "text/html") : MIME[w.file!.name.split(".").pop()!.toLowerCase()]!;
  const data = pin ? posted(pin).buffer : await w.file!.arrayBuffer();
  if (data.byteLength > MAX) throw new Error("With its files this comes to more than 25 MB. Make the pictures or sounds smaller.");
  const sha256 = [...new Uint8Array(await crypto.subtle.digest("SHA-256", data))].map((b) => b.toString(16).padStart(2, "0")).join("");
  const { publication } = await post<{ publication: OfficialPost }>(path, {
    ...base, kind: "file", description: w.about.trim(), mime, size: data.byteLength, sha256, file_name: pin ? `${pin.name}.${pin.kind === "py" ? "py" : "html"}` : w.file!.name,
  });
  await putBytes(`/official/publications/${publication.id}/content`, data, mime);
  if (pin?.kind === "web" && w.brought && (w.brought.held.length || w.brought.live.length || w.brought.missing.length))
    await putBytes(`/official/publications/${publication.id}/supplies`, pack(w.brought).buffer, "application/zip");
  return post(`/official/publications/${publication.id}/publish`);
}

export function Post({ w, setW }: { w: Writing; setW: (f: (w: Writing) => Writing) => void }) {
  const { say, act } = useDesk();
  const newCommunity = useNewCommunity();
  const { admin } = useRoom();
  const q = useOfficial();
  const [busy, setBusy] = useState(false);
  const [over, setOver] = useState(false);
  const own = q.data?.items ?? [], me = q.data?.me;
  const as = w.as && (w.as === ME || own.some((c) => c.id === w.as)) ? w.as : own[0]?.id ?? (me ? ME : "");
  const set = (x: Partial<Writing>) => setW((v) => ({ ...v, ...x }));
  const kind = (k: Kind) => set({ kind: k });
  const need = [
    !as && "a community",
    w.kind === "file" && !w.file && "a file", w.kind === "article" && !w.text.trim() && "the text",
    w.kind === "code" && (w.pin ? w.pin.kind === "no" && "code that can run" : w.given || w.code.trim() ? "a preview" : "your code"),
    w.title.trim().length < 2 && "a title", !w.tags.length && "a hashtag", as === ME && !!me && !me.username && "your username",
  ].filter(Boolean);
  const takeFile = (f: File | undefined) => {
    if (!f) return;
    const end = f.name.split(".").pop()!.toLowerCase();
    if (!MIME[end]) return say(/^(html?|jsx?|tsx?|mjs|css|py|zip)$/.test(end) ? "That is code. Choose Code pin above for it." : `${app()} takes PDF, Word, slides, text and picture files here.`);
    if (f.size > MAX) return say("Files can be up to 25 MB.");
    set({ file: f, title: w.title || f.name.replace(/\.[^.]+$/, "").replace(/[-_]+/g, " ") });
  };
  const takeCode = async (files: { path: string; file: File }[]) => {
    const good = files.filter((f) => !skipped(f.path));
    if (!good.length) return say("Nothing in there can be used.");
    if (good.length > 300 || good.reduce((t, f) => t + f.file.size, 0) > 18 * 1024 * 1024) return say("That is too much. All files together can be up to 300 files and 18 MB.");
    try { set({ given: await Promise.all(good.map(async (f) => ({ path: f.path, bytes: new Uint8Array(await f.file.arrayBuffer()) }))), pin: null, brought: null }); }
    catch { say("One of the files could not be read."); }
  };
  const drop = async (e: DragEvent) => {
    e.preventDefault();
    setOver(false);
    const files = await dropped(e.dataTransfer);
    if (w.kind === "file") takeFile(files[0]?.file); else void takeCode(files);
  };
  const carries = (e: DragEvent) => w.kind !== "article" && [...e.dataTransfer.types].includes("Files");
  const submit = async (e: FormEvent) => {
    e.preventDefault();
    if (need.length || busy) return;
    setBusy(true);
    const ok = await act(() => send(w, as), `Posted “${w.title.trim()}”`);
    setBusy(false);
    if (ok) setW(() => ({ ...NOTHING, kind: w.kind, as }));
  };
  const by = as === ME ? `@${me?.username || "you"}` : own.find((c) => c.id === as)?.name ?? app();
  const [, kindName, , Icon] = KINDS.find(([k]) => k === w.kind)!;
  return (
    <>
      <Head title="Post" sub={admin ? "Into one of your communities, or as yourself. It has the tick from the start and follows the same rules as everyone’s posts." : `Into one of ${app()}’s communities. It has the tick from the start and follows the same rules as everyone’s posts.`} />
      <Loaded q={q}>
        <form className="comp" onSubmit={submit} onDragOver={(e) => { if (carries(e)) { e.preventDefault(); setOver(true); } }} onDragLeave={(e) => { if (!e.currentTarget.contains(e.relatedTarget as Node | null)) setOver(false); }} onDrop={(e) => carries(e) && void drop(e)}>
          <div className="fields">
            <div className="kinds" role="group" aria-label="What to post">{KINDS.map(([k, name, about, I]) => (
              <button key={k} type="button" aria-pressed={w.kind === k} onClick={() => kind(k)}><I className="i" aria-hidden /><b>{name}</b><span>{about}</span></button>
            ))}</div>
            {w.kind === "file" && <div className={over ? "over fdrop" : "fdrop"}><label className="lb">File, up to 25 MB. You can also drop it here<input className="f" type="file" accept={Object.keys(MIME).map((x) => `.${x}`).join()} style={{ paddingTop: 7 }} onChange={(e) => takeFile(e.target.files?.[0])} /></label>
              {w.file && <p className="meta" style={{ marginTop: 6 }}>Chosen: {w.file.name}</p>}</div>}
            {w.kind === "code" && <PinBox w={w} set={set} over={over} take={takeCode} />}
            <label className="lb">Title<input className="f" maxLength={140} autoComplete="off" value={w.title} onChange={(e) => set({ title: e.target.value })} /></label>
            {w.kind === "article" ? <label className="lb">Text<textarea className="f" rows={6} maxLength={20000} value={w.text} onChange={(e) => set({ text: e.target.value })} /></label>
              : <label className="lb">Description, if you like<textarea className="f" rows={2} maxLength={300} value={w.about} onChange={(e) => set({ about: e.target.value })} /></label>}
            <Tags w={w} setW={setW} />
            <div className="asrow"><label htmlFor="post-as">Post in</label><select className="f" id="post-as" value={as} onChange={(e) => set({ as: e.target.value })}>
              {me && <option value={ME}>My own page, as {me.name || (me.username ? `@${me.username}` : "me")}</option>}
              {!!own.length && <optgroup label={`${app()}’s communities`}>{own.map((c) => <option key={c.id} value={c.id}>{c.name}</option>)}</optgroup>}</select>
              {admin && <button type="button" className="b" onClick={() => newCommunity((c) => set({ as: c.id }))}>New community</button>}</div>
            {!as && <p className="meta">There is no community to post in yet. Ask an admin to make one.</p>}
            {as === ME && me && !me.username && <p className="meta">Open {app()} on your phone once and choose a username. Then you can post as yourself here.</p>}
            <div className="wbar" style={{ margin: 0 }}><label style={{ display: "flex", gap: 10, alignItems: "center", minHeight: 40 }}><input type="checkbox" className="check" checked={w.tell} onChange={(e) => set({ tell: e.target.checked })} />Tell subscribers</label>
              <span className="sp" /><span className="meta">{need.length > 0 && `Still needs ${need.join(", ")}`}</span><button className="b k" id="c-go" disabled={!!need.length || busy}>{busy ? "Posting" : "Post"}</button></div>
          </div>
          <aside className="prev"><span className="meta">How it looks on Home</span>
            <div className="pcard"><div className="pby"><b>{by}</b><Tick /><span className="meta">now</span></div><p className="pt">{w.title.trim() || "Your title"}</p>
              <div className="pf"><Icon className="i" aria-hidden /><span>{w.kind === "article" ? kindName : w.kind === "code" ? "Code pin. Runs when opened" : w.file?.name ?? "Your file"}</span></div>
              <p className="meta">{w.tags.map(hashtag).join(" ") || "#hashtags"}</p></div>
            <p className="meta">{admin ? "People see this name and the tick. Which of you posted it is kept in Record, for staff only." : "People see this name and the tick, not yours. Admins can see that you posted it."}</p></aside>
        </form>
        <Sent />
      </Loaded>
    </>
  );
}

// ------------------------------------------------------------------ hashtags

type Content = Pick<Writing, "kind" | "title" | "text" | "about" | "code" | "given" | "pin" | "file">;

/** What is being posted, as it is, for the server to read. Null while there is nothing yet. */
async function content(c: Content): Promise<{ data: ArrayBuffer; mime: string } | null> {
  if (c.kind === "article") return c.text.trim() ? { data: new TextEncoder().encode(c.text).buffer, mime: "text/plain" } : null;
  if (c.kind === "file") {
    if (!c.file) return null;
    const mime = MIME[c.file.name.split(".").pop()!.toLowerCase()]!;
    return { data: mime.startsWith("image/") ? new ArrayBuffer(0) : await c.file.arrayBuffer(), mime }; // a picture has no words to read
  }
  const pin = c.pin ?? (c.given ? joined(c.given) : c.code.trim() ? pasted(c.code) : null);
  return pin && pin.kind !== "no" ? { data: posted(pin).buffer, mime: pin.kind === "py" ? "text/x-python" : "text/html" } : null;
}
const PICKING = new WeakMap<Content, number>(); // files are too big for a name in the cache, so each content gets a number
let last = 0;

/** folenzo reads the content and puts in up to seven hashtags of the list. The person takes out what doesn't fit and adds their own. */
function Tags({ w, setW }: { w: Writing; setW: (f: (w: Writing) => Writing) => void }) {
  const [typed, setTyped] = useState("");
  const { kind, title, text, about, code, given, pin, file } = w;
  const now = useSettled(useMemo<Content>(() => ({ kind, title, text, about, code, given, pin, file }), [kind, title, text, about, code, given, pin, file]), 800);
  if (!PICKING.has(now)) PICKING.set(now, ++last);
  const fit = useQuery({
    queryKey: ["fitting", PICKING.get(now)], staleTime: Infinity, gcTime: 0, retry: 1,
    queryFn: async () => {
      const c = await content(now);
      if (!c) return { items: [] };
      const about = new URLSearchParams({ mime: c.mime, article: String(now.kind === "article"), title: now.title.trim(), description: now.kind === "article" ? "" : now.about.trim() });
      return putBytes<{ items: string[] }>(`/official/hashtags?${about}`, c.data, c.mime, "POST");
    },
  });
  const items = fit.data?.items;
  useEffect(() => { if (items && now.kind === kind) setW((v) => ({ ...v, ...repick(v, items, MOST_TAGS) })); }, [items, now, kind, setW]);
  const add = (raw: string) => {
    const t = raw.replace(/[^\p{L}\p{M}\p{N}_ ]/gu, "").trim().slice(0, 30);
    if (t) setW((v) => (v.tags.length < MOST_TAGS && !v.tags.some((x) => same(x, t)) ? { ...v, tags: [...v.tags, t], refused: v.refused.filter((x) => !same(x, t)) } : v));
    setTyped("");
  };
  const takeOut = (t: string) => setW((v) => ({ ...v, tags: v.tags.filter((x) => x !== t), picked: v.picked.filter((x) => x !== t), refused: v.picked.includes(t) ? [...v.refused, t] : v.refused }));
  const list = useQuery({ queryKey: ["hashtag list"], queryFn: () => get<{ groups: HashtagGroup[] }>("/hashtags/list"), staleTime: 600_000 });
  // While someone types, the list's hashtags that hold it. Otherwise what folenzo picked and isn't on the post.
  const all = list.data?.groups.flatMap((g) => g.tags) ?? [];
  const more = (typed.trim() ? holding(all, typed) : items ?? []).filter((t) => !w.tags.some((x) => same(x, t)));
  return (
    <div><label className="lb" htmlFor="post-tag"><span>Hashtags <span className="num">{w.tags.length}/{MOST_TAGS}</span></span></label>
      <div className="tagin">{w.tags.map((t) => <button key={t} type="button" className="tg on" aria-label={`Take out ${hashtag(t)}`} onClick={() => takeOut(t)}>{hashtag(t)} ×</button>)}
        <input className="f" id="post-tag" maxLength={30} autoComplete="off" placeholder="Type one, press Enter" value={typed} disabled={w.tags.length >= MOST_TAGS} onChange={(e) => (e.target.value.endsWith(",") ? add(e.target.value) : setTyped(e.target.value))}
          onKeyDown={(e) => { if (e.key === "Enter") { e.preventDefault(); add(typed); } }} onBlur={() => add(typed)} /></div>
      {!!more.length && w.tags.length < MOST_TAGS && <div className="tagin">{more.map((t) => <button key={t} type="button" className="tg" onMouseDown={(e) => e.preventDefault()} onClick={() => add(t)}>{hashtag(t)}</button>)}</div>}
      <p className="meta" role="status">{fit.isFetching ? "Reading it to pick hashtags" : fit.isError ? "Couldn’t pick hashtags this time. Type your own." : w.picked.length ? "Picked from what is inside. Tap one to take it out, or type your own." : ""}</p>
    </div>
  );
}

// ------------------------------------------------------------------ the code box

function PinBox({ w, set, over, take }: { w: Writing; set: (x: Partial<Writing>) => void; over: boolean; take: (f: { path: string; file: File }[]) => void }) {
  const [busy, setBusy] = useState(false);
  const [wrong, setWrong] = useState("");
  const run = useRef(0);
  const { pin, brought } = w;
  const chosen = (l: FileList | null) => l?.length && take([...l].map((file) => ({ path: file.webkitRelativePath || file.name, file })));
  const preview = async () => {
    const mine = ++run.current, p = w.given ? joined(w.given) : pasted(w.code);
    setWrong("");
    if (p.kind !== "web") return set({ pin: p, brought: null, title: w.title || (p.kind === "py" && p.name !== "main" ? p.name : "") });
    setBusy(true);
    try {
      const b = await gather(p);
      if (mine === run.current) set({ pin: p, brought: b, title: w.title || (p.name === "Code" ? "" : p.name) });
    } catch (e) { if (mine === run.current) setWrong(e instanceof Error ? e.message : "That didn’t work."); } finally { setBusy(false); }
  };
  useEffect(() => () => { run.current++; }, []);
  const back = () => { run.current++; setBusy(false); setWrong(""); set(pin ? { pin: null, brought: null } : { given: null }); };
  const site = (l: string) => l.replace(/^\w+:\/\//, "").split("/")[0] || l;
  const list = (L: string[]) => [...new Set(L.map(site))].slice(0, 3).join(", ");
  const notes = brought ? [
    brought.live.length > 0 && `It asks ${brought.live[0]!.startsWith("/") ? "a server of its own" : list(brought.live)} for live data. That part won’t work for readers.`,
    brought.missing.length > 0 && `Couldn’t bring along ${plural(brought.missing.length, "file")} from ${list(brought.missing)}. Put them in the folder to be sure.`,
  ].filter(Boolean).join(" ") : "";
  return (
    <div>
      <div className={`pin ${pin ? "on" : ""} ${over ? "over" : ""}`}>
        {!pin ? w.given ? <ul>{w.given.slice(0, 8).map((f) => <li key={f.path}>{f.path}</li>)}{w.given.length > 8 && <li className="meta">and {w.given.length - 8} more</li>}</ul>
          : <textarea spellCheck={false} autoCapitalize="off" autoComplete="off" aria-label="Your code" placeholder="Paste your code here, or drop your files or folder" value={w.code} onChange={(e) => set({ code: e.target.value })} />
          : pin.kind === "no" ? <div className="pno"><b>This can’t run here</b><p>{pin.why}</p></div>
          : pin.kind === "py" ? <pre>{pin.page}</pre> : <Running pin={pin} onError={setWrong} />}
        {(pin || w.given) && <button type="button" className="px" aria-label={pin ? "Back to what you put in" : "Take the files out"} onClick={back}><X className="i" /></button>}
      </div>
      <div className="pbar">
        {pin ? <span className="meta">{pin.kind === "py" ? "Python. It runs in the app, not in this preview." : pin.kind === "web" && `Running${pin.count > 1 ? `. ${pin.count} files, one piece` : ""}${brought?.held.length ? `. ${plural(brought.held.length, "library file")} travel${brought.held.length === 1 ? "s" : ""} with it` : ""}`}</span> : <>
          {!w.given && <><label className="b">Files<input className="vh" type="file" multiple onChange={(e) => { chosen(e.target.files); e.target.value = ""; }} /></label>
            <label className="b">Folder<input className="vh" type="file" multiple {...{ webkitdirectory: "" }} onChange={(e) => { chosen(e.target.files); e.target.value = ""; }} /></label></>}
          <span className="sp" /><button type="button" className="b k" disabled={busy || !(w.given || w.code.trim())} onClick={preview}>{busy ? "Fetching its libraries" : "Preview"}</button></>}
      </div>
      <p className="perr" role="alert">{[wrong, notes].filter(Boolean).join(" ")}</p>
    </div>
  );
}

/** The code, running in a frame that knows nothing of the panel: another origin, no sign-in, no calls home (firebase.json, "/pin"). */
function Running({ pin, onError }: { pin: Extract<Pin, { page: string }>; onError: (t: string) => void }) {
  const ref = useRef<HTMLIFrameElement>(null);
  useEffect(() => {
    const hear = (e: MessageEvent) => {
      const to = ref.current?.contentWindow;
      if (!to || e.source !== to) return;
      const d = e.data as { pinReady?: boolean; folenzoError?: string } | null;
      if (d?.pinReady) to.postMessage({ pin: shown(pin) }, "*"); // a sealed frame has no name to send to
      if (typeof d?.folenzoError === "string") onError(`The code has a problem: ${d.folenzoError.slice(0, 160)}.`);
    };
    addEventListener("message", hear);
    return () => removeEventListener("message", hear);
  }, [pin, onError]);
  return <iframe ref={ref} title="Your code, running" sandbox="allow-scripts allow-forms" src={import.meta.env.DEV ? "/pin.html" : "/pin"} />;
}

/** Everything in what was dropped, folders opened. */
async function dropped(dt: DataTransfer): Promise<{ path: string; file: File }[]> {
  const entries = [...dt.items].map((i) => (i.kind === "file" ? i.webkitGetAsEntry() : null)).filter((x) => !!x), files = [...dt.files];
  if (!entries.length) return files.map((file) => ({ path: file.name, file }));
  const walk = async (e: FileSystemEntry, at: string): Promise<{ path: string; file: File }[]> => {
    if (skipped(at + e.name)) return [];
    if (e.isFile) return new Promise((ok) => (e as FileSystemFileEntry).file((file) => ok([{ path: at + e.name, file }]), () => ok([])));
    const reader = (e as FileSystemDirectoryEntry).createReader(), out: { path: string; file: File }[] = [];
    for (;;) {
      const some = await new Promise<FileSystemEntry[]>((ok) => reader.readEntries(ok, () => ok([])));
      if (!some.length) return out;
      for (const x of some) out.push(...await walk(x, `${at}${e.name}/`));
    }
  };
  return (await Promise.all(entries.map((e) => walk(e, "")))).flat();
}

// ------------------------------------------------------------------ what was posted from here

const isCode = (mime?: string) => !!mime && /html|python|javascript/.test(mime);

function Sent() {
  const { admin } = useRoom();
  const { ask, say } = useDesk();
  const m = useModeration();
  const takeDown = (p: OfficialPost) => ask({
    title: "Take this post down?", body: "It goes from every phone now. An admin can put it back for 30 days.", yes: "Take down", stop: true,
    run: async () => { await del(`/official/publications/${p.id}`); say(`Took down ${p.title}`); },
  });
  const list = useInfiniteQuery({
    queryKey: ["sent"], queryFn: ({ pageParam }) => get<Page<OfficialPost>>(`/official/publications${qs({ cursor: pageParam })}`),
    initialPageParam: "", getNextPageParam: (p) => p.next ?? undefined,
  });
  const { page, rows, more, setPage } = usePages(list, list.data?.pages.flatMap((p) => p.items) ?? [], SIZE);
  const state: Record<string, string> = { removed: "Removed", hidden: "Hidden", draft: "Not finished", waiting: "Waiting", failed: "Failed", withdrawn: "Taken down" };
  return (
    <section><div className="sh"><h2>{admin ? "Posted from here" : "Your posts"}</h2></div>
      <Loaded q={list}>{rows.length ? <ul className="its">{rows.map((p) => {
        const code = isCode(p.mime), I = p.kind === "text" ? TextAlignStart : code ? Code : FileText;
        return (
          <li key={p.id} className="it nochk5"><I className="i" aria-hidden />
            <div className="o"><span><b>{p.title}</b>{state[p.status] && <span className="meta"> {state[p.status]}</span>}</span><em>{p.kind === "text" ? "Article" : code ? "Code pin" : "File"} {p.personal ? `as @${p.community_handle}` : `in ${p.community_name}`}. {(p.hashtags ?? []).map(hashtag).join(" ")}</em></div>
            <span className="ago">{ago(p.published_at ?? p.created_at)}</span>
            <div className="acts">{!admin ? ["ready", "draft"].includes(p.status) && <button className="b stop" onClick={() => takeDown(p)}>Take down</button> : (p.status === "removed" ? <button className="b" onClick={() => m.putBack("publication", p.id, p.title)}>Put back</button>
              : p.status !== "draft" && <button className="b stop" onClick={() => m.removePost(p)}>Remove</button>)}</div></li>
        );
      })}</ul> : <Empty>{admin ? "Nothing posted from here yet." : "You haven’t posted yet."}</Empty>}</Loaded>
      <Pager page={page} size={SIZE} shown={rows.length} more={more} busy={list.isFetchingNextPage} onPage={setPage} />
    </section>
  );
}
