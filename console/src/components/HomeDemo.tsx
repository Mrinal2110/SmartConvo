// A live, playable copy of the phone's Home (Bru's monochrome file feed, 18 Dec), driven by the App look settings.
// Same layout and rules as the app (HomeFeed.kt): the app's own colours and fonts, the top bar that hides after a
// short scroll down and slides back on a small scroll up, the reader's keywords at the edges lit by the posts on
// screen (or only the top one), plain keyword tags on the posts, "Loading more" before the end, and the app's dock.
// Real phone size (360 dp wide) scaled down, so every number in the Console means the same thing here.
import { useEffect, useMemo, useRef, useState } from "react";
import type { Home } from "../lib/types";
import { LOGO_PATHS, LOGO_VIEWBOX } from "./logoPaths";

type Post = {
  id: string; title: string; description: string; community_handle: string; community_name: string; verified: boolean;
  ext: string; category: string; size: string; pages: number | null; ago: string; keywords: string[]; saves: number; loved: number; pinned?: boolean;
};

const BASE: Omit<Post, "id">[] = [
  { title: "Term 2 exam timetable", description: "Dates and times for every exam, class by class, with what to bring on the day.", community_handle: "maplewood_school", community_name: "Maplewood Public School", verified: true, ext: "PDF", category: "notice", size: "1.2 MB", pages: 4, ago: "1h", keywords: ["exams", "students"], saves: 41, loved: 128, pinned: true },
  { title: "Water cut on Sunday", description: "No water supply from 6 am to 2 pm in wards 10 to 14 while the main pipe is repaired.", community_handle: "riverside_residents", community_name: "Riverside Residents", verified: false, ext: "TXT", category: "notice", size: "4 KB", pages: null, ago: "2h", keywords: ["water", "notices"], saves: 12, loved: 64 },
  { title: "School fees for 2027", description: "New fee table for every class, due dates and the late fee after the 10th of each month.", community_handle: "maplewood_school", community_name: "Maplewood Public School", verified: true, ext: "XLSX", category: "form", size: "220 KB", pages: 2, ago: "3h", keywords: ["budget", "parents"], saves: 98, loved: 210 },
  { title: "Market prices this week", description: "Rice, dal, onions and tomatoes at the town market, compared with last week.", community_handle: "town_market", community_name: "Town Market Board", verified: true, ext: "DOCX", category: "notes", size: "88 KB", pages: 3, ago: "5h", keywords: ["markets", "farming"], saves: 9, loved: 37 },
  { title: "Bus pass forms", description: "Student bus pass form with the documents you need and where to hand it in.", community_handle: "city_transport", community_name: "City Transport", verified: false, ext: "PDF", category: "form", size: "640 KB", pages: 2, ago: "8h", keywords: ["transport", "students"], saves: 15, loved: 22 },
  { title: "Monsoon sowing guide", description: "When to sow millets and rice this season, with seed rates per acre and irrigation tips.", community_handle: "kisan_notes", community_name: "Kisan Notes", verified: false, ext: "PPTX", category: "book", size: "3.4 MB", pages: 18, ago: "1d", keywords: ["farming", "monsoon"], saves: 30, loved: 51 },
  { title: "Scholarship list", description: "Names of students who got the merit scholarship and how the money is paid.", community_handle: "maplewood_school", community_name: "Maplewood Public School", verified: true, ext: "PDF", category: "notice", size: "310 KB", pages: 6, ago: "1d", keywords: ["scholarships", "results"], saves: 120, loved: 301 },
  { title: "Ward 12 meeting photo", description: "Notice board photo: residents meeting on Saturday at 5 pm about roads, water and the new park.", community_handle: "riverside_residents", community_name: "Riverside Residents", verified: false, ext: "JPEG", category: "notice", size: "1.8 MB", pages: null, ago: "2d", keywords: ["roads", "water"], saves: 7, loved: 45 },
];
const KEYWORDS = ["exams", "water", "farming", "budget", "students", "scholarships", "results", "markets", "transport", "notices", "monsoon", "roads"];
const TYPE_COLOR: Record<string, string> = { PDF: "#EF4444", DOCX: "#2563EB", DOC: "#2563EB", RTF: "#2563EB", XLSX: "#16A34A", XLS: "#16A34A", PPTX: "#EA580C", PPT: "#EA580C", JPEG: "#9333EA", PNG: "#9333EA" };
const LEFT = [7, 23, 38, 56, 71, 86, 94];
const RIGHT = [13, 30, 47, 62, 79, 91, 96];

