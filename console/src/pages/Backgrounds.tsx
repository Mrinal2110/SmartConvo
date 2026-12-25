import { useQuery, useQueryClient } from "@tanstack/react-query";
import { ChevronRight, Upload } from "lucide-react";
import { type CSSProperties, type ReactNode, useEffect, useRef, useState } from "react";
import { Drawer, Head, Loaded, Seg, Switch, useDesk } from "../components/ui";
import { get, post, put, putBytes } from "../lib/api";
import { BACK_ICONS } from "../lib/backIcons";
import { type Box, Globe, inkOf, type Living, Water } from "../lib/behind";
import { app } from "../lib/brand";
import type { Backgrounds as Back, Settings, Uploaded } from "../lib/types";
import { useSettings } from "./Controls";

export type BackDraft = Partial<Back>;
type Drawn = "you" | "globe";
type Which = Drawn | "space";
const NAME: Record<Which, string> = { you: "Profile", globe: "Community", space: "My Space" };
type NumberKey = { [K in keyof Back]: Back[K] extends number ? K : never }[keyof Back];
type Line = { key: NumberKey; name: string; help: string; unit?: string; step?: number; needs?: "you_beam" };

const MAIN: Record<Drawn, Line[]> = {
  you: [
    { key: "you_count", name: "How many icons", help: "On one page. A small phone shows as many as fit." },
    { key: "you_size", name: "Size", help: "Each icon is a little smaller or bigger than this." },
    { key: "you_ink", name: "Strength", help: "How clearly they show. Behind words they always turn paler.", unit: "%" },
  ],
  globe: [
    { key: "globe_size", name: "Size", help: "Half its width, compared with the screen.", unit: "%" },
    { key: "globe_dots", name: "Dots", help: "More dots draw the land more finely.", step: 100 },
    { key: "globe_stars", name: "Stars", help: "Around the globe and over the page.", step: 10 },
    { key: "globe_ink", name: "Strength", help: "How clearly it shows. Behind words it always turns paler.", unit: "%" },
  ],
};
const MOTION: Record<Drawn, Line[]> = {
  you: [
    { key: "you_speed", name: "Line speed", help: "100 is as you designed it.", unit: "%", step: 5, needs: "you_beam" },
    { key: "you_push", name: "Push", help: "How far icons move out of the line’s way.", unit: "%", step: 5, needs: "you_beam" },
  ],
  globe: [
    { key: "globe_spin", name: "Turning", help: "100 is as you designed it. 0 turns only when someone scrolls.", unit: "%", step: 5 },
    { key: "globe_beams", name: "Lines", help: "How many circle the globe." },
    { key: "globe_speed", name: "Line speed", help: "100 is as you designed it.", unit: "%", step: 5 },
  ],
};
/** More of these than in the original is more work for a phone. */
const HEAVY: Record<Drawn, NumberKey[]> = { you: ["you_count"], globe: ["globe_dots", "globe_stars", "globe_beams"] };
const keysOf = (w: Which, b: Back) => (Object.keys(b) as (keyof Back)[]).filter((k) => k.startsWith(`${w}_`));
const part = (w: Which, b: Back): BackDraft => Object.fromEntries(keysOf(w, b).map((k) => [k, b[k]]));
const same = (w: Which, a: Back, b: Back) => keysOf(w, a).every((k) => a[k] === b[k]);

