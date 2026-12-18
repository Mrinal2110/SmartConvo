// A live, playable copy of the phone's Home (3D deck or list), driven by the App look settings.
// Same maths as the app (Deck3D.kt place() and the trailing loop), at real phone size (360 dp wide) scaled down,
// so every number in the Console means the same thing here as on a phone. Scroll, drag, tap and double tap work.
import { useEffect, useLayoutEffect, useRef, useState } from "react";
import type { Deck } from "../lib/types";

type Post = { id: string; title: string; desc: string; source: string; verified: boolean; type: "PDF" | "Text" | "DOCX"; kws: string[]; likes: number; saves: number; pinned?: boolean };

const POSTS: Post[] = [
  { id: "a", title: "Term 2 exam timetable", desc: "Dates and times for every exam, class by class, with what to bring on the day.", source: "Maplewood Public School", verified: true, type: "PDF", kws: ["exam", "school"], likes: 128, saves: 41, pinned: true },
  { id: "b", title: "Water cut on Sunday", desc: "No water supply from 6 am to 2 pm in wards 10 to 14 while the main pipe is repaired.", source: "Riverside Residents", verified: false, type: "Text", kws: ["water", "ward"], likes: 64, saves: 12 },
  { id: "c", title: "School fees for 2027", desc: "New fee table for every class, due dates and the late fee after the 10th of each month.", source: "Maplewood Public School", verified: true, type: "PDF", kws: ["fees", "school"], likes: 210, saves: 98 },
  { id: "d", title: "Market prices this week", desc: "Rice, dal, onions and tomatoes at the town market, compared with last week.", source: "Town Market Board", verified: true, type: "DOCX", kws: ["prices"], likes: 37, saves: 9 },
  { id: "e", title: "Bus pass forms", desc: "Student bus pass form with the documents you need and where to hand it in.", source: "City Transport", verified: false, type: "PDF", kws: ["bus", "school"], likes: 22, saves: 15 },
  { id: "f", title: "Library opens late", desc: "The library is open till 9 pm during exams. Quiet rooms can be booked at the desk.", source: "Riverside Library", verified: false, type: "Text", kws: ["library", "exam"], likes: 18, saves: 4 },
  { id: "g", title: "Ward 12 meeting", desc: "Residents meeting on Saturday at 5 pm about roads, water and the new park.", source: "Riverside Residents", verified: false, type: "Text", kws: ["ward", "water"], likes: 45, saves: 7 },
  { id: "h", title: "Scholarship list", desc: "Names of students who got the merit scholarship and how the money is paid.", source: "Maplewood Public School", verified: true, type: "PDF", kws: ["fees", "exam"], likes: 301, saves: 120 },
];
const KEYWORDS = ["exam", "water", "fees", "bus", "library", "ward", "school", "prices"];
const TYPE_COLOR: Record<Post["type"], string> = { PDF: "#E5484D", Text: "#8E8E93", DOCX: "#2F6FEB" };

const W = 360, H = 760, STATUS = 24, DOCK = 76 + 24; // dp, like a common Android phone

