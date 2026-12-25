// Many posts at once: drop a folder or zip, look over what was found, post the first three, then the rest.
import { useQueryClient } from "@tanstack/react-query";
import { FolderUp } from "lucide-react";
import { type ReactNode, useCallback, useEffect, useRef, useState } from "react";
import { Running } from "../components/Running";
import { Meter, Problem, useDesk, Wait } from "../components/ui";
import { minutes, read } from "../lib/articletext";
import { filled, type Group, groupOf, type Item, PICTURES, ready, wants } from "../lib/batch";
import { hashtag, plural } from "../lib/format";
import { type Change, FIRST, fresh, type Many, MOST_TAGS, NONE, sendAll, shrink, take, takeDown, turn, wasUp } from "../lib/many";
import { same } from "../lib/tags";
import type { How } from "../lib/pins";
import { executable } from "../lib/trial";
import type { Writing } from "./Post";

export type Batching = { change: Change; take: (files: { path: string; file: File }[], pins?: boolean, how?: How) => void };
export function useMany(m: Many, setW: (f: (w: Writing) => Writing) => void): Batching {
  const { say } = useDesk();
  const change = useCallback<Change>((f) => setW((w) => ({ ...w, many: f(w.many) })), [setW]);
  return { change, take: (files, pins = false, how = "") => {
    if (m.sending) return say("Wait until this batch is posted.");
    if (files.length) void take(files, pins, change, how);
  } };
}

const picked = (l: FileList | null) => [...(l ?? [])].map((file) => ({ path: file.webkitRelativePath || file.name, file }));

export function ManyPosts({ m, batch, over, place, as, by }: { m: Many; batch: Batching; over: boolean; place: ReactNode; as: string; by: string }) {
  const { say } = useDesk();
  if (m.items.length) return <Look key={m.id} m={m} change={batch.change} again={(how) => batch.take(m.given, m.pins, how)} place={place} as={as} by={by} />;
  return (
    <>
      {m.busy ? <Wait>{m.busy}</Wait> : <div className={over ? "big-drop over" : "big-drop"}>
        <FolderUp className="i" aria-hidden />
        <h2>Drop your folder or zip here</h2>
        <p className="sub">Articles, code pins and pictures together. Nothing is posted until you say so.</p>
        <div className="acts2">
          <label className="b k">Choose a folder<input className="vh" type="file" multiple {...{ webkitdirectory: "" }} onChange={(e) => { const L = picked(e.target.files); e.target.value = ""; if (L.length) batch.take(L); else say("That folder is empty."); }} /></label>
          <label className="b">Choose a zip or files<input className="vh" type="file" multiple onChange={(e) => { batch.take(picked(e.target.files)); e.target.value = ""; }} /></label>
        </div>
      </div>}
      {m.problem && <Problem error={new Error(m.problem)} />}
      <div className="rules">
        <div><h3>Same name, same post</h3><p className="sub">old-bridges.docx goes with old-bridges.jpg. Capitals and dashes don’t matter.</p></div>
        <div><h3>Articles</h3><p className="sub">Word (.docx), web page (.html), text or Markdown. The first heading becomes the title.</p></div>
        <div><h3>Code pins</h3><p className="sub">Each web page, script or Python file is a pin. A folder with an index.html is one pin, with all its files.</p></div>
      </div>
    </>
  );
}

const clean = (raw: string) => raw.replace(/[^\p{L}\p{M}\p{N}_ ]/gu, "").trim().slice(0, 30);
type Tab = "all" | "look" | "ready" | "failed" | Group;
const GROUPS: [Group, string, string][] = [["works", "Work", "Start and show something, no errors"], ["errors", "Have errors", "Held back until you decide"], ["cannot", "Can’t run", "Need a server, or aren’t finished"], ["untried", "Not tested", "Python runs in the app only"]];
const STATE = { going: "Posting", posted: "Posted", failed: "Failed", out: "Left out" };