/** What lives behind Profile, Community and My Space. Bru designed the first two, so the page always offers the way back to them. */
export function BackgroundsPage({ draft, setDraft }: { draft: BackDraft; setDraft: (d: BackDraft) => void }) {
  const q = useSettings();
  const s = q.data;
  const { ask, say } = useDesk();
  const [w, setW] = useState<Which>("you");
  const [adding, setAdding] = useState(false);
  const ups = useQuery({ queryKey: ["backgrounds"], queryFn: () => get<{ items: Uploaded[] }>("/backgrounds"), refetchInterval: 8 * 60_000, enabled: !!s?.backgrounds }); // its links stop working after a while
  const sub = "What people see behind Profile, Community and My Space. Change it here and watch the phone.";
  if (s && !s.backgrounds) return <Head title="Backgrounds" sub="The server needs its update before this page works." />;
  return (
    <>
      <Head title="Backgrounds" sub={sub} />
      <Loaded q={q}>{s && (() => {
        const live = s.backgrounds, first = s.backgrounds_first, next: Back = { ...live, ...draft }, off = !s.editable;
        const set = (d: BackDraft) => {
          const all = { ...draft, ...d };
          setDraft(Object.fromEntries(Object.entries(all).filter(([k, v]) => v !== live[k as keyof Back])));
        };
        const changed = Object.keys(draft).length > 0, none = !next.you_icons;
        const all = ups.data?.items ?? [], pic = all.find((x) => x.id === next[`${w}_pic`]) ?? null, own = !!next[`${w}_pic`];
        const other = (["you", "globe", "space"] as const).find((x) => x !== w && !same(x, next, live));
        const heavy = w !== "space" && !own && HEAVY[w].some((k) => next[k] > first[k]);
        const row = (l: Line) => {
          const [lo, hi] = s.bounds[l.key] ?? [0, 100], v = next[l.key];
          return (
            <Row key={l.key} t={l.name} d={l.help} was={v !== live[l.key] ? `${live[l.key]}${l.unit ?? ""}` : null} back={() => set({ [l.key]: live[l.key] })}>
              <input type="range" aria-label={l.name} aria-valuetext={`${v}${l.unit ?? ""}`} min={lo} max={hi} step={l.step} value={v} disabled={off || (!!l.needs && !next[l.needs])}
                style={{ "--p": `${(v - lo) / (hi - lo) * 100}%` } as CSSProperties} onChange={(e) => set({ [l.key]: Number(e.target.value) })} />
              <output className="num">{v !== live[l.key] ? <mark>{v}{l.unit}</mark> : <>{v}{l.unit}</>}</output>
            </Row>
          );
        };
        const toggle = (key: "you_on" | "you_moves" | "you_beam" | "globe_on" | "globe_moves" | "space_on" | "space_moves", t: string, d: string, no = false) =>
          <Row t={t} d={d} tg><Switch label={t} on={next[key]} disabled={off || no} onChange={(on) => { set({ [key]: on }); setW(key.split("_")[0] as Which); }} /></Row>;
        const save = (b: Back, reason: string) => put("/settings", { backgrounds: b, reason });
        const publish = () => ask({
          title: "Change it for everyone?", yes: "Publish", note: "Why (optional)",
          body: `People see it the next time they open ${app()}. App builds from before this page keep the original.`,
          run: async ({ note }) => {
            const fresh = (await get<Settings>("/settings")).backgrounds;
            await save({ ...fresh, ...draft }, note); setDraft({}); say("Published the backgrounds", () => save(fresh, "Undone right away"));
          },
        });
        const on = next[`${w}_on`];
        const choose = (id: string) => set({ [`${w}_pic`]: id, [`${w}_on`]: w === "space" ? !!id : true });
        const color = (at: Drawn) => (
          <Row t="Color" d="Black and white follows the light and dark look." wide>
            <Seg label="Color" value={next[`${at}_tint`]} options={[["ink", "Black and white"], ["colour", "Own color"]]} onChange={(v) => !off && set({ [`${at}_tint`]: v })} />
            {next[`${at}_tint`] === "colour" && <input type="color" aria-label="Own color" value={next[`${at}_hex`]} disabled={off} style={{ width: 52, height: 40 }} onChange={(e) => set({ [`${at}_hex`]: e.target.value.toUpperCase() })} />}
          </Row>);
        const still = "Off stands still and saves battery. Phones with animations turned off always see it still.";
        return (
          <>
            <div className="shows">
              {toggle("you_on", "Show the background behind Profile", "Off leaves the page plain.")}
              {toggle("globe_on", "Show the background behind Community", "Off leaves the page plain.")}
              {toggle("space_on", "Show the background behind My Space", next.space_pic ? "Off leaves the page plain." : "Upload one for My Space first.", !next.space_pic)}
            </div>
            <Seg<Which> label="Which background" value={w} onChange={setW} options={[["you", "Profile"], ["globe", "Community"], ["space", "My Space"]]} />
            <div className="backs">
              <Phone b={next} w={w} pic={pic} />
              <div>
                <Choice w={w} chosen={next[`${w}_pic`]} all={all} off={off} pick={choose} add={() => setAdding(true)} />
                {ups.error ? <p className="meta" role="alert">The uploaded backgrounds didn’t load. <button className="link" onClick={() => void ups.refetch()}>Try again</button></p> : null}
                {!on ? (w !== "space" || own) && <p className="meta">This background is hidden. Switch it on above to change how it looks.</p> : own ? <>
                  {row({ key: `${w}_fade`, name: "Strength", help: "How clearly it shows. Behind words it always turns paler.", unit: "%" })}
                  {pic?.kind === "moving" && toggle(`${w}_moves`, "Movement", still)}
                </> : w !== "space" && <>
                  {MAIN[w].map(row)}
                  {w === "you" && <Icons v={next.you_icons} off={off} set={(v) => set({ you_icons: v })} />}
                  {color(w)}
                  {toggle(`${w}_moves`, "Movement", still)}
                  {next[`${w}_moves`] && <details className="fine" open><summary><ChevronRight className="i" />How it moves</summary>
                    {w === "you" && toggle("you_beam", "The line", "It wanders and parts the icons like water. A tap calls it.")}
                    {MOTION[w].map(row)}
                  </details>}
                  {heavy && <p className="meta" role="status" style={{ marginTop: 14 }}><mark>More work for phones</mark> This has more to draw than your original. Try it on your oldest phone before you keep it.</p>}
                </>}
              </div>
            </div>
            <div className="bulk backbar">
              <span className="meta" style={{ flex: 1 }}>{none ? "Choose at least one icon." : changed ? <><mark>Not published</mark> People still see what was there before.{other && <> You also changed {NAME[other]}.</>}</> : same(w, live, first) ? (w === "space" ? "My Space is plain now." : "People see your original now.") : "This is what people see now."}</span>
              {!same(w, next, first) && !off && <button className="b q" onClick={() => set(part(w, first))}>{w === "space" ? "Back to plain" : "Back to your original"}</button>}
              <button className="b q" disabled={!changed} onClick={() => setDraft({})}>Undo changes</button>
              <button className="b k" disabled={!changed || none || off} onClick={publish}>Publish</button>
            </div>
            {adding && <Add place={NAME[w]} onClose={() => setAdding(false)} done={(id) => { setAdding(false); choose(id); }} />}
          </>
        );
      })()}</Loaded>
    </>
  );
}

