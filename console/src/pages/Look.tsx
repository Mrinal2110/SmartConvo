// App look: how the apps' Home deck feels, the same for every user (Bru: design knobs are admin-only).
import { useQuery } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { Card, ErrorBox, Loading, PageHeader } from "../components/ui";
import { get } from "../lib/api";
import type { Deck, Settings as S } from "../lib/types";
import { useSave } from "./Settings";
import { HomeDemo } from "../components/HomeDemo";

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

const FEELS: Record<string, Partial<Deck>> = {
  Calm: { follow_pct: 20, speed_pct: 80, fling_pct: 80 },
  Normal: { follow_pct: 30, speed_pct: 100, fling_pct: 120 },
  Quick: { follow_pct: 100, speed_pct: 140, fling_pct: 200 },
};

const PRESETS: Record<string, Partial<Deck>> = {
  Tilt: { lean: "back", tilt10: 32, max_tilt: 16, back_shrink10: 35, away_dp: 280, away_tilt10: 55, depth: 90 },
  Flat: { lean: "back", tilt10: 0, max_tilt: 0, back_shrink10: 25, away_dp: 300, away_tilt10: 0, depth: 60 },
  Steep: { lean: "back", tilt10: 70, max_tilt: 28, back_shrink10: 50, away_dp: 250, away_tilt10: 120, depth: 140 },
  "Full width": { tilt10: 32, max_tilt: 16, back_shrink10: 0, away_dp: 280, away_tilt10: 55, depth: 0, lean: "forward" },
};

type HexKey = `${"light" | "dark"}_${"bg" | "text" | "muted" | "accent"}_hex`;
type Num = "shrink_pct" | "fade_pct" | "lag_pct" | "snap_ms" | "page_size" | "corner_dp" | "gap_dp" | "pages" | "desc_lines"
  | "behind" | "tilt10" | "max_tilt" | "away_tilt10" | "away_dp" | "depth" | "back_shrink10" | "dim_pct" | "speed_pct" | "fling_pct" | "follow_pct"
  | "front_height_pct" | "strip_dp" | "side_dp" | "top_gap_dp" | "card_pad_dp" | "title_sp" | "body_sp" | "away_fade_pct" | "away_grow10" | "chip_sp" | "chip_blur10" | "chip_opacity" | "chip_lit_scale" | "pull_dp" | "preload" | "zoom_pct" | "camera" | "card_min_dp";
type Flag = "snap" | "hide_head" | "pull_refresh" | "double_tap_source" | "show_sources" | "show_types" | "show_reason"
  | "mark_keywords" | "show_source" | "show_date" | "show_verified" | "show_pinned" | "show_file" | "show_file_size" | "show_type_tag" | "show_bookmark" | "show_loved" | "show_ask" | "show_end" | "keyword_chips" | "tap_focus" | "show_counts" | "show_hud" | "show_char_count";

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
      <div className="grid lg:grid-cols-[1fr_290px] gap-6">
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
          {slider("zoom_pct", "Zoom", "The whole stack's size, front card included. Over 100 = bigger cards.", "%")}
          <div>
            <span className="text-sm font-medium">Cards behind lean</span>
            <div className="join mt-1 block">
              {(["back", "forward"] as const).map((v) => <button key={v} className={`btn btn-sm join-item ${d.lean === v ? "btn-primary" : ""}`} disabled={!s.editable}
                onClick={() => setD({ ...d, lean: v })}>{v === "back" ? "Back (top away)" : "Forward (top toward you)"}</button>)}
            </div>
            <p className="text-xs muted mt-1">Which way the cards waiting behind tilt. How far comes from "Tilt per card" and "Most tilt".</p>
          </div>
          {slider("camera", "3D strength", "How close the eye is to the cards. Lower = stronger 3D (more tilt and depth you can see).")}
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
          {toggle("snap", "Settle on one card (plain list)", "Plain list only: a fling stops on a card. The 3D deck always rests on one card, so no card is left half-way.")}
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
          {toggle("show_source", "Who posted it", "The community's name at the top of the card.")}
          {toggle("show_verified", "Verified tick", "The tick after a verified community's name.")}
          {toggle("show_date", "Date", "\"2h\" or \"3d\" at the top right.")}
          {toggle("show_pinned", "Pinned label", "\"Pinned\" on posts the community pinned.")}
          {toggle("show_file", "File box", "The box with the file's type, name and size. Off = tap the card to reach the file.")}
          {d.show_file && toggle("show_file_size", "File size", "\"2.4 MB\" in the file box.")}
          {d.show_file && toggle("show_type_tag", "File type tag", "The coloured PDF / DOCX / Text tag in the file box.")}
          {slider("card_min_dp", "Least card height", "Every card is at least this tall (0 = as tall as its content). Makes cards the same size.", " dp")}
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
      <div className="lg:sticky lg:top-4 self-start"><LiveDemo d={d} live={s.deck} dirty={dirty} /></div>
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

/** The live demo with a switch between the edits on this page and what phones have now. */
function LiveDemo({ d, live, dirty }: { d: Deck; live: Deck; dirty: boolean }) {
  const [showLive, setShowLive] = useState(false);
  return (
    <div>
      <div className="join w-full mb-2">
        <button className={`btn btn-sm join-item flex-1 ${!showLive ? "btn-primary" : ""}`} onClick={() => setShowLive(false)}>Your changes{dirty ? " •" : ""}</button>
        <button className={`btn btn-sm join-item flex-1 ${showLive ? "btn-primary" : ""}`} onClick={() => setShowLive(true)}>On phones now</button>
      </div>
      <HomeDemo d={showLive ? live : d} />
      {dirty && !showLive && <p className="text-[11px] text-warning text-center mt-1">Not saved yet: phones still show "On phones now".</p>}
    </div>
  );
}