function Look({ m, change, again: sorted, place, as, by }: { m: Many; change: Change; again: (how: How) => void; place: ReactNode; as: string; by: string }) {
  const { act, ask, say } = useDesk();
  const client = useQueryClient();
  const [tab, setTab] = useState<Tab>("all");
  const [at, setAt] = useState(() => m.items.find((x) => !x.looking && wants(x))?.id ?? m.items[0]!.id);
  const [forAll, setForAll] = useState("");
  const side = useRef<HTMLElement>(null), was = useRef(m.sending);
  useEffect(() => {
    if (was.current && !m.sending) for (const k of ["sent", "official"]) void client.invalidateQueries({ queryKey: [k] });
    was.current = m.sending;
  }, [m.sending, client]);

  const looks = (x: Item) => !x.state && !x.looking && !!wants(x);
  const go = m.items.filter(ready), look = m.items.filter(looks), posted = m.items.filter((x) => x.state === "posted"), failed = m.items.filter((x) => x.state === "failed"), waiting = m.items.filter((x) => x.looking && !x.state);
  const rows = tab === "look" ? look : tab === "ready" ? go : tab === "failed" ? failed : tab === "all" ? m.items : m.items.filter((y) => groupOf(y) === tab);
  const x = m.items.find((y) => y.id === at) ?? m.items[0]!, bare = look.filter((y) => !y.tags.length);
  const put = (id: string, c: Partial<Item>) => change((v) => ({ ...v, items: v.items.map((y) => (y.id === id ? { ...y, ...c } : y)) }));
  const next = !posted.length && go.length > FIRST ? go.slice(0, FIRST) : go;
  const tags = filled(m.items), kinds = [m.items.filter((y) => y.kind === "article").length, m.items.filter((y) => y.kind === "pin").length] as const;
  const pins = m.items.filter((y) => y.kind === "pin"), testing = pins.filter((y) => groupOf(y) === "testing").length, files = executable(pins.flatMap((y) => y.files));
  const broken = pins.filter((y) => !y.state && !y.anyway && ["errors", "cannot"].includes(groupOf(y)!));
  const over = () => ask({ title: "Start over?", body: "The list goes, with what you changed in it. What is posted stays up.", yes: "Start over", run: async () => { fresh(m); change(() => NONE); } });
  const down = () => ask({
    title: `Take ${plural(posted.length, "post")} down?`, body: "They go from every phone now. An admin can put them back for 30 days.", yes: "Take down", stop: true,
    run: async () => { try { await takeDown(m, change); say("Took this batch down"); } finally { for (const k of ["sent", "official"]) void client.invalidateQueries({ queryKey: [k] }); } },
  });
  const again = (L: Item[]) => L.forEach((y) => put(y.id, { state: "", why: "", ...(wasUp(y) && { again: crypto.randomUUID() }) }));
  const done = m.items.length - go.length - look.length - waiting.length - m.items.filter((y) => y.state === "going").length;
  return (
    <>
      <div className="mhead"><div><h2>{m.sending ? "Posting" : posted.length ? `${posted.length} posted${go.length ? `, ${go.length} ready to go` : ""}` : [kinds[0] && plural(kinds[0], "article"), kinds[1] && plural(kinds[1], "code pin")].filter(Boolean).join(" and ") + ` found in ${plural(m.given.length, "file")}`}</h2>
        <p className="sub" role="status">{m.sending ? "Keep this tab open." : waiting.length ? `Getting pictures and hashtags${testing ? ", and running each code pin once" : ""}. ${waiting.length} to go.` : posted.length && go.length ? "Open the first ones on your phone. If they look right, post the rest."
          : look.length ? `${look.length === 1 ? "One needs" : `${look.length} need`} a look before ${look.length === 1 ? "it" : "they"} can go.` : go.length ? "Everything is ready." : "Nothing is left to post."}</p></div>
        <div className="acts2">{!!posted.length && !m.sending && <button type="button" className="b stop" onClick={down}>Take this batch down</button>}<button type="button" className="b" disabled={m.sending} onClick={over}>Start over</button></div></div>
      {(m.sending || !!waiting.length) && <Meter full={100 * (m.sending ? done : m.items.length - waiting.length) / m.items.length} />}
      {m.split && !pins.length && !m.sending && !posted.length && <p>These pages lead to each other. Each one became a post of its own. <button type="button" className="link" onClick={() => sorted("one")}>Keep them as one</button></p>}
      {!!pins.length && <section className="tally" aria-label="Code pins">
        <p><b>{plural(files.runs, "executable file")}</b> in {plural(pins.length, "code pin")}{files.kinds && `: ${files.kinds}`}. {files.rest > 0 && `${plural(files.rest, "other file")} such as pictures and styles go${files.rest === 1 ? "es" : ""} with them.`}{testing > 0 && ` Testing ${testing} more.`}</p>
        <div>{GROUPS.map(([g, name, about]) => { const n = pins.filter((y) => groupOf(y) === g).length; return (g !== "untried" || n > 0) && <button key={g} type="button" className={(g === "errors" || g === "cannot") && n ? "bad" : ""} aria-pressed={tab === g} onClick={() => { setTab(tab === g ? "all" : g); const y = m.items.find((z) => groupOf(z) === g); if (y && tab !== g) setAt(y.id); }}><b>{n}</b><span>{name}</span><em>{about}</em></button>; })}</div>
        {!m.sending && !posted.length && (m.split ? <p>These pages lead to each other. Each one became a pin of its own. <button type="button" className="link" onClick={() => sorted("one")}>Keep them as one pin</button></p>
          : pins.some((y) => y.files.filter((f) => /\.html?$/i.test(f)).length > 1) && <p>Some pins have several web pages. <button type="button" className="link" onClick={() => sorted("each")}>Make every page its own pin</button></p>)}
        {broken.length > 0 && !m.sending && <button type="button" className="b" onClick={() => broken.forEach((y) => put(y.id, { state: "out", why: "" }))}>Leave out {broken.length === 1 ? "the one that doesn’t work" : `all ${broken.length} that don’t work`}</button>}
      </section>}
      {!!tags.length && <div className="fills"><p><b>{plural(tags.length, "hashtag")} in this batch.</b> <span className="sub">People who join can choose these and see the posts.</span></p>
        <p>{tags.slice(0, 40).map(([t, n]) => <span key={t}>{hashtag(t)} <b>{n}</b></span>)}{tags.length > 40 && <span className="meta">and {tags.length - 40} more</span>}</p></div>}
      <div className="tabs" role="group" aria-label="Show">{([["all", "All", m.items.length], ["look", "Needs a look", look.length], ["ready", "Ready", go.length], ["failed", "Failed", failed.length]] as const).filter(([k, , n]) => k !== "failed" || n > 0)
        .map(([k, name, n]) => <button key={k} type="button" aria-pressed={tab === k} onClick={() => setTab(k)}>{name} <b>{n}</b></button>)}</div>
      {bare.length > 1 && !m.sending && <form className="asrow" onSubmit={(e) => { e.preventDefault(); const t = clean(forAll); if (t.length > 1) { change((v) => ({ ...v, items: v.items.map((y) => (bare.some((z) => z.id === y.id) ? { ...y, tags: [t] } : y)) })); setForAll(""); } }}>
        <label htmlFor="many-all">{bare.length} have no hashtag. Give them all</label><input className="f" id="many-all" maxLength={30} autoComplete="off" value={forAll} onChange={(e) => setForAll(e.target.value)} /><button className="b" disabled={clean(forAll).length < 2}>Add</button></form>}
      <div className="comp">
        <ul className="mrows">{rows.map((y) => {
          const w = y.state || y.looking ? null : wants(y);
          return (
            <li key={y.id} className={y.id === x.id ? "on" : ""}><button type="button" aria-pressed={y.id === x.id} onClick={() => { setAt(y.id); if (matchMedia("(max-width:780px)").matches) side.current?.scrollIntoView({ block: "start" }); }}>
              {y.picture ? <img src={y.picture.url} alt="" /> : <i aria-hidden>{y.kind === "pin" ? "</>" : ""}</i>}
              <span className="o"><b>{y.title || "No title"}</b><em>{y.why || (w?.what === "fault" ? y.trial!.faults[0] : w && y.pin?.kind === "no" ? y.pin.why : w?.short) || `${y.kind === "pin" ? "Code pin" : "Article"}. ${y.path}`}</em></span>
              {w ? <mark>{w.what === "fault" ? "Has errors" : groupOf(y) === "cannot" ? "Can’t run" : "Needs a look"}</mark> : <span className={y.state === "failed" ? "st bad" : "st"}>{y.state ? STATE[y.state] : y.looking ? (y.kind === "pin" ? "Testing" : "Reading") : groupOf(y) === "works" ? "Works" : y.anyway ? "Ready, with errors" : groupOf(y) === "untried" ? "Ready, not tested" : "Ready"}</span>}
            </button></li>
          );
        })}{!rows.length && <li className="empty">Nothing here.</li>}</ul>
        <aside className="medit" ref={side}><One key={`${x.id}${x.kind}`} x={x} by={by} quiet={testing > 0} put={(c) => put(x.id, c)} again={() => again([x])} /></aside>
      </div>
      {!!(m.spare.length + m.other.length) && <details className="fine"><summary>{plural(m.spare.length + m.other.length, "file")} not used</summary>
        <p className="sub" style={{ paddingBottom: 14, overflowWrap: "anywhere" }}>{m.spare.length > 0 && <>Pictures that match no post: {m.spare.slice(0, 30).join(", ")}{m.spare.length > 30 && ` and ${m.spare.length - 30} more`}. </>}{m.other.length > 0 && <>Other files: {m.other.slice(0, 30).join(", ")}{m.other.length > 30 && ` and ${m.other.length - 30} more`}.</>}</p></details>}
      <div className="mbar">
        {place}
        <div className="wbar" style={{ margin: 0 }}><label style={{ display: "flex", gap: 10, alignItems: "center", minHeight: 40 }}><input type="checkbox" className="check" checked={m.tell} disabled={m.sending} onChange={(e) => change((v) => ({ ...v, tell: e.target.checked }))} />Tell subscribers</label>
          <span className="meta">{m.tell ? "They get a message for every post." : "Off, so phones stay quiet."}</span><span className="sp" />
          {!!failed.length && !m.sending && <button type="button" className="b" onClick={() => again(failed.filter((y) => !wasUp(y)))}>Try the failed ones again</button>}
          <button type="button" className="b k" disabled={m.sending || !next.length || !as} onClick={() => void act(() => sendAll(m, next, as, change), "Finished this round")}>{m.sending ? "Posting" : next.length < go.length ? `Post ${next.length} first` : posted.length ? `Post the other ${go.length}` : `Post ${go.length}`}</button></div>
      </div>
    </>
  );
}