function Row({ t, d, tg, wide, was, back, children }: { t: string; d: string; tg?: boolean; wide?: boolean; was?: string | null; back?: () => void; children: ReactNode }) {
  return (
    <div className={`row ${tg ? "sws" : wide ? "wd2" : ""}`}>
      <div><h3>{t}</h3><p className="meta">{d}</p>{was != null && <p className="was">Phones have {was}. <button className="link" onClick={back}>Put back</button></p>}</div>
      <div className="c">{children}</div>
    </div>
  );
}

function Icons({ v, off, set }: { v: string; off: boolean; set: (v: string) => void }) {
  const on = new Set(v ? v.split(",") : []);
  const pick = (keys: string[]) => set(BACK_ICONS.map((x) => x[0]).filter((k) => keys.includes(k)).join(","));
  return (
    <div className="pick">
      <div className="ph4"><h3>Icons</h3><span className="meta" aria-live="polite">{on.size} of {BACK_ICONS.length}</span>
        <button className="link" disabled={off} onClick={() => pick(BACK_ICONS.map((x) => x[0]))}>All</button>
        <button className="link" disabled={off} onClick={() => set("")}>None</button></div>
      <div className="pool" role="group" aria-label="Icons">{BACK_ICONS.map(([k, name, svg]) => (
        <button key={k} title={name} aria-label={name} aria-pressed={on.has(k)} disabled={off} onClick={() => pick(on.has(k) ? [...on].filter((x) => x !== k) : [...on, k])}>
          <svg viewBox="0 0 24 24" dangerouslySetInnerHTML={{ __html: svg }} /></button>))}</div>
    </div>
  );
}

