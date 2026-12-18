// App look: how the apps' Home deck feels, the same for every user (Bru: design knobs are admin-only).
import { useQuery } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { Card, ErrorBox, Loading, PageHeader } from "../components/ui";
import { get } from "../lib/api";
import type { Deck, Settings as S } from "../lib/types";
import { useSave } from "./Settings";

export function Look({ toast }: { toast: (m: string) => void }) {
  const q = useQuery({ queryKey: ["settings"], queryFn: () => get<S>("/settings") });
  return (
    <>
      <PageHeader title="App look" sub="How Home feels in the apps. Every user gets the same. Phones pick up a change the next time the app opens." />
      {q.isLoading && <Loading />}
      {q.error && <ErrorBox error={q.error} />}
      {q.data && <DeckFeel s={q.data} toast={toast} />}
    </>
  );
}

/** A still of Home, using the same maths as the phone (3D deck or list), with the reader's keywords at the sides. */
function DeckPreview({ d }: { d: Deck }) {
  const titles = ["Term 2 exam timetable", "Water cut on Sunday", "Market prices this week", "Library opens late", "Ward 12 meeting", "Bus pass forms"];
  const kws = ["exam", "water", "fees", "bus", "library", "ward"];
  const lit = new Set(["exam", "fees"]);
  const head = 34 + (d.show_sources ? 20 : 0) + (d.show_types ? 20 : 0);
  const W = 230, H = 460, TOP = head + 10, vpH = H - 40, cardH = 118, idx = 0.35;
  // Alternate cards are "verified" so the dark-card rule shows in the preview.
  const verifiedTitle = (t: string) => titles.indexOf(t) % 2 === 0;
  const ink = (t: string) => {
    const v = verifiedTitle(t);
    const dark = d.dark_for === "all" || (d.dark_for === "verified" && v) || (d.dark_for === "unverified" && !v);
    const w = dark ? "dark" : "light";
    return { bg: d[`${w}_bg_hex`], text: d[`${w}_text_hex`], muted: d[`${w}_muted_hex`], accent: d[`${w}_accent_hex`] };
  };
  const card = (title: string, style: React.CSSProperties) => (
    <div key={title} className="absolute left-[18px] right-[18px] p-3 border overflow-hidden"
      style={{ borderRadius: d.corner_dp, background: ink(title).bg, color: ink(title).text, borderColor: "rgba(0,0,0,.1)", height: d.style === "deck" ? cardH : undefined, ...style }}>
      <div className="text-[10px]" style={{ color: ink(title).muted }}>{verifiedTitle(title) ? "Maplewood Public School ✓" : "Riverside Parents"}</div>
      <div className="text-sm font-semibold leading-tight mt-1">{title}</div>
      {d.show_reason && <div className="text-[10px]" style={{ color: ink(title).muted }}>@maplewood · Following</div>}
      {d.desc_lines > 0 && <div className="text-[11px] mt-1 overflow-hidden" style={{ display: "-webkit-box", WebkitLineClamp: Math.min(d.desc_lines, 2), WebkitBoxOrient: "vertical" }}>
        Dates and times for every {d.mark_keywords ? <b style={{ color: ink(title).accent }}>exam</b> : "exam"} class, with what to bring.</div>}
      {(d.show_bookmark || d.show_loved || d.show_ask) && <div className="flex gap-1 mt-1">
        {d.show_bookmark && <span className="badge badge-xs">Bookmark</span>}{d.show_loved && <span className="badge badge-xs">Loved</span>}{d.show_ask && <span className="badge badge-xs">Ask</span>}</div>}
    </div>
  );
  let cards: React.ReactNode;
  if (d.style === "deck") {
    const behind = d.behind, bigH = Math.min(cardH, (vpH - TOP) * 0.6), strip = Math.max(14, (vpH - TOP - bigH - 8) / behind);
    cards = titles.slice(0, behind + 2).map((t, i) => {
      const rel = i - idx;
      let y: number, rx: number, sc: number, a: number, dim = 1;
      if (rel >= 0) {
        sc = Math.max(0.8, 1 - rel * d.back_shrink10 / 1000) * 900 / (900 + rel * d.depth);
        const bottom = TOP + bigH + rel * strip;
        y = rel < 1 ? TOP + rel * (bottom - cardH - TOP) : bottom - cardH; y = Math.max(y, TOP + rel * 4);
        rx = Math.max(-d.max_tilt, -rel * d.tilt10 / 10);
        a = rel > behind ? Math.max(0, 1 - (rel - behind) * 1.2) : 1;
        dim = 1 - Math.min(d.dim_pct / 100 / 3, rel * 0.035);
      } else { const k = -rel; y = TOP - k * d.away_dp * 0.45; rx = k * d.away_tilt10 / 10; sc = 1 + k * 0.04; a = Math.max(0, 1 - k * 1.1); }
      return card(t, { top: 0, transform: `translateY(${y}px) rotateX(${rx}deg) scale(${sc})`, transformOrigin: "center bottom", opacity: a,
        filter: dim < 1 ? `brightness(${dim})` : undefined, zIndex: 100 - i, boxShadow: "0 4px 14px rgba(0,0,0,.12)" });
    });
  } else {
    cards = <div className="absolute left-0 right-0" style={{ top: TOP }}>{titles.slice(0, 3).map((t) =>
      <div key={t} className="relative h-[118px]" style={{ marginBottom: d.gap_dp }}>{card(t, { top: 0 })}</div>)}</div>;
  }
  const left = kws.slice(0, 3), right = kws.slice(3);
  const chip = (k: string, i: number, side: "l" | "r", n: number) => {
    const step = 92 / n, pct = side === "l" ? 3 + i * step + (i % 2 ? step * .38 : 0) : 2 + i * step + (i % 2 ? 0 : step * .38);
    const x = 2 + ((side === "l" ? i : i + 1) % 2) * 8, on = lit.has(k);
    return <span key={k} className="absolute font-mono text-[8px] px-1.5 py-0.5 rounded border" style={{
      top: TOP + (vpH - TOP) * pct / 100, [side === "l" ? "left" : "right"]: x, zIndex: 150,
      background: on ? "#005EA8" : "var(--color-base-100)", color: on ? "#fff" : undefined, borderColor: on ? "#005EA8" : "rgba(0,0,0,.12)",
      filter: on ? undefined : "blur(1px)", opacity: on ? 1 : .65, fontWeight: on ? 700 : 600 }}>{k}</span>;
  };
  return (
    <div className="mx-auto rounded-[28px] border border-base-300 bg-base-200 overflow-hidden relative" style={{ width: W, height: H, perspective: 900 }} aria-label="Preview of Home">
      <div className="absolute top-0 left-0 right-0 bg-base-200 z-[200] px-3 pt-2 pb-1">
        <div className="flex items-center justify-between text-sm font-semibold"><span>#</span><span>dore.</span><span className="text-xs">◌ ◌</span></div>
        {d.show_sources && <div className="flex gap-1 mt-1">{["Maplewood", "Riverside"].map((x) => <span key={x} className="badge badge-xs badge-outline">{x}</span>)}</div>}
        {d.show_types && <div className="flex gap-1 mt-1">{["All", "PDF", "Text"].map((x) => <span key={x} className="badge badge-xs badge-outline">{x}</span>)}</div>}
      </div>
      {cards}
      {d.keyword_chips && <>{left.map((k, i) => chip(k, i, "l", left.length))}{right.map((k, i) => chip(k, i, "r", right.length))}</>}
      <div className="absolute bottom-0 left-0 right-0 py-2 bg-base-200 text-center text-[10px] muted z-[200]">
        {d.style === "deck" ? "3D deck" : "List"} · {d.snap ? "settles on a card" : "free"} · {d.page_size * d.pages} posts at open</div>
    </div>
  );
}