export function HomeDemo({ d, scale = 0.72 }: { d: Deck; scale?: number }) {
  const [phoneDark, setPhoneDark] = useState(false);
  const [auto, setAuto] = useState(true);
  const [hud, setHud] = useState({ front: 0, headShown: true, focused: null as string | null, pull: 0, note: "" });
  const deckMode = d.style !== "list";
  const count = POSTS.length + (d.show_end ? 1 : 0);
  const last = count - 1;

  // ---------------------------------------------------------------- motion state (kept out of React for speed)
  const s = useRef({ index: 0, vel: 0, target: null as number | null, tweenFrom: 0, tweenStart: 0, rel: new Map<number, number>(), dir: 0,
    drag: null as null | { y: number; t: number; v: number; moved: number }, focused: null as string | null, pull: 0, headF: 1, lastTap: 0, autoAt: 0, lastWheel: 0 });
  const cardEls = useRef(new Map<number, HTMLDivElement>());
  const heights = useRef(new Map<number, number>());
  const dRef = useRef(d); dRef.current = d;
  const headEl = useRef<HTMLDivElement>(null);
  const headH = STATUS + 44 + (d.show_sources ? 30 : 0) + (d.show_types ? 30 : 0) + 6;
  const headRef = useRef(headH); headRef.current = headH;

  const perCard = () => dRef.current.away_dp * 100 / Math.max(10, dRef.current.speed_pct);
  const top = () => STATUS + (headRef.current - STATUS) * s.current.headF + dRef.current.top_gap_dp;


  // ---------------------------------------------------------------- the frame loop (Deck3D place() + follow + head)
  useEffect(() => {
    let raf = 0, prev = performance.now();
    const frame = (now: number) => {
      const st = s.current, dd = dRef.current, dt = Math.min(0.05, (now - prev) / 1000); prev = now;
      // auto play: one card forward every 1.8 s, back to the start at the end
      if (auto && !st.drag && now - st.autoAt > 1800) {
        st.autoAt = now; st.focused = null;
        const next = Math.round(st.index) >= last ? 0 : Math.round(st.index) + 1;
        st.dir = next > st.index ? 1 : -1;
        st.target = next; st.vel = 0;
      }
      // Same motion as the app (prototype animate()): momentum, friction 0.9 per frame, then it settles on a card.
      const f = dt * 60, maxV = 0.22 * dd.fling_pct / 100;
      if (st.target != null) { // auto play glides to the next card
        st.index += (st.target - st.index) * (1 - Math.pow(0.9, f));
        if (Math.abs(st.target - st.index) < 0.002) { st.index = st.target; st.target = null; }
      } else {
        let v = Math.max(-maxV, Math.min(maxV, st.vel)) * Math.pow(0.9, f);
        if (Math.abs(v) < 0.001) v = 0;
        st.index += v * f;
        if (!st.drag && Date.now() - st.lastWheel > 120 && Math.abs(v) < 0.03) {
          const g = Math.round(st.index), rate = dd.snap_ms > 0 ? 1 - Math.exp(-f * 16.67 * 3 / dd.snap_ms) : 1 - Math.pow(0.88, f);
          st.index += (g - st.index) * rate; if (Math.abs(g - st.index) < 0.002) st.index = g;
        }
        if (st.index < 0) { st.index = 0; v = 0; } if (st.index > last) { st.index = last; v = 0; }
        st.vel = v;
        if (v < -0.004) st.dir = -1; else if (v > 0.004) st.dir = 1;
      }
      if (!st.drag && st.pull > 0) st.pull = Math.max(0, st.pull - 300 * dt);
      // head: shown at the start and when going back, hidden while going forward (if the setting is on)
      const want = !deckMode ? st.headF : !dd.hide_head || st.index < 1 || st.dir <= 0 ? 1 : 0; // the list moves its head itself
      st.headF += (want - st.headF) * Math.min(1, dt * 10);
      if (headEl.current && deckMode) headEl.current.style.transform = `translateY(${-(headRef.current - STATUS) * (1 - st.headF)}px)`;
      // cards behind trail the front one (follow_pct)
      const follow = dd.follow_pct / 100;
      for (let i = 0; i < count; i++) {
        const target = i - st.index, cur = st.rel.get(i);
        if (cur == null || follow >= 1) st.rel.set(i, target);
        else { const k1 = target <= 0 ? 0.5 : follow / (1 + 0.2 * target), k = 1 - Math.pow(1 - k1, f); const n = cur + (target - cur) * k; st.rel.set(i, Math.abs(n - target) < 0.0005 ? target : n); }
      }
      if (deckMode) place(st);
      setHud((h) => {
        const front = Math.round(st.index), pull = Math.round(st.pull);
        return h.front === front && h.headShown === st.headF > 0.5 && h.focused === st.focused && h.pull === pull ? h : { ...h, front, headShown: st.headF > 0.5, focused: st.focused, pull };
      });
      raf = requestAnimationFrame(frame);
    };
    const place = (st: typeof s.current) => {
      const dd = dRef.current, behind = Math.min(8, Math.max(1, dd.behind)), t0 = top() + st.pull, vpH = H - DOCK;
      const frontI = Math.min(last, Math.max(0, Math.floor(st.index)));
      const bigH = Math.min(heights.current.get(frontI) ?? 230, (vpH - top()) * dd.front_height_pct / 100);
      const strip = Math.max(dd.strip_dp, (vpH - top() - bigH - 8) / behind);
      for (const [i, el] of cardEls.current) {
        const rel = st.rel.get(i) ?? i - st.index, h = heights.current.get(i) ?? 230, key = i < POSTS.length ? POSTS[i].id : "end";
        let y: number, rx: number, sc: number, a: number, dim: number;
        if (st.focused === key) { y = Math.max(t0, (vpH - h) / 2 + 18); rx = 0; sc = 1; a = 1; dim = 0; }
        else if (rel >= 0) {
          sc = Math.max(0.8, 1 - rel * dd.back_shrink10 / 1000) * 900 / (900 + rel * dd.depth);
          const bottom = t0 + bigH + rel * strip;
          y = rel < 1 ? t0 + rel * (bottom - h - t0) : bottom - h; y = Math.max(y, t0 + rel * 6);
          rx = Math.max(-dd.max_tilt, -rel * dd.tilt10 / 10); if (dd.lean === "forward") rx = -rx;
          a = rel > behind ? Math.max(0, 1 - (rel - behind) * 1.2) : 1;
          dim = phoneDarkRef.current ? Math.min(dd.dim_pct / 100, rel * 0.1) : Math.min(dd.dim_pct / 100 / 3, rel * 0.035);
        } else { const k = -rel; y = t0 - k * dd.away_dp; rx = k * dd.away_tilt10 / 10; sc = 1 + k * dd.away_grow10 / 1000; a = Math.max(0, 1 - k * dd.away_fade_pct / 100); dim = 0; }
        const hidden = rel > behind + 1 || a <= 0.001;
        el.style.visibility = hidden ? "hidden" : "visible";
        const z = dd.zoom_pct / 100;
        el.style.transform = `translateY(${y + h * sc * (z - 1)}px) perspective(${dd.camera * 60}px) rotateX(${rx}deg) scale(${sc * z})`;
        const others = st.focused != null && st.focused !== key; // focus: the rest fade, blur and darken (prototype)
        el.style.opacity = String(others ? 0.16 : a);
        el.style.filter = others ? "blur(5px) brightness(.35)" : "";
        el.style.zIndex = String(st.focused === key ? 500 : 300 - i);
        const shade = el.querySelector<HTMLDivElement>("[data-dim]"); if (shade) shade.style.opacity = String(dim);
      }
    };
    raf = requestAnimationFrame(frame);
    return () => cancelAnimationFrame(raf);
  }, [auto, count, last, deckMode]);

  const phoneDarkRef = useRef(phoneDark); phoneDarkRef.current = phoneDark;

  // measure card heights (they change with text sizes, padding and switches)
  useLayoutEffect(() => { for (const [i, el] of cardEls.current) heights.current.set(i, el.offsetHeight); });

  // ---------------------------------------------------------------- input: wheel, drag, tap, double tap
  const stopAuto = () => { if (auto) setAuto(false); };
  const onWheel = (e: WheelEvent) => {
    if (!deckMode) return;
    e.preventDefault();
    stopAuto();
    const st = s.current; st.focused = null; st.target = null; st.lastWheel = Date.now();
    st.vel += e.deltaY * 0.0012 * dRef.current.speed_pct / 100;
  };
  const phoneEl = useRef<HTMLDivElement>(null);
  const wheelRef = useRef(onWheel); wheelRef.current = onWheel;
  useEffect(() => {
    const el = phoneEl.current; if (!el) return;
    const h = (e: WheelEvent) => wheelRef.current(e);
    el.addEventListener("wheel", h, { passive: false });
    return () => el.removeEventListener("wheel", h);
  }, []);
  const onDown = (e: React.PointerEvent) => {
    if (!deckMode) return;
    stopAuto();
    (e.currentTarget as HTMLElement).setPointerCapture(e.pointerId);
    const st = s.current; st.target = null; st.vel = 0; st.drag = { y: e.clientY, t: performance.now(), v: 0, moved: 0 };
  };
  const onMove = (e: React.PointerEvent) => {
    const st = s.current; if (!st.drag) return;
    const dy = (e.clientY - st.drag.y) / scale, now = performance.now();
    st.drag.moved += Math.abs(dy);
    if (st.drag.moved > 6) st.focused = null;
    if (dRef.current.pull_refresh && st.index <= 0.001 && (dy > 0 || st.pull > 0)) st.pull = Math.min(90, Math.max(0, st.pull + dy * 0.5));
    else { st.vel = 0; if (dy) st.dir = dy < 0 ? 1 : -1; st.index = Math.min(last, Math.max(0, st.index - dy / perCard())); }
    st.drag.v = 0.7 * st.drag.v + 0.3 * (dy / Math.max(1, now - st.drag.t) * 1000); st.drag.y = e.clientY; st.drag.t = now;
  };
  const onUp = (e: React.PointerEvent) => {
    const st = s.current, dr = st.drag; if (!dr) return; st.drag = null;
    if (dr.moved < 6) { tap(e); return; }
    if (st.pull > 0) {
      if (st.pull >= dRef.current.pull_dp) { setHud((h) => ({ ...h, note: "Refreshing…" })); setTimeout(() => setHud((h) => ({ ...h, note: "" })), 900); }
      return;
    }
    // keep the finger's speed (cards per frame at 60 fps), like the app
    const dd = dRef.current, maxV = 0.22 * dd.fling_pct / 100;
    st.vel = Math.max(-maxV, Math.min(maxV, -dr.v / perCard() / 60 * dd.fling_pct / 100));
  };
  const tap = (e: React.PointerEvent) => {
    const st = s.current, now = performance.now(), dd = dRef.current;
    const el = (document.elementFromPoint(e.clientX, e.clientY) as HTMLElement | null)?.closest<HTMLElement>("[data-card]");
    if (!el) return;
    const key = el.dataset.card!;
    if (now - st.lastTap < 300 && dd.double_tap_source) { st.lastTap = 0; flash(`Double tap: opens ${POSTS.find((p) => p.id === key)?.source ?? "the source"}`); return; }
    st.lastTap = now;
    if (dd.tap_focus) st.focused = st.focused === key ? null : key; else flash("Tap: opens the post");
  };
  const flash = (note: string) => { setHud((h) => ({ ...h, note })); setTimeout(() => setHud((h) => (h.note === note ? { ...h, note: "" } : h)), 1400); };

  // ---------------------------------------------------------------- drawing
  const ink = (p: Post) => {
    const dark = d.dark_for === "all" || (d.dark_for === "verified" && p.verified) || (d.dark_for === "unverified" && !p.verified);
    const w = dark ? "dark" : "light";
    return { bg: d[`${w}_bg_hex`], text: d[`${w}_text_hex`], muted: d[`${w}_muted_hex`], accent: d[`${w}_accent_hex`] };
  };
  const page = phoneDark ? { bg: "#0B0B0C", text: "#FAFAFA", muted: "#9CA3AF", line: "rgba(255,255,255,.14)", chip: "#1C1C1E" } : { bg: "#F4F4F5", text: "#0A0A0A", muted: "#6B7280", line: "rgba(0,0,0,.12)", chip: "#FFFFFF" };
  const mark = (text: string, accent: string) => {
    if (!d.mark_keywords) return text;
    const re = new RegExp(`\\b(${KEYWORDS.join("|")})\\b`, "gi");
    return text.split(re).map((part, i) => i % 2 ? <b key={i} style={{ color: accent }}>{part}</b> : part);
  };
  const cardBody = (p: Post) => {
    const c = ink(p);
    return (
      <>
        <div className="flex items-center gap-1.5" style={{ fontSize: 12, color: c.muted }}>
          {d.show_pinned && p.pinned && <span className="font-semibold" style={{ color: c.accent }}>📌 Pinned</span>}
          {d.show_source && <span className="font-semibold" style={{ color: c.text }}>{p.source}</span>}
          {d.show_verified && p.verified && <span className="inline-flex items-center justify-center rounded-full" style={{ width: 15, height: 15, background: c.accent, color: c.bg, fontSize: 9 }}>✓</span>}
          {d.show_date && <span className="ml-auto">{["2h", "5h", "1d", "2d", "3d", "4d", "5d", "6d"][POSTS.indexOf(p)]}</span>}
        </div>
        <div className="font-semibold leading-tight" style={{ fontSize: d.title_sp, marginTop: 6 }}>{p.title}</div>
        {d.show_reason && <div style={{ fontSize: 12, color: c.muted, marginTop: 2 }}>{p.verified ? "Verified" : "Following"} · {p.kws.map((k) => "#" + k).join(" ")}</div>}
        {d.desc_lines > 0 && <div style={{ fontSize: d.body_sp, lineHeight: 1.4, marginTop: 8, display: "-webkit-box", WebkitLineClamp: d.desc_lines, WebkitBoxOrient: "vertical", overflow: "hidden" }}>{mark(p.desc, c.accent)}</div>}
        {d.show_char_count && <div style={{ fontSize: 11, color: c.muted, marginTop: 4 }}>{p.title.length + p.desc.length}/300</div>}
        {d.show_file && <div className="rounded-lg flex items-center gap-2" style={{ marginTop: 10, padding: "8px 10px", border: `1px solid ${c.muted}44`, fontSize: 12 }}>
          {d.show_type_tag && <span className="font-mono font-bold rounded" style={{ background: TYPE_COLOR[p.type], color: "#fff", fontSize: 10, padding: "1px 5px" }}>{p.type}</span>}
          <span className="truncate flex-1">{p.title.toLowerCase().replace(/ /g, "-")}.{p.type.toLowerCase()}</span>
          {d.show_file_size && <span style={{ color: c.muted }}>{["2.4 MB", "18 KB", "1.1 MB", "96 KB", "640 KB", "12 KB", "20 KB", "3.2 MB"][POSTS.indexOf(p)]}</span>}
        </div>}
        {(d.show_bookmark || d.show_loved || d.show_ask) && <div className="flex gap-2" style={{ marginTop: 10, fontSize: 12 }}>
          {d.show_bookmark && <span className="rounded-full" style={{ padding: "4px 10px", border: `1px solid ${c.muted}66` }}>Bookmark{d.show_counts ? ` ${p.saves}` : ""}</span>}
          {d.show_loved && <span className="rounded-full" style={{ padding: "4px 10px", border: `1px solid ${c.muted}66` }}>Loved{d.show_counts ? ` ${p.likes}` : ""}</span>}
          {d.show_ask && <span className="rounded-full" style={{ padding: "4px 10px", background: c.text, color: c.bg }}>Ask</span>}
        </div>}
      </>
    );
  };
  const endCard = <div style={{ textAlign: "center" }}><div className="font-semibold" style={{ fontSize: 16 }}>You're all caught up</div><div style={{ fontSize: 13, color: page.muted, marginTop: 4 }}>Pick more keywords or follow more people to see more documents.</div></div>;

  const frontPost = POSTS[Math.min(POSTS.length - 1, hud.front)];
  const lit = new Set(hud.front < POSTS.length ? frontPost.kws : []);
  const chips = () => {
    const left = KEYWORDS.slice(0, KEYWORDS.length / 2), right = KEYWORDS.slice(left.length), t = top(), h = H - DOCK - t;
    return [left, right].flatMap((list, side) => list.map((kw, idx) => {
      const step = 92 / list.length, isLeft = side === 0;
      const pct = isLeft ? 3 + idx * step + (idx % 2 ? step * 0.38 : 0) : 2 + idx * step + (idx % 2 ? 0 : step * 0.38);
      const x = 4 + (isLeft ? idx % 2 : (idx + 1) % 2) * 14, on = lit.has(kw);
      return <span key={kw} className="absolute font-mono pointer-events-none" style={{
        top: t + h * pct / 100, [isLeft ? "left" : "right"]: x, zIndex: hud.focused ? 100 : 600, fontSize: d.chip_sp, fontWeight: on ? 700 : 600,
        padding: "4px 8px", borderRadius: 6, border: `1px solid ${on ? "#005EA8" : page.line}`, background: on ? "#005EA8" : page.chip, color: on ? "#fff" : page.muted,
        filter: on ? undefined : `blur(${d.chip_blur10 / 10}px)`, opacity: (on ? 1 : d.chip_opacity / 100) * (hud.focused ? 0.55 : 1),
        transform: `scale(${on ? d.chip_lit_scale / 100 : 1})`, transition: "all .25s" }}>{kw}</span>;
    }));
  };

  return (
    <div>
      <div className="flex items-center justify-between gap-2 mb-2 text-xs">
        <button className={`btn btn-xs ${auto ? "btn-primary" : "btn-outline"}`} onClick={() => setAuto((a) => !a)}>{auto ? "❚❚ Auto play" : "▶ Auto play"}</button>
        <div className="join">
          <button className={`btn btn-xs join-item ${!phoneDark ? "btn-active" : ""}`} onClick={() => setPhoneDark(false)}>Light</button>
          <button className={`btn btn-xs join-item ${phoneDark ? "btn-active" : ""}`} onClick={() => setPhoneDark(true)}>Dark</button>
        </div>
      </div>
      <div className="mx-auto rounded-[30px] border-4 border-base-content/80 overflow-hidden relative shadow-lg" style={{ width: W * scale + 8, height: H * scale + 8 }}>
        <div ref={phoneEl} className="absolute left-0 top-0 select-none touch-none" aria-label="Live demo of Home"
          style={{ width: W, height: H, transform: `scale(${scale})`, transformOrigin: "0 0", background: page.bg, color: page.text, cursor: deckMode ? "grab" : undefined }}
          onPointerDown={onDown} onPointerMove={onMove} onPointerUp={onUp} onPointerCancel={onUp}>
          {/* status bar */}
          <div className="absolute left-0 right-0 top-0 z-[800] flex justify-between px-5 items-center" style={{ height: STATUS, fontSize: 12, background: page.bg }}><span>9:41</span><span>▮▮ ◔</span></div>
          {/* head */}
          <div ref={headEl} className="absolute left-0 right-0 z-[700] px-4 overflow-hidden" style={{ top: STATUS, height: headH - STATUS, background: page.bg }}>
            <div className="flex items-center justify-between" style={{ height: 44 }}>
              <span style={{ fontSize: 20 }}>#</span><span className="font-bold" style={{ fontSize: 22, fontFamily: "Georgia, serif" }}>dore.</span><span style={{ fontSize: 16 }}>◯ ◯</span>
            </div>
            {d.show_sources && <div className="flex gap-1.5 items-center" style={{ fontSize: 12, height: 26, marginTop: 4 }}>{["All", "Maplewood", "Riverside", "Market"].map((x, i) => <span key={x} className="rounded-full" style={{ padding: "3px 10px", border: `1px solid ${page.line}`, background: i === 0 ? page.text : undefined, color: i === 0 ? page.bg : undefined }}>{x}</span>)}</div>}
            {d.show_types && <div className="flex gap-1.5 items-center" style={{ fontSize: 12, height: 26, marginTop: 4 }}>{["All", "PDF", "Text", "DOCX"].map((x, i) => <span key={x} className="rounded-full" style={{ padding: "3px 10px", border: `1px solid ${page.line}`, background: i === 0 ? page.text : undefined, color: i === 0 ? page.bg : undefined }}>{x}</span>)}</div>}
          </div>

          {deckMode ? (
            <>
              {Array.from({ length: count }, (_, i) => {
                const p = POSTS[i];
                const c = p ? ink(p) : { bg: page.chip, text: page.text };
                return (
                  <div key={i} data-card={p ? p.id : "end"} ref={(el) => { if (el) cardEls.current.set(i, el); else cardEls.current.delete(i); }}
                    className="absolute left-0 top-0 overflow-hidden"
                    style={{ left: d.side_dp, right: d.side_dp, padding: d.card_pad_dp, minHeight: d.card_min_dp || undefined, borderRadius: d.corner_dp, background: c.bg, color: c.text,
                      border: `1px solid ${page.line}`, boxShadow: "0 6px 22px rgba(0,0,0,.14)", transformOrigin: "50% 100%", willChange: "transform" }}>
                    {p ? cardBody(p) : endCard}
                    <div data-dim className="absolute inset-0 pointer-events-none" style={{ background: "#000", opacity: 0 }} />
                  </div>
                );
              })}
              {d.keyword_chips && chips()}
              {(hud.pull > 4 || hud.note === "Refreshing…") && <Pill y={top() + hud.pull - 40} page={page} text={hud.note === "Refreshing…" ? "Refreshing…" : hud.pull >= d.pull_dp ? "Release to refresh" : "Pull to refresh"} />}
              {hud.focused && <Pill y={top() - 6} page={page} text={`Focused · Scroll to release${d.double_tap_source ? " · Double-tap for the source" : ""}`} />}
              {d.show_hud && <div className="absolute z-[650] font-mono" style={{ right: 14, bottom: DOCK + 4, fontSize: 11, color: page.muted }}>{String(Math.min(hud.front + 1, POSTS.length)).padStart(2, "0")}/{String(POSTS.length).padStart(2, "0")}</div>}
            </>
          ) : (
            <>
              <ListMode d={d} page={page} headH={headH} cardBody={cardBody} ink={ink} endCard={endCard} stopAuto={stopAuto}
                focused={hud.focused} onFocus={(id) => { s.current.focused = id; setHud((h) => ({ ...h, focused: id })); }}
                onTop={(i) => setHud((h) => (h.front === i ? h : { ...h, front: i }))}
                onHead={(shown) => { s.current.headF = shown ? 1 : 0; if (headEl.current) headEl.current.style.transform = shown ? "" : `translateY(${-(headH - STATUS)}px)`; }} />
              {d.keyword_chips && chips()}
              {d.show_hud && <div className="absolute z-[650] font-mono" style={{ right: 14, bottom: DOCK + 4, fontSize: 11, color: page.muted }}>{String(Math.min(hud.front + 1, POSTS.length)).padStart(2, "0")}/{String(POSTS.length).padStart(2, "0")}</div>}
            </>
          )}

          {hud.note && hud.note !== "Refreshing…" && <div className="absolute left-1/2 -translate-x-1/2 z-[900] rounded-full" style={{ bottom: DOCK + 30, padding: "8px 14px", fontSize: 12, background: page.text, color: page.bg }}>{hud.note}</div>}
          {/* dock */}
          <div className="absolute z-[800] rounded-full flex justify-around items-center" style={{ left: 72, right: 72, bottom: 24, height: 50, background: page.text, color: page.bg, fontSize: 12 }}>
            <span>My Space</span><span className="font-bold">Home</span><span>Community</span>
          </div>
        </div>
      </div>
      <p className="text-[11px] muted mt-2 text-center leading-snug">Live demo, phone size. Scroll or drag the cards{d.tap_focus ? ", tap to focus" : ""}{d.double_tap_source ? ", double tap for the source" : ""}{d.pull_refresh ? ", pull down at the top to refresh" : ""}.</p>
    </div>
  );
}