/** Every background this place can have: the original, and all that were ever uploaded. */
function Choice({ w, chosen, all, off, pick, add }: { w: Which; chosen: string; all: Uploaded[]; off: boolean; pick: (id: string) => void; add: () => void }) {
  const first = w === "you" ? "Your icons" : w === "globe" ? "Your globe" : "None, plain";
  return (
    <div className="pick">
      <div className="ph4"><h3>Background</h3><button className="b sm" disabled={off} onClick={add}><Upload className="i" />Upload new</button></div>
      <div className="walls" role="group" aria-label={`Background behind ${NAME[w]}`}>
        <button aria-pressed={!chosen} disabled={off} onClick={() => pick("")}><span className="th">{w === "space" ? "Plain" : "Original"}</span><span>{first}</span></button>
        {all.map((x) => (
          <button key={x.id} aria-pressed={chosen === x.id} disabled={off} onClick={() => pick(x.id)}>
            <span className="th">{x.kind === "moving" ? <video src={x.light.url} muted playsInline preload="metadata" /> : <img src={x.light.url} alt="" loading="lazy" />}</span>
            <span>{x.name}</span><span className="meta">{x.kind === "moving" ? "Moving" : "Still"}</span>
          </button>))}
      </div>
    </div>
  );
}

const TYPES = ".png,.jpg,.jpeg,.webp,.mp4,image/png,image/jpeg,image/webp,video/mp4";
/** A new background: a name, and a file for each look. The server checks both; nothing is published by it. */
function Add({ place, onClose, done }: { place: string; onClose: () => void; done: (id: string) => void }) {
  const client = useQueryClient();
  const [name, setName] = useState(""), [files, setFiles] = useState<{ light?: File; dark?: File }>({});
  const [busy, setBusy] = useState(""), [wrong, setWrong] = useState("");
  const id = useRef("");
  const missing = !name.trim() ? "Give it a name." : !files.light ? "Choose the light version." : !files.dark ? "Choose the dark version." : "";
  const send = async () => {
    if (missing) { setWrong(missing); return; }
    let at = "";
    try {
      setWrong(""); setBusy("Starting");
      if (!id.current) id.current = (await post<{ id: string }>("/backgrounds", { name: name.trim() })).id;
      for (const theme of ["light", "dark"] as const) {
        const f = files[theme]!; at = `The ${theme} version: `; setBusy(`Uploading the ${theme} version`);
        const film = f.type === "video/mp4" || /\.mp4$/i.test(f.name);
        if (f.size > (film ? 8 : 5) * 1024 * 1024) throw new Error(`this file is ${(f.size / 1024 / 1024).toFixed(1)} MB; ${film ? "a moving background can be 8" : "a still one can be 5"} MB at most`);
        await putBytes(`/backgrounds/${id.current}/${theme}`, await f.arrayBuffer(), f.type || "application/octet-stream");
      }
      await client.invalidateQueries({ queryKey: ["backgrounds"] });
      done(id.current);
    } catch (e) { setWrong(at + (e instanceof Error ? e.message : "that didn’t work, try again")); setBusy(""); }
  };
  const field = (theme: "light" | "dark", t: string, d: string) => (
    <label className="lb">{t}<input className="f" type="file" accept={TYPES} disabled={!!busy} onChange={(e) => { setWrong(""); setFiles({ ...files, [theme]: e.target.files?.[0] }); }} /><span className="meta">{d}</span></label>);
  return (
    <Drawer title="New background" sub={`For ${place}. You can use it in the other places too.`} onClose={onClose}>
      <form className="newback" onSubmit={(e) => { e.preventDefault(); void send(); }}>
        <label className="lb">Name<input className="f" value={name} maxLength={60} disabled={!!busy || !!id.current} onChange={(e) => { setWrong(""); setName(e.target.value); }} /><span className="meta">Only admins see it.</span></label>
        {field("light", "Light version", "Drawn on white, #FFFFFF.")}
        {field("dark", "Dark version", "Drawn on near black, #0A0A0A.")}
        <p className="meta">Still: PNG, JPG or WebP, 1440 × 3200, up to 5 MB.<br />Moving: MP4 (H.264) without sound, 1080 × 2400, 4 to 15 seconds, 30 frames a second, up to 8 MB.</p>
        {wrong && <p role="alert"><mark>{wrong}</mark></p>}
        <button className="b k" disabled={!!busy}>{busy || "Upload"}</button>
        <p className="meta">People see it only after you press Publish. Every upload is kept, so you can go back to it.</p>
      </form>
    </Drawer>
  );
}