const FEELS: Record<string, Partial<Deck>> = {
  Calm: { follow_pct: 20, speed_pct: 80, fling_pct: 80 },
  Normal: { follow_pct: 30, speed_pct: 100, fling_pct: 120 },
  Quick: { follow_pct: 100, speed_pct: 140, fling_pct: 200 },
};

const PRESETS: Record<string, Partial<Deck>> = {
  Tilt: { tilt10: 32, max_tilt: 16, back_shrink10: 35, away_dp: 280, away_tilt10: 55, depth: 90 },
  Flat: { tilt10: 0, max_tilt: 0, back_shrink10: 25, away_dp: 300, away_tilt10: 0, depth: 60 },
  Steep: { tilt10: 70, max_tilt: 28, back_shrink10: 50, away_dp: 250, away_tilt10: 120, depth: 140 },
};

type HexKey = `${"light" | "dark"}_${"bg" | "text" | "muted" | "accent"}_hex`;
type Num = "shrink_pct" | "fade_pct" | "lag_pct" | "snap_ms" | "page_size" | "corner_dp" | "gap_dp" | "pages" | "desc_lines"
  | "behind" | "tilt10" | "max_tilt" | "away_tilt10" | "away_dp" | "depth" | "back_shrink10" | "dim_pct" | "speed_pct" | "fling_pct" | "follow_pct"
  | "front_height_pct" | "strip_dp" | "side_dp" | "top_gap_dp" | "card_pad_dp" | "title_sp" | "body_sp" | "away_fade_pct" | "away_grow10" | "chip_sp" | "chip_blur10" | "chip_opacity" | "chip_lit_scale" | "pull_dp" | "preload";