function Pill({ y, text, page }: { y: number; text: string; page: { text: string; bg: string } }) {
  return <div className="absolute left-1/2 -translate-x-1/2 z-[750] rounded-full whitespace-nowrap" style={{ top: y, padding: "6px 12px", fontSize: 11, background: page.text, color: page.bg }}>{text}</div>;
}

/** Plain list mode: a real scrolling list (with optional snapping) and the head hiding on scroll forward. */
function ListMode({ d, page, headH, cardBody, ink, endCard, onHead, stopAuto, onTop, focused, onFocus }: {
  d: Deck; page: { bg: string; line: string; chip: string; text: string }; headH: number; cardBody: (p: Post) => React.ReactNode; ink: (p: Post) => { bg: string; text: string };
  endCard: React.ReactNode; onHead: (shown: boolean) => void; stopAuto: () => void; onTop: (i: number) => void; focused: string | null; onFocus: (id: string | null) => void;
}) {
  const ref = useRef<HTMLDivElement>(null), lastY = useRef(0);
  return (
    <div ref={ref} className="absolute inset-0 overflow-y-auto" style={{ paddingTop: headH + 8, paddingBottom: DOCK + 40, paddingLeft: d.side_dp, paddingRight: d.side_dp, scrollSnapType: d.snap ? "y mandatory" : undefined, scrollbarWidth: "none" }}
      onScroll={(e) => {
        stopAuto(); if (focused) onFocus(null);
        const el = e.currentTarget, y = el.scrollTop; if (d.hide_head) onHead(y < 20 || y < lastY.current); lastY.current = y;
        // the card at the top of the list lights its keywords and sets "03/08"
        const kids = Array.from(el.querySelectorAll<HTMLElement>("[data-lcard]"));
        const i = kids.findIndex((k) => k.offsetTop + k.offsetHeight > y + headH + 8); onTop(Math.max(0, i));
      }}>
      {POSTS.map((p) => { const c = ink(p), others = focused != null && focused !== p.id; return (
        <div key={p.id} data-lcard onClick={() => { if (d.tap_focus) onFocus(focused === p.id ? null : p.id); }} style={{ minHeight: d.card_min_dp || undefined, opacity: others ? 0.16 : 1, filter: others ? "blur(5px) brightness(.35)" : undefined, transition: "opacity .2s, filter .2s", padding: d.card_pad_dp, borderRadius: d.corner_dp, background: c.bg, color: c.text, border: `1px solid ${page.line}`, marginBottom: d.gap_dp, scrollSnapAlign: d.snap ? "start" : undefined, scrollMarginTop: headH + 8 }}>{cardBody(p)}</div>); })}
      {d.show_end && <div style={{ padding: 20 }}>{endCard}</div>}
    </div>
  );
}