/** One post of the batch: what is missing, and everything that can be changed. */
function One({ x, by, quiet, put, again }: { x: Item; by: string; /** Test runs are going on, which a running preview could disturb. */ quiet: boolean; put: (c: Partial<Item>) => void; again: () => void }) {
  const { say } = useDesk();
  const [typed, setTyped] = useState("");
  const [wrong, setWrong] = useState("");
  const w = x.state || x.looking ? null : wants(x), shut = !!x.state;
  const add = (raw: string) => {
    const t = clean(raw);
    if (t && x.tags.length < MOST_TAGS && !x.tags.some((y) => same(y, t))) put({ tags: [...x.tags, t] });
    setTyped("");
  };
  const own = async (f: File | undefined) => {
    if (!f) return;
    try { const p = await shrink(f.name, f); put({ pictures: [...x.pictures, p], picture: p, bare: false }); } catch { say("That picture can’t be used. Take a JPG, PNG or WebP."); }
  };
  const swap = async () => { put({ looking: true }); try { put(await turn(x)); } catch { put({ looking: false }); say("That page can’t be turned."); } };
  const pin = x.kind === "pin" && x.pin && x.pin.kind !== "no" ? x.pin : null, parts = x.kind === "article" ? read(x.text) : [];
  return (
    <>
      {w && <div className="need"><p>{w.long}</p>{w.what === "fault" && <ul>{x.trial!.faults.map((t) => <li key={t}>{t}</li>)}</ul>}<div className="acts2">
        {w.what === "fault" && <button type="button" className="b" onClick={() => put({ anyway: true })}>Post it anyway</button>}
        {w.what === "picture" && !x.pictures.length && <button type="button" className="b k" onClick={() => put({ bare: true })}>Post without a picture</button>}
        <button type="button" className="b" onClick={() => put({ state: "out", why: "" })}>Leave it out</button></div></div>}
      {x.state === "failed" && <div className="err" role="alert"><span>{x.why}</span><button type="button" className="link" onClick={again}>{wasUp(x) ? "Post it as new" : "Try again"}</button></div>}
      {x.state === "out" && <div className="need plain"><p>{x.why || "Left out"}. It isn’t posted.</p><button type="button" className="b" onClick={() => put({ state: "", why: "" })}>Put it back</button></div>}
      {pin?.kind === "web" && (quiet || x.trial?.stuck ? <p className="meta">{x.trial?.stuck ? "No preview, because this code freezes the page." : "The preview opens when the test runs are done."}</p> : <div className="pin on"><Running pin={pin} onError={setWrong} /></div>)}
      {pin?.kind === "py" && <div className="pin on"><pre>{pin.page}</pre></div>}
      {wrong && <p className="perr" role="alert">{wrong}</p>}
      {pin && x.trial?.note && <p className="meta">{x.trial.note}</p>}
      {pin && <p className="meta">{[x.trial?.state === "works" && "Started without errors in the test run.", x.files.length > 1 && `${plural(x.files.length, "file")}, ${executable(x.files).runs} executable.`].filter(Boolean).join(" ")}</p>}
      <label className="lb">Title<input className="f" maxLength={140} autoComplete="off" value={x.title} disabled={shut} onChange={(e) => put({ title: e.target.value })} /></label>
      <div><span className="lb2">{x.kind === "pin" ? "Picture, if you like" : "Picture"}</span>
        <div className="mpics">{x.pictures.map((p) => <button key={p.url} type="button" aria-pressed={x.picture === p} disabled={shut} aria-label={`Use ${p.name}`} onClick={() => put(x.picture === p ? { picture: null, bare: true } : { picture: p, bare: false })}><img src={p.url} alt="" /></button>)}
          {!shut && <label className="b">Choose one<input className="vh" type="file" accept={PICTURES.map((e) => `.${e}`).join()} onChange={(e) => { void own(e.target.files?.[0]); e.target.value = ""; }} /></label>}</div></div>
      <div><label className="lb" htmlFor="many-tag"><span>Hashtags <span className="num">{x.tags.length}/{MOST_TAGS}</span></span></label>
        <div className="tagin">{x.tags.map((t) => <button key={t} type="button" className="tg on" disabled={shut} aria-label={`Take out ${hashtag(t)}`} onClick={() => put({ tags: x.tags.filter((y) => y !== t) })}>{hashtag(t)} ×</button>)}
          <input className="f" id="many-tag" maxLength={30} autoComplete="off" placeholder="Type one, press Enter" value={typed} disabled={shut || x.tags.length >= MOST_TAGS} onChange={(e) => (e.target.value.endsWith(",") ? add(e.target.value) : setTyped(e.target.value))}
            onKeyDown={(e) => { if (e.key === "Enter") { e.preventDefault(); add(typed); } }} onBlur={() => add(typed)} /></div></div>
      {x.kind === "article" && <>
        <div className="mshow"><div className={x.picture ? "pic" : ""}>{x.picture && <img src={x.picture.url} alt="" />}<p><span>Article, {minutes(parts)} min read</span><b>{x.title || "No title"}</b><span>{by}</span></p></div>
          <div className="txt">{parts.slice(0, 8).map((p, i) => (p.heading ? <h4 key={i}>{p.text}</h4> : <p key={i}>{p.text}</p>))}</div></div>
        <label className="lb"><span>Text <span className="meta">Lines that start with ## are headings</span></span><textarea className="f" rows={8} value={x.text} disabled={shut} onChange={(e) => put({ text: e.target.value })} /></label></>}
      {x.web && !shut && <button type="button" className="link" disabled={x.looking} onClick={() => void swap()}>{x.kind === "article" ? "Post this page as a code pin instead" : "Post this page as an article instead"}</button>}
      <p className="meta" style={{ overflowWrap: "anywhere" }}>From {x.path}</p>
    </>
  );
}