// The app's palette (ui/Theme.kt): Bg, Card, Card2, Line, TextHi, Muted, Pill.
const PAL = {
  light: { bg: "#FAFAFA", card: "#FFFFFF", card2: "#F0F0F1", line: "#E0E0E2", text: "#0A0A0A", muted: "#6B7280", strong: "rgba(0,0,0,0.22)", glow: "0 0 10px rgba(0,0,0,.35), 0 0 22px rgba(0,0,0,.15)" },
  dark: { bg: "#000000", card: "#121212", card2: "#1A1A1A", line: "#262626", text: "#F5F5F5", muted: "#A1A1AA", strong: "rgba(255,255,255,0.22)", glow: "0 0 12px rgba(255,255,255,.85), 0 0 26px rgba(255,255,255,.4)" },
};
const SERIF = "var(--dore-font-serif, Nunito, sans-serif)";
const SANS = "var(--dore-font-sans, Carlito, Calibri, sans-serif)";
const MONO = "ui-monospace, monospace";

const W = 360, H = 760, STATUS = 24, BAR = 56;

const LED = ["#F43F5E", "#10B981", "#3B82F6"];

export function HomeDemo({ d, scale = 0.72 }: { d: Home; scale?: number }) {
  const [dark, setDark] = useState(true);
  const c = dark ? PAL.dark : PAL.light;
  const [count, setCount] = useState(10);
  const [loading, setLoading] = useState(false);
  const [hidden, setHidden] = useState(false);
  const [onScreen, setOnScreen] = useState<string[]>([]);
  const [filter, setFilter] = useState<string | null>(null);
  const [detail, setDetail] = useState<Post | null>(null);
  const [saved, setSaved] = useState<Set<string>>(new Set());
  const [loved, setLoved] = useState<Set<string>>(new Set());
  const [useful, setUseful] = useState<Set<string>>(new Set());
  const [reposted, setReposted] = useState<Set<string>>(new Set());
  const scroller = useRef<HTMLDivElement>(null);
  const last = useRef({ top: 0, up: 0 });

  const posts = useMemo(() => Array.from({ length: count }, (_, i) => ({ ...BASE[i % BASE.length], id: `p${i}`, ago: i < BASE.length ? BASE[i].ago : `${2 + Math.floor(i / 3)}d` })), [count]);
  const shown = filter ? posts.filter((p) => p.keywords.includes(filter)) : posts;
  const lit = useMemo(() => {
    const ids = d.lit_by === "top" ? onScreen.slice(0, 1) : onScreen;
    const set = new Set<string>();
    ids.forEach((id) => shown.find((p) => p.id === id)?.keywords.forEach((k) => KEYWORDS.includes(k) && set.add(k)));
    return set;
  }, [onScreen, shown, d.lit_by]);

  // LED colours (Bru 19 Dec, same as the phone): each lit post that carries the reader's hashtags gets its own colour,
  // at most three; a post keeps its colour while it stays on screen.
  const slots = useRef(new Map<string, number>());
  const ledOf = useMemo(() => {
    const out = new Map<string, string>();
    if (!d.led_colours) { slots.current.clear(); return out; }
    const carrying = onScreen.filter((id) => shown.find((p) => p.id === id)?.keywords.some((k) => KEYWORDS.includes(k)));
    const ids = (d.lit_by === "top" ? carrying.slice(0, 1) : carrying).slice(0, LED.length);
    for (const id of [...slots.current.keys()]) if (!ids.includes(id)) slots.current.delete(id);
    ids.forEach((id) => {
      if (slots.current.has(id)) return;
      const used = new Set(slots.current.values());
      const free = LED.findIndex((_, i) => !used.has(i));
      if (free >= 0) slots.current.set(id, free);
    });
    ids.forEach((id) => { const sl = slots.current.get(id); if (sl !== undefined) out.set(id, LED[sl]); });
    return out;
  }, [onScreen, shown, d.led_colours, d.lit_by]);
  const tagColours = useMemo(() => {
    const m = new Map<string, string[]>();
    onScreen.forEach((id) => {
      const col = ledOf.get(id); if (!col) return;
      shown.find((p) => p.id === id)?.keywords.forEach((k) => { if (KEYWORDS.includes(k)) m.set(k, [...(m.get(k) ?? []), col]); });
    });
    return m;
  }, [ledOf, onScreen, shown]);

  // Which posts are at least 35% on screen (below the top bar), top first.
  const measure = () => {
    const el = scroller.current; if (!el) return;
    const top = el.getBoundingClientRect().top + (hidden ? STATUS : STATUS + BAR) * scale, bottom = el.getBoundingClientRect().bottom;
    const ids: string[] = [];
    el.querySelectorAll<HTMLElement>("[data-post]").forEach((n) => {
      const r = n.getBoundingClientRect();
      const seen = Math.max(0, Math.min(r.bottom, bottom) - Math.max(r.top, top));
      if (r.height > 0 && seen >= r.height * 0.35) ids.push(n.dataset.post!);
    });
    setOnScreen(ids);
  };
  useEffect(measure, [count, filter, d, hidden]);

  const onScroll = () => {
    const el = scroller.current; if (!el) return;
    const st = el.scrollTop, dy = st - last.current.top;
    if (d.hide_head) {
      if (dy > 0) { last.current.up = 0; if (st > d.hide_after_dp) setHidden(true); }
      else if (dy < 0) { last.current.up -= dy; if (last.current.up > d.show_again_dp || st <= 20) setHidden(false); }
    } else setHidden(false);
    last.current.top = Math.max(0, st);
    measure();
    // The next page just before the end ("Loading more").
    if (!loading && !filter && el.scrollHeight - st - el.clientHeight < 400 && count < 60) {
      setLoading(true);
      setTimeout(() => { setCount((n) => n + 6); setLoading(false); }, 700);
    }
  };

  const toggle = (set: Set<string>, id: string) => { const n = new Set(set); if (n.has(id)) n.delete(id); else n.add(id); return n; };
  const icon = (path: string, on = false) => (
    <svg viewBox="0 0 24 24" width={18} height={18} fill={on ? "currentColor" : "none"} stroke="currentColor" strokeWidth={1.8} strokeLinecap="round" strokeLinejoin="round"><path d={path} /></svg>
  );
  const ease = "cubic-bezier(0.22, 1, 0.36, 1)";
  const headH = STATUS + (hidden ? 0 : BAR);

  return (
    <div>
      <div className="flex gap-2 justify-center mb-2 text-xs">
        <button className={`btn btn-xs ${dark ? "btn-primary" : ""}`} onClick={() => setDark(true)}>Dark</button>
        <button className={`btn btn-xs ${!dark ? "btn-primary" : ""}`} onClick={() => setDark(false)}>Light</button>
        <button className="btn btn-xs btn-ghost" onClick={() => { setCount(10); setFilter(null); scroller.current?.scrollTo({ top: 0 }); setHidden(false); }}>Reset</button>
      </div>
      <div style={{ width: W * scale, height: H * scale, margin: "0 auto", borderRadius: 34 * scale, overflow: "hidden", border: "6px solid #2a2a2a", boxSizing: "content-box", background: c.bg }}>
        <div style={{ width: W, height: H, transform: `scale(${scale})`, transformOrigin: "top left", position: "relative", background: c.bg, color: c.text, fontFamily: SANS, overflow: "hidden" }}>
          {/* Feed */}
          <div ref={scroller} onScroll={onScroll} style={{ position: "absolute", inset: 0, overflowY: "auto", scrollbarWidth: "none",
            padding: `${STATUS + BAR + 12}px ${d.side_dp}px ${110}px` }}>
            <div style={{ display: "flex", flexDirection: "column", gap: d.gap_dp }}>
              {shown.map((p) => {
                const inFocus = d.focus_border && onScreen.includes(p.id);
                const led = ledOf.get(p.id);
                return (
                  <div key={p.id} data-post={p.id} onClick={() => setDetail(p)} onDoubleClick={(e) => { e.preventDefault(); }}
                    style={{ background: c.card, border: led ? `2px solid ${led}` : `1px solid ${inFocus ? c.strong : c.line}`, boxShadow: led ? `0 0 14px -2px ${led}` : "none", borderRadius: d.corner_dp, padding: d.card_pad_dp, minHeight: d.card_min_dp,
                      display: "flex", flexDirection: "column", justifyContent: "space-between", cursor: "pointer", transition: "border-color .3s, box-shadow .3s" }}>
                    <div>
                      {(d.show_source || d.show_date || d.show_verified || d.show_pinned) && (
                        <div style={{ display: "flex", alignItems: "center", gap: 8 }}>
                          {d.show_source && <>
                            <span style={{ width: 24, height: 24, borderRadius: 99, background: c.card2, border: `1px solid ${c.line}`, display: "inline-flex", alignItems: "center", justifyContent: "center", fontFamily: SERIF, fontWeight: 700, fontSize: 11 }}>{p.community_name[0]}</span>
                            <span style={{ fontFamily: SERIF, fontWeight: 700, fontSize: 13, whiteSpace: "nowrap", overflow: "hidden", textOverflow: "ellipsis" }}>@{p.community_handle}</span>
                          </>}
                          {d.show_verified && p.verified && <span style={{ width: 15, height: 15, borderRadius: 99, background: c.text, color: c.card, display: "inline-flex", alignItems: "center", justifyContent: "center", flexShrink: 0 }}>
                            <svg viewBox="0 0 24 24" width={10} height={10} fill="none" stroke="currentColor" strokeWidth={3} strokeLinecap="round" strokeLinejoin="round"><path d="M5 12l5 5 9-10" /></svg></span>}
                          <span style={{ flex: 1 }} />
                          {d.show_pinned && p.pinned && <span style={{ fontFamily: SERIF, fontWeight: 700, fontSize: 12 }}>Pinned</span>}
                          {d.show_date && <span style={{ fontSize: 12, color: c.muted }}>{p.ago}</span>}
                        </div>
                      )}
                      {d.show_reason && <div style={{ fontSize: 11, color: c.muted, marginTop: 6 }}>Following</div>}
                      <div style={{ marginTop: 12, display: "flex", alignItems: "center", gap: 12, padding: d.panel_pad_dp, borderRadius: 14, background: c.card2, border: `1px solid ${c.line}` }}>
                        {d.show_type_tag && (
                          <div style={{ width: d.tile_dp, height: Math.round(d.tile_dp * 1.13), borderRadius: 10, background: TYPE_COLOR[p.ext] ?? "#64748B", color: "#fff", display: "flex", flexDirection: "column", alignItems: "center", justifyContent: "center", flexShrink: 0 }}>
                            <svg viewBox="0 0 24 24" width={15} height={15} fill="none" stroke="currentColor" strokeWidth={1.8}><path d="M7 21h10a2 2 0 002-2V9.4a1 1 0 00-.3-.7l-5.4-5.4a1 1 0 00-.7-.3H7a2 2 0 00-2 2v14a2 2 0 002 2z" /></svg>
                            <span style={{ fontFamily: MONO, fontSize: 9, fontWeight: 700, marginTop: 3 }}>{p.ext}</span>
                          </div>
                        )}
                        <div style={{ minWidth: 0, flex: 1 }}>
                          <div style={{ fontFamily: SERIF, fontWeight: 700, fontSize: d.title_sp, lineHeight: 1.25, display: "-webkit-box", WebkitLineClamp: 2, WebkitBoxOrient: "vertical", overflow: "hidden" }}>{p.title}</div>
                          {d.show_file_size && <div style={{ fontSize: 12, color: c.muted, marginTop: 2 }}>{[p.category, p.size, p.pages ? `${p.pages} pages` : null].filter(Boolean).join(" · ")}</div>}
                          {d.desc_lines > 0 && <div style={{ fontSize: d.body_sp, lineHeight: 1.35, color: c.muted, marginTop: 4, display: "-webkit-box", WebkitLineClamp: d.desc_lines, WebkitBoxOrient: "vertical", overflow: "hidden" }}>
                            {d.mark_keywords ? p.description.split(" ").map((w, i) => <span key={i} style={KEYWORDS.some((k) => w.toLowerCase().startsWith(k)) ? { fontWeight: 700, color: c.text } : undefined}>{w} </span>) : p.description}</div>}
                        </div>
                      </div>
                    </div>
                    <div style={{ marginTop: 12, display: "flex", alignItems: "center", gap: 8 }}>
                      <div style={{ flex: 1, display: "flex", flexWrap: "wrap", gap: 6, alignItems: "center" }}>
                        {d.show_card_keywords && p.keywords.map((k) => (
                          <span key={k} onClick={(e) => { e.stopPropagation(); setFilter(filter === k ? null : k); }}
                            style={{ height: 26, padding: "0 10px", borderRadius: 10, background: c.card2, border: `1px solid ${c.line}`, color: c.muted, fontSize: 12, fontWeight: 600, display: "inline-flex", alignItems: "center" }}>#{k}</span>
                        ))}
                        {d.show_char_count && <span style={{ fontSize: 11, color: c.muted }}>{p.title.length + p.description.length}/300</span>}
                      </div>
                      <div style={{ display: "flex", alignItems: "center", color: c.text }} onClick={(e) => e.stopPropagation()}>
                        {d.show_file && <span style={{ padding: 6, opacity: 0.75 }} title="Open the file">{icon("M6 9l6 6 6-6")}</span>}
                        {d.show_loved && <span style={{ padding: 6, opacity: loved.has(p.id) ? 1 : 0.75, display: "inline-flex", alignItems: "center", gap: 3 }} onClick={() => setLoved(toggle(loved, p.id))}>
                          {icon("M12 21L3 12C-2 5 7 0 12 7C17 0 26 5 21 12Z", loved.has(p.id))}{d.show_counts && <span style={{ fontSize: 10, color: c.muted }}>{p.loved + (loved.has(p.id) ? 1 : 0)}</span>}</span>}
                        {d.show_useful && <span title="Useful" style={{ padding: 6, opacity: useful.has(p.id) ? 1 : 0.75, display: "inline-flex", alignItems: "center", gap: 3 }} onClick={() => setUseful(toggle(useful, p.id))}>
                          {icon("M9 18h6M10 22h4M12 2a7 7 0 0 0-4 12.7V17h8v-2.3A7 7 0 0 0 12 2z", useful.has(p.id))}{d.show_counts && <span style={{ fontSize: 10, color: c.muted }}>{Math.round(p.loved / 3) + (useful.has(p.id) ? 1 : 0)}</span>}</span>}
                        {d.show_repost && <span title="Repost" style={{ padding: 6, opacity: reposted.has(p.id) ? 1 : 0.75, display: "inline-flex", alignItems: "center", gap: 3 }} onClick={() => setReposted(toggle(reposted, p.id))}>
                          {icon("M17 2l4 4-4 4M3 11v-1a4 4 0 0 1 4-4h14M7 22l-4-4 4-4M21 13v1a4 4 0 0 1-4 4H3")}{d.show_counts && <span style={{ fontSize: 10, color: c.muted }}>{Math.round(p.saves / 4) + (reposted.has(p.id) ? 1 : 0)}</span>}</span>}
                        {d.show_ask && <span style={{ padding: 6, opacity: 0.75 }} title="Ask">{icon("M3 4h18v13H9l-6 4Z")}</span>}
                        {d.show_bookmark && <span style={{ padding: 6, opacity: saved.has(p.id) ? 1 : 0.75, display: "inline-flex", alignItems: "center", gap: 3 }} onClick={() => setSaved(toggle(saved, p.id))}>
                          {icon("M5 3h14v18l-7-5-7 5Z", saved.has(p.id))}{d.show_counts && <span style={{ fontSize: 10, color: c.muted }}>{p.saves + (saved.has(p.id) ? 1 : 0)}</span>}</span>}
                      </div>
                    </div>
                  </div>
                );
              })}
              {filter && shown.length === 0 && <div onClick={() => setFilter(null)} style={{ textAlign: "center", padding: 24, borderRadius: 16, border: `1px solid ${c.line}`, background: c.card, color: c.muted }}>
                <div style={{ fontFamily: SERIF, fontWeight: 700 }}>No files match "{filter}" yet.</div><div style={{ fontSize: 12 }}>Tap here or ✕ above to show all documents.</div></div>}
              {(loading || (!filter && count < 60)) ? (
                <div style={{ textAlign: "center", padding: "22px 0", color: c.muted, fontSize: 12 }}>
                  <div style={{ width: 16, height: 16, margin: "0 auto 8px", border: `2px solid ${c.muted}`, borderTopColor: "transparent", borderRadius: 99, animation: "spin 1s linear infinite" }} />
                  Loading more documents…
                </div>
              ) : d.show_end && <div style={{ textAlign: "center", padding: "24px 22px", color: c.muted }}>
                <div style={{ fontFamily: SERIF, fontWeight: 700, fontSize: 15 }}>You're all caught up</div>
                <div style={{ fontSize: 12, marginTop: 4 }}>Pick more keywords or follow more people to see more documents.</div></div>}
            </div>
          </div>

          {/* Edge keywords: the only thing that lights up */}
          {d.keyword_chips && KEYWORDS.slice(0, 14).map((k, i) => {
            const left = i % 2 === 0, n = Math.floor(i / 2), on = lit.has(k);
            const cs = tagColours.get(k) ?? [], fill = cs[0] ?? c.text, onFill = cs.length ? "#fff" : c.bg;
            const pct = (left ? LEFT : RIGHT)[n % 7] / 100;
            const nudge = ((left ? n : n + 1) % 3) * 3 + 4;
            const top = headH + (H - headH - 100) * pct;
            const dot = <span style={{ width: 5, height: 5, borderRadius: 99, background: on ? onFill : c.muted, boxShadow: on ? (dark ? "0 0 8px #fff" : "0 0 8px #000") : "none", flexShrink: 0 }} />;
            const second = on && cs[1] ? <span style={{ width: 6, height: 6, borderRadius: 99, background: cs[1], border: "1px solid #fff", margin: "0 3px", flexShrink: 0 }} /> : null;
            const word = (!d.edge_dots || on) && <span style={{ padding: "0 4px" }}>{k.toUpperCase()}</span>;
            return (
              <div key={k} onClick={() => setFilter(filter === k ? null : k)} style={{
                position: "absolute", top, [left ? "left" : "right"]: nudge, transform: `translateY(-50%) scale(${on ? d.chip_lit_scale / 100 : 1})`,
                display: "flex", alignItems: "center", padding: d.edge_dots && !on ? "6px 4px" : "4px 8px", zIndex: 3, cursor: "pointer",
                borderRadius: d.edge_dots && !on ? 99 : left ? "0 10px 10px 0" : "10px 0 0 10px",
                background: on ? fill : c.card, color: on ? onFill : c.muted, border: `1px solid ${on ? fill : c.line}`,
                opacity: on ? 1 : d.chip_opacity / 100, boxShadow: on ? (cs.length ? `0 0 12px ${fill}` : c.glow) : "none", fontFamily: MONO, fontSize: d.chip_sp, fontWeight: 600, letterSpacing: ".04em",
                transition: `all .24s ${ease}`,
              }}>{left ? <>{dot}{word}{second}</> : <>{second}{word}{dot}</>}</div>
            );
          })}

          {/* Filter banner */}
          {filter && <div onClick={() => setFilter(null)} style={{ position: "absolute", top: headH + 8, left: "50%", transform: "translateX(-50%)", zIndex: 5, background: c.text, color: c.bg,
            padding: "5px 12px", borderRadius: 99, fontFamily: SERIF, fontWeight: 700, fontSize: 13, cursor: "pointer" }}>#{filter} ✕</div>}

          {/* Top bar: + keywords, dore., chat, bell. Hides and slides back. */}
          <div style={{ position: "absolute", top: 0, left: 0, right: 0, zIndex: 6, background: c.bg }}>
            <div style={{ height: STATUS, display: "flex", justifyContent: "space-between", alignItems: "center", padding: "0 18px", fontSize: 11, fontFamily: MONO }}><span>9:41</span><span>▴ ◼</span></div>
            <div style={{ height: hidden ? 0 : BAR, overflow: "hidden", transition: `height .32s ${ease}, opacity .24s ease`, opacity: hidden ? 0.3 : 1, borderBottom: hidden ? "none" : `1px solid ${c.line}` }}>
              <div style={{ height: BAR, display: "grid", gridTemplateColumns: "1fr auto 1fr", alignItems: "center", padding: "0 12px" }}>
                <span style={{ width: 44, height: 44, borderRadius: 99, background: c.card, display: "inline-flex", alignItems: "center", justifyContent: "center" }}>{icon("M5 9h15M4 15h15M10 3 8 21M16 3l-2 18")}</span>
                <svg viewBox={LOGO_VIEWBOX} height={24} style={{ color: c.text }}>{LOGO_PATHS.map((dd, i) => <path key={i} d={dd} fill="currentColor" />)}</svg>
                <span style={{ display: "flex", justifyContent: "flex-end", gap: 8 }}>
                  <span style={{ width: 44, height: 44, borderRadius: 99, background: c.card, display: "inline-flex", alignItems: "center", justifyContent: "center" }}>{icon("M3 4h18v13H9l-6 4Z")}</span>
                  <span style={{ width: 44, height: 44, borderRadius: 99, background: c.card, display: "inline-flex", alignItems: "center", justifyContent: "center" }}>{icon("M6 16V11a6 6 0 0112 0v5l2 2H4Z M10 21h4")}</span>
                </span>
              </div>
            </div>
          </div>

          {/* The app's dock: My Space, Home (icon only), Community */}
          <div style={{ position: "absolute", left: 72, right: 72, bottom: 14, height: 50, borderRadius: 99, background: c.card, border: `1px solid ${c.line}`, padding: 5, display: "flex", zIndex: 6,
            boxShadow: "0 8px 24px rgba(0,0,0,.14)" }}>
            {["M3 8L12 3L21 8L12 13ZM3 12L12 17L21 12M3 16L12 21L21 16", "M3 10v4M7.5 6v12M12 2v20M16.5 7v10M21 10v4", "M5 8a4 4 0 1 0 8 0a4 4 0 1 0 -8 0M2 20q1 -6 7 -6t7 6M16 5q6 3 0 7M18 15q4 1 4 5"].map((path, i) => (
              <span key={i} style={{ flex: i === 1 ? 2 : 1, height: 40, borderRadius: 99, background: i === 1 ? c.text : "transparent", color: i === 1 ? c.bg : c.muted, display: "flex", alignItems: "center", justifyContent: "center" }}>
                <svg viewBox="0 0 24 24" width={20} height={20} fill="none" stroke="currentColor" strokeWidth={1.7} strokeLinecap="round" strokeLinejoin="round"><path d={path} /></svg>
              </span>
            ))}
          </div>

          {/* Detail sheet */}
          {detail && <div onClick={() => setDetail(null)} style={{ position: "absolute", inset: 0, zIndex: 8, background: "rgba(0,0,0,.55)", display: "flex", alignItems: "flex-end" }}>
            <div onClick={(e) => e.stopPropagation()} style={{ width: "100%", background: c.card, borderRadius: "28px 28px 0 0", padding: "14px 20px 28px" }}>
              <div style={{ width: 40, height: 4, borderRadius: 99, background: c.muted, opacity: .4, margin: "0 auto 14px" }} />
              <span style={{ background: TYPE_COLOR[detail.ext] ?? "#64748B", color: "#fff", fontFamily: MONO, fontSize: 10, fontWeight: 700, padding: "2px 6px", borderRadius: 4 }}>{detail.ext}</span>
              <span style={{ fontSize: 12, color: c.muted, marginLeft: 8 }}>{detail.community_name}{detail.verified ? " · Verified" : ""}</span>
              <div style={{ fontFamily: SERIF, fontWeight: 700, fontSize: 20, marginTop: 12 }}>{detail.title}</div>
              <div style={{ fontSize: 13, color: c.muted, marginTop: 4 }}>@{detail.community_handle} · {detail.size}{detail.pages ? ` · ${detail.pages} pages` : ""} · {detail.ago}</div>
              <div style={{ marginTop: 14, padding: 14, borderRadius: 14, background: c.card2, border: `1px solid ${c.line}` }}>
                <div style={{ fontFamily: SERIF, fontWeight: 700, fontSize: 12, color: c.muted }}>Description</div>
                <div style={{ fontSize: 15, lineHeight: 1.4, marginTop: 4 }}>{detail.description}</div>
              </div>
              <div style={{ display: "grid", gridTemplateColumns: "1fr 1fr", gap: 10, marginTop: 16 }}>
                {["Open file", saved.has(detail.id) ? "Bookmarked" : "Bookmark", "Ask or comment", loved.has(detail.id) ? "Liked" : "Like", detail.community_name].map((label, i) => (
                  <span key={i} onClick={() => { if (i === 1) setSaved(toggle(saved, detail.id)); if (i === 3) setLoved(toggle(loved, detail.id)); }} style={{ height: 44, borderRadius: 12, display: "flex", alignItems: "center", justifyContent: "center",
                    fontFamily: SERIF, fontWeight: 700, fontSize: 14, background: i === 0 ? c.text : c.card2, color: i === 0 ? c.bg : c.text, border: `1px solid ${i === 0 ? c.text : c.line}`, overflow: "hidden", whiteSpace: "nowrap" }}>{label}</span>
                ))}
              </div>
            </div>
          </div>}
        </div>
      </div>
      <style>{"@keyframes spin { to { transform: rotate(360deg) } }"}</style>
      <p className="text-[11px] muted text-center mt-1">Scroll, tap a post, tap a keyword. Same layout and rules as the phone.</p>
    </div>
  );
}
