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

/** A still of Home halfway through a swipe: the top card leaving, the next ones under it. Follows every setting it can show. */
function DeckPreview({ d }: { d: Deck }) {
  const t = 0.5;
  const titles = ["Term 2 exam timetable", "Water cut on Sunday", "Market prices this week"];
  const desc = "Dates and times for every class, with what to bring. Exams start on Monday in the main hall.";
  return (
    <div className="mx-auto w-[230px] h-[440px] rounded-[28px] border border-base-300 bg-base-200 overflow-hidden relative" aria-label="Preview of Home">
      <div className="absolute top-0 left-0 right-0 bg-base-200 z-10 px-3 pt-2 pb-1">
        <div className="flex items-center justify-between text-sm font-semibold"><span>#</span><span>dore.</span><span className="text-xs">◌ ◌</span></div>
        {d.show_sources && <div className="flex gap-1 mt-1">{["Maplewood", "Riverside"].map((x) => <span key={x} className="badge badge-xs badge-outline">{x}</span>)}</div>}
        {d.show_types && <div className="flex gap-1 mt-1">{["All", "PDF", "Text"].map((x) => <span key={x} className="badge badge-xs badge-outline">{x}</span>)}</div>}
      </div>
      <div className="px-3 pb-8" style={{ paddingTop: 36 + (d.show_sources ? 20 : 0) + (d.show_types ? 20 : 0) }}>
        {titles.map((title, i) => {
          const top = i === 0;
          // Halfway through a swipe: the top card has moved up by (1 - stack) of the scroll, the next one slides over it.
          const style = top ? {
            transform: `translateY(${-50 * (1 - d.lag_pct / 100)}px) scale(${1 - (d.shrink_pct / 100) * t})`,
            transformOrigin: "top center", opacity: 1 - (d.fade_pct / 100) * t,
          } : { position: "relative" as const, zIndex: i, marginTop: i === 1 ? -50 * (d.lag_pct / 100) : 0,
            boxShadow: i === 1 && d.lag_pct > 0 ? "0 -6px 16px rgba(0,0,0,.12)" : undefined };
          return (
            <div key={title} className="bg-base-100 border border-base-300 p-3 transition-all duration-300"
              style={{ borderRadius: d.corner_dp, marginBottom: d.gap_dp, ...style }}>
              <div className="text-[10px] muted">Maplewood Public School</div>
              <div className="text-sm font-semibold leading-tight mt-1">{title}</div>
              {d.show_reason && <div className="text-[10px] muted">@maplewood · Following</div>}
              {d.desc_lines > 0 && <div className="text-[11px] mt-1 overflow-hidden"
                style={{ display: "-webkit-box", WebkitLineClamp: Math.min(d.desc_lines, 3), WebkitBoxOrient: "vertical" }}>
                {d.mark_keywords ? <>Dates and times for every <mark className="bg-transparent underline font-semibold">exam</mark> class, with what to bring. Exams start on Monday in the main hall.</> : desc}
              </div>}
              {(d.show_bookmark || d.show_loved || d.show_ask) && <div className="flex gap-1 mt-2">
                {d.show_bookmark && <span className="badge badge-xs">Bookmark</span>}
                {d.show_loved && <span className="badge badge-xs">Loved</span>}
                {d.show_ask && <span className="badge badge-xs">Ask</span>}
              </div>}
            </div>
          );
        })}
      </div>
      <div className="absolute bottom-0 left-0 right-0 py-2 bg-base-200 text-center text-[10px] muted z-10">{d.snap ? "Settles on one card" : "Free scroll"} · {d.page_size * d.pages} posts at open</div>
    </div>
  );
}

type Num = "shrink_pct" | "fade_pct" | "lag_pct" | "snap_ms" | "page_size" | "corner_dp" | "gap_dp" | "pages" | "desc_lines";
type Flag = "snap" | "hide_head" | "pull_refresh" | "double_tap_source" | "show_sources" | "show_types" | "show_reason"
  | "mark_keywords" | "show_bookmark" | "show_loved" | "show_ask" | "show_end";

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
        {group("Scrolling", <>
          {toggle("snap", "Settle on one card", "A fling stops on a card (feels like auto-moving). Off = free scrolling.")}
          {slider("snap_ms", "Settle time", "Only when settling is on. 0 uses the phone's own fling.", " ms")}
          {slider("shrink_pct", "Shrink as it leaves", "How much the top card shrinks while it scrolls away.", "%")}
          {slider("fade_pct", "Fade as it leaves", "How much the top card fades while it scrolls away.", "%")}
          {slider("lag_pct", "Stack (pin the leaving card)", "100% = the card stays pinned at the top and the next one slides over it. 0% = plain list.", "%")}
          {toggle("hide_head", "Hide the top bar while scrolling", "It slides away going down and comes back going up.")}
          {toggle("pull_refresh", "Pull down to refresh", "Off = pulling at the top does nothing.")}
        </>)}
        {group("Cards", <>
          {slider("corner_dp", "Card corners", "Corner radius of each card.", " dp")}
          {slider("gap_dp", "Space between cards", "Gap between one card and the next.", " dp")}
          {slider("desc_lines", "Description lines", "Lines of description before it cuts off. 0 hides it.")}
          {toggle("show_reason", "Why it's here", "The \"@handle · Following / Mentions #word\" line.")}
          {toggle("mark_keywords", "Mark the reader's keywords", "Their keywords stand out in the card text.")}
          {toggle("double_tap_source", "Double tap opens the community", "Off = double tap does the same as one tap.")}
          {toggle("show_bookmark", "Bookmark button", "Save a post for later.")}
          {toggle("show_loved", "Loved button", "With the count of loves.")}
          {toggle("show_ask", "Ask button", "Ask the document a question.")}
        </>)}
        {group("Top and bottom of Home", <>
          {toggle("show_sources", "Who-posted row", "Chips under the top bar to show one community's posts.")}
          {toggle("show_types", "File-type row", "Chips for PDF, Word, Text and so on, with the count.")}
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