type Flag = "snap" | "hide_head" | "pull_refresh" | "double_tap_source" | "show_sources" | "show_types" | "show_reason"
  | "mark_keywords" | "show_bookmark" | "show_loved" | "show_ask" | "show_end" | "keyword_chips" | "tap_focus" | "show_counts" | "show_hud" | "show_char_count";

/** Home deck feel (Bru: design knobs are admin-only; every user gets the same screen). Phones pick it up on their next start. */
export function DeckFeel({ s, toast }: { s: S; toast: (m: string) => void }) {
  const save = useSave(toast);
  const [d, setD] = useState(s.deck);
  useEffect(() => setD(s.deck), [s.deck]);
  const dirty = JSON.stringify(d) !== JSON.stringify(s.deck);
  const slider = (key: Num, label: string, help: string, unit = "") => (
    <label className="block" key={key}>
      <span className="text-sm font-medium flex justify-between">{label}<span className="tabular-nums muted">{d[key]}{unit}</span></span>
      <input type="range" className="range range-xs w-full mt-2 block" min={s.bounds[key]?.[0] ?? 0} max={s.bounds[key]?.[1] ?? 100}
        value={d[key]} disabled={!s.editable} aria-label={label} onChange={(e) => setD({ ...d, [key]: Number(e.target.value) })} />
      <span className="text-xs muted block mt-1">{help}</span>
    </label>
  );
  const toggle = (key: Flag, label: string, help: string) => (
    <label className="flex items-start gap-3" key={key}>
      <input type="checkbox" className="toggle toggle-sm mt-0.5" checked={d[key]} disabled={!s.editable} aria-label={label}
        onChange={(e) => setD({ ...d, [key]: e.target.checked })} />
      <span className="text-sm"><span className="font-medium">{label}</span><span className="text-xs muted block">{help}</span></span>
    </label>
  );
  const group = (title: string, children: React.ReactNode) => (
    <section className="mb-6">
      <h3 className="text-xs uppercase tracking-wider muted mb-3">{title}</h3>
      <div className="grid md:grid-cols-2 gap-5">{children}</div>
    </section>
  );
  return (
    <Card title="Home deck feel">
      <div className="grid lg:grid-cols-[1fr_250px] gap-6">
      <div>
        <section className="mb-6">
          <h3 className="text-xs uppercase tracking-wider muted mb-3">Home style</h3>
          <div className="flex flex-wrap items-center gap-3">
            <div className="join">
              {(["deck", "list"] as const).map((v) => <button key={v} className={`btn btn-sm join-item ${d.style === v ? "btn-primary" : ""}`} disabled={!s.editable}
                onClick={() => setD({ ...d, style: v })}>{v === "deck" ? "3D deck" : "Plain list"}</button>)}
            </div>
            {d.style === "deck" && <span className="text-xs muted">Angle preset:</span>}
            {d.style === "deck" && Object.entries(PRESETS).map(([name, p]) => <button key={name} className="btn btn-xs btn-outline" disabled={!s.editable}
              onClick={() => setD({ ...d, ...p })}>{name}</button>)}
          </div>
          <p className="text-xs muted mt-2">3D deck: the front card sits on top and the next ones wait behind it, tilted and darker, like the prototype. Plain list: cards one after another.</p>
        </section>
        <section className="mb-6">
          <h3 className="text-xs uppercase tracking-wider muted mb-3">Card colours</h3>
          <div className="grid md:grid-cols-2 gap-5">
            {(["light", "dark"] as const).map((which) => (
              <div key={which} className="rounded-xl border border-base-300 p-3"
                style={{ background: d[`${which}_bg_hex`], color: d[`${which}_text_hex`] }}>
                <div className="text-sm font-semibold mb-2">{which === "light" ? "Light card (communities)" : "Dark card (people)"}</div>
                {(["bg", "text", "muted", "accent"] as const).map((part) => {
                  const key = `${which}_${part}_hex` as HexKey;
                  return (
                    <label key={key} className="flex items-center gap-2 text-xs py-0.5">
                      <input type="color" value={d[key]} disabled={!s.editable} aria-label={`${which} card ${part}`}
                        onChange={(e) => setD({ ...d, [key]: e.target.value.toUpperCase() })} className="w-7 h-6 rounded border-0 bg-transparent" />
                      <span className="w-16">{{ bg: "Background", text: "Text", muted: "Soft text", accent: "Accent" }[part]}</span>
                      <code className="opacity-70">{d[key]}</code>
                    </label>
                  );
                })}
              </div>
            ))}
          </div>
          <label className="flex items-center gap-3 mt-3 text-sm">
            <span className="font-medium">Dark card for</span>
            <select className="select select-sm select-bordered" value={d.dark_for} disabled={!s.editable}
              onChange={(e) => setD({ ...d, dark_for: e.target.value as Deck["dark_for"] })}>
              <option value="people">A person's own posts (none in the cloud yet)</option>
              <option value="verified">Verified communities</option>
              <option value="unverified">Communities that aren't verified</option>
              <option value="all">Every post</option>
              <option value="none">No post</option>
            </select>
          </label>
          <p className="text-xs muted mt-1">Both cards look the same in the phone's light and dark mode. To try the dark card now, pick "Verified communities".</p>
        </section>
        {group("Keywords on Home", <>
          {toggle("keyword_chips", "Keywords at the sides", "The reader's keywords float at both edges; the ones the front card mentions light up.")}
          {toggle("mark_keywords", "Mark keywords in cards", "Their keywords stand out in the card text.")}
        </>)}
        {d.style === "deck" && group("3D deck", <>
          {slider("behind", "Cards behind", "How many cards wait behind the front one.")}
          {slider("tilt10", "Tilt per card", "How far each card behind leans back, in tenths of a degree.")}
          {slider("max_tilt", "Most tilt", "The furthest back card never leans more than this.", "°")}
          {slider("depth", "Depth", "How far back each card sits. Bigger looks further away.")}
          {slider("back_shrink10", "Shrink per card", "How much smaller each card behind is, in tenths of a percent.")}
          {slider("dim_pct", "Darken behind", "How dark the furthest card gets (dark mode; light mode a third of it).", "%")}
          {slider("away_dp", "Fly-away distance", "How far the front card travels up as it leaves.", " dp")}
          {slider("away_tilt10", "Fly-away tilt", "How much the leaving card tips as it goes, in tenths of a degree.")}
          <div className="md:col-span-2 flex items-center gap-2"><span className="text-xs muted">Feel preset:</span>
            {Object.entries(FEELS).map(([name, p]) => <button key={name} className="btn btn-xs btn-outline" disabled={!s.editable}
              onClick={() => setD({ ...d, ...p })}>{name}</button>)}</div>
          {slider("follow_pct", "Back cards follow", "100% = the cards behind move at once. Lower = they trail calmly behind the front card.", "%")}
          {toggle("tap_focus", "Tap to focus", "Tap brings a card forward and holds it; scrolling releases it. Off = tap opens the post.")}
          {slider("speed_pct", "Finger speed", "100% = one card per about 170 dp of drag.", "%")}
          {slider("fling_pct", "Flick strength", "How far a quick flick carries the deck.", "%")}
        </>)}
        {d.style === "deck" && group("Deck sizes", <>
          {slider("front_height_pct", "Front card height", "Most of the space the front card may take.", "%")}
          {slider("strip_dp", "Back card strip", "Least of each back card that shows below the front one.", " dp")}
          {slider("side_dp", "Side margin", "Space at the left and right of the cards.", " dp")}
          {slider("top_gap_dp", "Gap under the top bar", "Space between the top bar and the front card.", " dp")}
          {slider("away_fade_pct", "Fly-away fade", "How fast a leaving card fades.", "%")}
          {slider("away_grow10", "Fly-away grow", "How much a leaving card grows, tenths of a percent per card.")}
          {slider("preload", "Load ahead", "Cards before the end when the next page loads.")}
        </>)}
        {group("Card text", <>
          {slider("card_pad_dp", "Card padding", "Space inside a card.", " dp")}
          {slider("title_sp", "Title size", "Post title text size.", " sp")}
          {slider("body_sp", "Description size", "Description text size.", " sp")}
        </>)}
        {d.keyword_chips && group("Keyword chips", <>
          {slider("chip_sp", "Keyword chip size", "Text size of the keyword chips.", " sp")}
          {slider("chip_blur10", "Chip blur", "Blur on chips that aren't lit, tenths of a dp.")}
          {slider("chip_opacity", "Chip visibility", "How visible chips that aren't lit are.", "%")}
          {slider("chip_lit_scale", "Lit chip size", "How much a lit chip grows.", "%")}
        </>)}
        {group("Scrolling", <>
          {toggle("snap", "Settle on one card", "A fling stops on a card (feels like auto-moving). Off = free scrolling.")}
          {slider("snap_ms", "Settle time", "Only when settling is on. 0 uses the phone's own fling.", " ms")}
          {d.style === "list" && slider("shrink_pct", "Shrink as it leaves", "How much the top card shrinks while it scrolls away.", "%")}
          {d.style === "list" && slider("fade_pct", "Fade as it leaves", "How much the top card fades while it scrolls away.", "%")}
          {d.style === "list" && slider("lag_pct", "Stack (pin the leaving card)", "100% = the card stays pinned at the top and the next one slides over it. 0% = plain list.", "%")}
          {toggle("hide_head", "Hide the top bar while scrolling", "It slides away going down and comes back going up.")}
          {toggle("pull_refresh", "Pull down to refresh", "Off = pulling at the top does nothing.")}
          {slider("pull_dp", "Pull distance", "How far to pull down before Home refreshes.", " dp")}

        </>)}
        {group("Cards", <>
          {slider("corner_dp", "Card corners", "Corner radius of each card.", " dp")}
          {d.style === "list" && slider("gap_dp", "Space between cards", "Gap between one card and the next.", " dp")}
          {slider("desc_lines", "Description lines", "Lines of description before it cuts off. 0 hides it.")}
          {toggle("show_reason", "Why it's here", "The \"@handle · Following / Mentions #word\" line.")}
          {toggle("double_tap_source", "Double tap opens the community", "Off = double tap does the same as one tap.")}
          {toggle("show_bookmark", "Bookmark button", "Save a post for later.")}
          {toggle("show_loved", "Loved button", "With the count of loves.")}
          {toggle("show_ask", "Ask button", "Ask the document a question.")}
          {toggle("show_counts", "Counts on buttons", "How many bookmarked and loved it.")}
          {toggle("show_char_count", "Characters used", "\"120/300\" at the bottom right of each card.")}
        </>)}
        {group("Top and bottom of Home", <>
          {toggle("show_sources", "Who-posted row", "Chips under the top bar to show one community's posts.")}
          {toggle("show_types", "File-type row", "Chips for PDF, Word, Text and so on, with coloured dots.")}
          {toggle("show_hud", "Position counter", "\"03/25\" at the end of the file-type row.")}
          {toggle("show_end", "\"You're all caught up\" line", "Plain text after the last card.")}
        </>)}
        {group("Loading", <>
          {slider("page_size", "Posts per load", "How many posts Home asks for at a time.")}
          {slider("pages", "Loads when Home opens", "Home opens with this many loads, so it starts full.")}
        </>)}
        <p className="text-xs muted">Every user gets these. Phones pick up changes the next time the app starts (build 103 and later).</p>
      </div>
      <div className="lg:sticky lg:top-4 self-start"><DeckPreview d={d} /></div>
      </div>
      {save.error && <div className="mt-3"><ErrorBox error={save.error} /></div>}
      {s.editable && (
        <div className="flex justify-end gap-2 mt-4">
          <button className="btn btn-ghost btn-sm" disabled={!dirty} onClick={() => setD(s.deck)}>Undo changes</button>
          <button className="btn btn-primary btn-sm" disabled={!dirty || save.isPending} onClick={() => save.mutate({ deck: d })}>Save</button>
        </div>
      )}
    </Card>
  );
}
