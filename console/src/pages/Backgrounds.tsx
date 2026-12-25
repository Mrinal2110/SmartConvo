import { ChevronRight } from "lucide-react";
import { type CSSProperties, type ReactNode, useEffect, useRef, useState } from "react";
import { Head, Loaded, Seg, Switch, useDesk } from "../components/ui";
import { get, put } from "../lib/api";
import { BACK_ICONS } from "../lib/backIcons";
import { type Box, Globe, inkOf, type Living, Water } from "../lib/behind";
import { app } from "../lib/brand";
import type { Backgrounds as Back, Settings } from "../lib/types";
import { useSettings } from "./Controls";

export type BackDraft = Partial<Back>;
type Which = "you" | "globe";
type NumberKey = { [K in keyof Back]: Back[K] extends number ? K : never }[keyof Back];
type Line = { key: NumberKey; name: string; help: string; unit?: string; step?: number; needs?: "you_beam" };

const MAIN: Record<Which, Line[]> = {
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
const MOTION: Record<Which, Line[]> = {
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
const HEAVY: Record<Which, NumberKey[]> = { you: ["you_count"], globe: ["globe_dots", "globe_stars", "globe_beams"] };
const keysOf = (w: Which, b: Back) => (Object.keys(b) as (keyof Back)[]).filter((k) => k.startsWith(`${w}_`));
const part = (w: Which, b: Back): BackDraft => Object.fromEntries(keysOf(w, b).map((k) => [k, b[k]]));
const same = (w: Which, a: Back, b: Back) => keysOf(w, a).every((k) => a[k] === b[k]);

/** The two pictures behind Community. Bru designed both, so the page always offers the way back to the originals. */
export function BackgroundsPage({ draft, setDraft }: { draft: BackDraft; setDraft: (d: BackDraft) => void }) {
  const q = useSettings();
  const s = q.data;
  const { ask, say } = useDesk();
  const [w, setW] = useState<Which>("you");
  const sub = "The moving pictures behind Profile and Community. Change them here and watch the phone.";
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
        const other = (["you", "globe"] as const).find((x) => x !== w && !same(x, next, live));
        const heavy = HEAVY[w].some((k) => next[k] > first[k]);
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
        const toggle = (key: "you_on" | "you_moves" | "you_beam" | "globe_on" | "globe_moves", t: string, d: string) =>
          <Row t={t} d={d} tg><Switch label={t} on={next[key]} disabled={off} onChange={(on) => { set({ [key]: on }); setW(key.startsWith("you") ? "you" : "globe"); }} /></Row>;
        const save = (b: Back, reason: string) => put("/settings", { backgrounds: b, reason });
        const publish = () => ask({
          title: "Change it for everyone?", yes: "Publish", note: "Why (optional)",
          body: `People see it the next time they open ${app()}. App builds from before this page keep the original.`,
          run: async ({ note }) => {
            const fresh = (await get<Settings>("/settings")).backgrounds;
            await save({ ...fresh, ...draft }, note); setDraft({}); say("Published the backgrounds", () => save(fresh, "Undone right away"));
          },
        });
        const on = next[`${w}_on`], tint = next[`${w}_tint`];
        return (
          <>
            <div className="shows">
              {toggle("you_on", "Show the icons behind Profile", "Off leaves the profile page plain.")}
              {toggle("globe_on", "Show the globe behind Community", "Off leaves the Community page plain.")}
            </div>
            <Seg<Which> label="Which background" value={w} onChange={setW} options={[["you", "Icons behind Profile"], ["globe", "Globe behind Community"]]} />
            <div className="backs">
              <Phone b={next} w={w} />
              <div>
                {!on ? <p className="meta">This background is hidden. Switch it on above to change how it looks.</p> : <>
                  {MAIN[w].map(row)}
                  {w === "you" && <Icons v={next.you_icons} off={off} set={(v) => set({ you_icons: v })} />}
                  <Row t="Color" d="Black and white follows the light and dark look." wide>
                    <Seg label="Color" value={tint} options={[["ink", "Black and white"], ["colour", "Own color"]]} onChange={(v) => !off && set({ [`${w}_tint`]: v })} />
                    {tint === "colour" && <input type="color" aria-label="Own color" value={next[`${w}_hex`]} disabled={off} style={{ width: 52, height: 40 }} onChange={(e) => set({ [`${w}_hex`]: e.target.value.toUpperCase() })} />}
                  </Row>
                  {toggle(`${w}_moves`, "Movement", "Off stands still and saves battery. Phones with animations turned off always see it still.")}
                  {next[`${w}_moves`] && <details className="fine" open><summary><ChevronRight className="i" />How it moves</summary>
                    {w === "you" && toggle("you_beam", "The line", "It wanders and parts the icons like water. A tap calls it.")}
                    {MOTION[w].map(row)}
                  </details>}
                  {heavy && <p className="meta" role="status" style={{ marginTop: 14 }}><mark>More work for phones</mark> This has more to draw than your original. Try it on your oldest phone before you keep it.</p>}
                </>}
              </div>
            </div>
            <div className="bulk backbar">
              <span className="meta" style={{ flex: 1 }}>{none ? "Choose at least one icon." : changed ? <><mark>Not published</mark> People still see what was there before.{other && <> You also changed the {other === "you" ? "icons" : "globe"}.</>}</> : same(w, live, first) ? "People see your original now." : "This is what people see now."}</span>
              {!same(w, next, first) && !off && <button className="b q" onClick={() => set(part(w, first))}>Back to your original</button>}
              <button className="b q" disabled={!changed} onClick={() => setDraft({})}>Undo changes</button>
              <button className="b k" disabled={!changed || none || off} onClick={publish}>Publish</button>
            </div>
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

/** The page of the phone in the preview, in the app's own units: 390 wide, and what stands above the picture. */
const WIDE = 390, HIGH = 660, ABOVE = 56;
const LOOKS = { light: { bg: "#FFFFFF", ink: "#0A0A0A" }, dark: { bg: "#0A0A0A", ink: "#FAFAFA" } } as const;
/** What has to be laid out again when it changes; the rest is taken over while it moves. */
const laid = (w: Which, b: Back) => (w === "you" ? [b.you_count, b.you_size, b.you_icons] : [b.globe_size, b.globe_dots, b.globe_stars, b.globe_beams]).join();

function Phone({ b, w }: { b: Back; w: Which }) {
  const [theme, setTheme] = useState<"light" | "dark">("light");
  const [fits, setFits] = useState<number | null>(null);
  const canvas = useRef<HTMLCanvasElement>(null), page = useRef<HTMLDivElement>(null);
  const now = useRef({ b, w, theme }), live = useRef<(Living & { take(b: Back): void }) | null>(null), last = useRef({ x: 0, y: 0, t: 0 });
  now.current = { b, w, theme };
  const on = b[`${w}_on`], moves = b[`${w}_moves`], key = laid(w, b);
  useEffect(() => {
    if (!on) { live.current = null; setFits(null); return; }
    if (w === "you") { const p = new Water(now.current.b, WIDE, HIGH); live.current = p; setFits(p.items.length); } else { live.current = new Globe(now.current.b, WIDE, HIGH, ABOVE); setFits(null); }
  }, [on, w, key]);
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
      const { b, w, theme } = now.current, p = live.current, still = calm.matches || !b[`${w}_moves`];
      left += min(0.05, (t - old) / 1000); old = t;
      if (p) { p.take(b); let n = 0; while (left >= 1 / 60 - 1e-3 && n++ < 3) { if (!still) p.step(); left -= 1 / 60; } }
      if (left > 1 / 60) left = 0;
      const k = el.width / WIDE; c.setTransform(1, 0, 0, 1, 0, 0); c.clearRect(0, 0, el.width, el.height); c.setTransform(k, 0, 0, k, 0, 0);
      p?.draw(c, inkOf(b, w, LOOKS[theme].ink), theme === "dark", words, still);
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
        <canvas ref={canvas} aria-hidden />
        <div className="bar">{w === "you" ? "You" : "Community"}</div>
        <div ref={page} key={w} className="pg0">{w === "you" ? <>
          <b className="nm">Asha Rao</b><span>@asharao</span>
          <div className="gl"><p><b>128</b>Seen</p><p><b>41</b>Opened</p><p><b>17</b>Useful</p></div>
          <div className="gl col"><b>Hashtags you follow</b><span>#water #monsoon #code</span></div>
        </> : <>
          <b className="nm">People you subscribe to</b><span>Example names, not real people</span>
          <ul>{["Ravi Menon", "Garden club", "Meera Iyer"].map((n) => <li key={n}><i />{n}</li>)}</ul>
        </>}</div>
      </div>
      <figcaption>
        <Seg label="Look of the preview" value={theme} options={[["light", "Light"], ["dark", "Dark"]]} onChange={setTheme} />
        <span className="meta" aria-live="polite">{!on ? "Hidden. People see the plain page." : fits !== null && fits < b.you_count ? `This phone has room for ${fits} of the ${b.you_count} icons.` : moves ? "Tap the phone to call the line. Tap twice and it hurries." : "It stands still."}</span>
      </figcaption>
    </figure>
  );
}
const min = Math.min;