/** The page of the phone in the preview, in the app's own units: 390 wide, and what stands above the picture. */
const WIDE = 390, HIGH = 660, ABOVE = 56;
const LOOKS = { light: { bg: "#FFFFFF", ink: "#0A0A0A" }, dark: { bg: "#0A0A0A", ink: "#FAFAFA" } } as const;
/** What has to be laid out again when it changes; the rest is taken over while it moves. */
const laid = (w: Drawn, b: Back) => (w === "you" ? [b.you_count, b.you_size, b.you_icons] : [b.globe_size, b.globe_dots, b.globe_stars, b.globe_beams]).join();

function Phone({ b, w, pic }: { b: Back; w: Which; pic: Uploaded | null }) {
  const [theme, setTheme] = useState<"light" | "dark">("light");
  const [fits, setFits] = useState<number | null>(null);
  const canvas = useRef<HTMLCanvasElement>(null), page = useRef<HTMLDivElement>(null);
  const own = !!b[`${w}_pic`], shown = b[`${w}_on`] ? pic : null, film = useRef<HTMLVideoElement>(null);
  const now = useRef({ b, w, theme, own }), live = useRef<(Living & { take(b: Back): void }) | null>(null), last = useRef({ x: 0, y: 0, t: 0 });
  now.current = { b, w, theme, own };
  const on = b[`${w}_on`], moves = b[`${w}_moves`], key = w === "space" || own ? "" : laid(w, b);
  useEffect(() => {
    if (!on || own || w === "space") { live.current = null; setFits(null); return; }
    if (w === "you") { const p = new Water(now.current.b, WIDE, HIGH); live.current = p; setFits(p.items.length); } else { live.current = new Globe(now.current.b, WIDE, HIGH, ABOVE); setFits(null); }
  }, [on, w, key, own]);
  useEffect(() => { const v = film.current; if (v) { if (moves && !matchMedia("(prefers-reduced-motion: reduce)").matches) void v.play().catch(() => {}); else { v.pause(); v.currentTime = 0; } } }, [moves, shown, theme]);
  useEffect(() => {
    const el = canvas.current!, c = el.getContext("2d")!, calm = matchMedia("(prefers-reduced-motion: reduce)");
    let words: Box[] = [], frame = 0, old = 0, left = 0;
    const fit = () => {
      const o = el.getBoundingClientRect(), k = WIDE / o.width, d = min(devicePixelRatio || 1, 2);
      el.width = Math.round(o.width * d); el.height = Math.round(o.height * d);
      const range = document.createRange(), all: Box[] = [], walk = document.createTreeWalker(page.current!, NodeFilter.SHOW_TEXT);
      while (walk.nextNode()) { range.selectNodeContents(walk.currentNode); for (const r of range.getClientRects()) if (r.width > 1) all.push([(r.left - o.left) * k, (r.top - o.top) * k, (r.right - o.left) * k, (r.bottom - o.top) * k]); }
      words = all;
    };
    const show = (t: number) => {
      frame = requestAnimationFrame(show);
      const { b, w, theme, own } = now.current, p = live.current, still = calm.matches || !b[`${w}_moves`];
      left += min(0.05, (t - old) / 1000); old = t;
      if (p) { p.take(b); let n = 0; while (left >= 1 / 60 - 1e-3 && n++ < 3) { if (!still) p.step(); left -= 1 / 60; } }
      if (left > 1 / 60) left = 0;
      const k = el.width / WIDE; c.setTransform(1, 0, 0, 1, 0, 0); c.clearRect(0, 0, el.width, el.height); c.setTransform(k, 0, 0, k, 0, 0);
      if (p && w !== "space") p.draw(c, inkOf(b, w, LOOKS[theme].ink), theme === "dark", words, still);
      else if (own && b[`${w}_on`]) veil(c, LOOKS[theme].bg, words);
    };
    const seen = new ResizeObserver(fit); seen.observe(el); fit(); void document.fonts.ready.then(fit);
    frame = requestAnimationFrame((t) => { old = t; show(t); });
    return () => { cancelAnimationFrame(frame); seen.disconnect(); };
  }, [w]);
  const tap = (e: React.PointerEvent) => {
    if (!moves || matchMedia("(prefers-reduced-motion: reduce)").matches) return;
    const o = canvas.current!.getBoundingClientRect(), k = WIDE / o.width, x = (e.clientX - o.left) * k, y = (e.clientY - o.top) * k, was = last.current;
    live.current?.tap(x, y, e.timeStamp - was.t < 320 && Math.hypot(x - was.x, y - was.y) < 40); last.current = { x, y, t: e.timeStamp };
  };
  const look = LOOKS[theme];
  return (
    <figure className="phone">
      <div className={`scr ${theme}`} style={{ background: look.bg, color: look.ink }} onPointerDown={tap}>
        {shown && (shown.kind === "moving" ? <video key={shown.id + theme} ref={film} className="own" src={shown[theme].url} muted loop playsInline autoPlay={moves} style={{ opacity: b[`${w}_fade`] / 100 }} />
          : <img className="own" src={shown[theme].url} alt="" style={{ opacity: b[`${w}_fade`] / 100 }} />)}
        <canvas ref={canvas} aria-hidden />
        <div className="bar" style={{ background: look.bg }}>{w === "you" ? "You" : NAME[w]}</div>
        <div ref={page} key={w} className="pg0">{w === "you" ? <>
          <b className="nm">Asha Rao</b><span>@asharao</span>
          <div className="gl"><p><b>128</b>Seen</p><p><b>41</b>Opened</p><p><b>17</b>Useful</p></div>
          <div className="gl col"><b>Hashtags you follow</b><span>#water #monsoon #code</span></div>
        </> : w === "space" ? <>
          <span>Private until you post them.</span>
          {["Shop opening notes", "Chemistry lab report"].map((n) => <div key={n} className="card0" style={{ background: look.bg }}><b>{n}</b><span>Example file</span></div>)}
        </> : <>
          <b className="nm">People you subscribe to</b><span>Example names, not real people</span>
          <ul>{["Ravi Menon", "Garden club", "Meera Iyer"].map((n) => <li key={n}><i />{n}</li>)}</ul>
        </>}</div>
      </div>
      <figcaption>
        <Seg label="Look of the preview" value={theme} options={[["light", "Light"], ["dark", "Dark"]]} onChange={setTheme} />
        <span className="meta" aria-live="polite">{!on ? "People see the plain page." : own ? (shown?.kind === "moving" ? (moves ? "It plays over and over, without sound." : "It stands still.") : "A still picture.") : fits !== null && fits < b.you_count ? `This phone has room for ${fits} of the ${b.you_count} icons.` : moves ? "Tap the phone to call the line. Tap twice and it hurries." : "It stands still."}</span>
      </figcaption>
    </figure>
  );
}
const min = Math.min;
/** The page's own colour behind its words, over an uploaded background (Uploaded.kt does the same). */
function veil(c: CanvasRenderingContext2D, paper: string, words: Box[]) {
  c.fillStyle = paper; c.globalAlpha = 0.34;
  for (const [l, t, r, b] of words) for (let k = 3; k >= 0; k--) { const out = 2 + k * 4; c.beginPath(); c.roundRect(l - out, t - out, r - l + 2 * out, b - t + 2 * out, 4 + out); c.fill(); }
  c.globalAlpha = 1;
}
