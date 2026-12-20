// App look: how Home looks in the apps, the same for every user (Bru: design knobs are admin-only).
// Home = Bru's monochrome file feed (18 Dec), which replaced the 3D deck. Colours and fonts are the app's own.
import { useQuery } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { Card, ErrorBox, Loading, PageHeader } from "../components/ui";
import { get } from "../lib/api";
import type { Home, Settings as S } from "../lib/types";
import { useSave } from "./Settings";
import { HomeDemo } from "../components/HomeDemo";

export function Look({ toast }: { toast: (m: string) => void }) {
  const q = useQuery({ queryKey: ["settings"], queryFn: () => get<S>("/settings") });
  return (
    <>
      <PageHeader title="App look" sub="How Home looks in the apps. Every user gets the same. Phones pick up a change the next time the app opens." />
      {q.isLoading && <Loading />}
      {q.error && <ErrorBox error={q.error} />}
      {q.data && <HomeLook s={q.data} toast={toast} />}
    </>
  );
}

type Num = "page_size" | "pages" | "preload" | "pull_dp" | "hide_after_dp" | "show_again_dp" | "chip_sp" | "chip_opacity" | "chip_lit_scale"
  | "side_dp" | "gap_dp" | "card_pad_dp" | "corner_dp" | "title_sp" | "body_sp" | "desc_lines" | "card_min_dp" | "panel_pad_dp" | "tile_dp"
  | "fx_particles" | "fx_speed";
type Flag = "pull_refresh" | "hide_head" | "keyword_chips" | "edge_dots" | "focus_border" | "show_source" | "show_date" | "show_verified"
  | "show_pinned" | "show_type_tag" | "show_file_size" | "show_card_keywords" | "show_reason" | "mark_keywords" | "show_file"
  | "show_bookmark" | "show_loved" | "show_ask" | "show_counts" | "show_char_count" | "show_end" | "double_tap_source" | "led_colours"
  | "show_useful" | "show_repost" | "fx_on";

const SIZES: Record<string, Partial<Home>> = {
  Compact: { card_min_dp: 0, card_pad_dp: 12, title_sp: 15, body_sp: 12, desc_lines: 1, gap_dp: 10 },
  Standard: { card_min_dp: 210, card_pad_dp: 18, title_sp: 17, body_sp: 13, desc_lines: 2, gap_dp: 14 },
  Tall: { card_min_dp: 300, card_pad_dp: 22, title_sp: 20, body_sp: 15, desc_lines: 4, gap_dp: 18 },
};

/** Every Home setting, with a live phone demo beside it (Your changes vs On phones now). */
export function HomeLook({ s, toast }: { s: S; toast: (m: string) => void }) {
  const save = useSave(toast);
  const [d, setD] = useState(s.home);
  useEffect(() => setD(s.home), [s.home]);
  const dirty = JSON.stringify(d) !== JSON.stringify(s.home);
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
    <Card title="Home">
      <div className="grid lg:grid-cols-[1fr_290px] gap-6">
      <div>
        <section className="mb-6">
          <h3 className="text-xs uppercase tracking-wider muted mb-3">Post size</h3>
          <div className="flex flex-wrap items-center gap-2 mb-4">
            <span className="text-xs muted">Preset:</span>
            {Object.entries(SIZES).map(([name, p]) => <button key={name} className="btn btn-xs btn-outline" disabled={!s.editable}
              onClick={() => setD({ ...d, ...p })}>{name}</button>)}
          </div>
          <div className="grid md:grid-cols-2 gap-5">
            {slider("card_min_dp", "Least post height", "Every post is at least this tall (0 = as tall as its content).", " dp")}
            {slider("title_sp", "Title size", "The post's title (the app's heading font).", " sp")}
            {slider("body_sp", "Description size", "The description under the title.", " sp")}
            {slider("desc_lines", "Description lines", "Lines before it cuts off. 0 hides it.")}
            <div>
              <span className="text-sm font-medium">Post container</span>
              <div className="join mt-1 block">
                {(["lines", "boxes"] as const).map((v) => <button key={v} className={`btn btn-sm join-item ${d.post_box === v ? "btn-primary" : ""}`} disabled={!s.editable}
                  onClick={() => setD({ ...d, post_box: v })}>{v === "lines" ? "Full width, lines" : "Boxes"}</button>)}
              </div>
              <p className="text-xs muted mt-1">Full width = no box, a thin line between posts (gap and corners don't apply). Needs app 0.9.91 or later.</p>
            </div>
            {slider("card_pad_dp", "Padding", "Space inside a post.", " dp")}
            {slider("gap_dp", "Gap between posts", "Space from one post to the next.", " dp")}
            {slider("corner_dp", "Corners", "Corner roundness of each post (the app's cards use 22).", " dp")}
            <label className="block">
              <span className="text-sm font-medium flex justify-between">Post width<span className="tabular-nums muted">{48 - d.side_dp}</span></span>
              <input type="range" className="range range-xs w-full mt-2 block" min={0} max={48} value={48 - d.side_dp} disabled={!s.editable} aria-label="Post width"
                onChange={(e) => setD({ ...d, side_dp: 48 - Number(e.target.value) })} />
              <span className="text-xs muted block mt-1">Wider posts leave less room at the sides for the edge hashtags (max = full width).</span>
            </label>
            {slider("panel_pad_dp", "File panel space", "Space inside the box with the file, its title and details.", " dp")}
            {slider("tile_dp", "File icon size", "Width of the coloured file-type icon in that box.", " dp")}
          </div>
        </section>
        {group("What a post shows", <>
          {toggle("show_source", "Who posted", "The letter and @handle at the top.")}
          {toggle("show_verified", "Verified tick", "The tick after a verified community.")}
          {toggle("show_date", "Time", "\"2h\" or \"3d\" at the top right.")}
          {toggle("show_pinned", "Pinned label", "\"Pinned\" on posts the community pinned.")}
          {toggle("show_type_tag", "File type tile", "The coloured PDF / DOCX / XLSX tile in the file box.")}
          {toggle("show_file_size", "Size line", "\"notice · 1.2 MB · 4 pages\" under the title.")}
          {toggle("show_card_keywords", "Hashtags on the post", "Off by default: the hashtags are in the sheet that opens when you tap a post.")}
          {toggle("show_reason", "Why it's here", "\"Following\" or \"Mentions #water\".")}
          {toggle("mark_keywords", "Bold keywords in the text", "The reader's keywords in bold in the description.")}
          {toggle("show_char_count", "Characters used", "\"120/300\" next to the tags.")}
          {toggle("focus_border", "Stronger border on screen", "Posts on screen get a slightly stronger border.")}
        </>)}
        {group("Post buttons", <>
          <p className="text-xs muted">Round 1 (20 Dec): the bulb (Useful) and Repost replace the heart; Bookmark is an icon at the right. The sheet that opens on a tap has them too, with Ask and the files.</p>
          {toggle("show_useful", "Useful (bulb)", "The bulb and how many found it useful.")}
          {toggle("show_repost", "Repost", "Repost and how many reposted it.")}
          {toggle("show_counts", "Counts on buttons", "The numbers next to the bulb and Repost.")}
          {toggle("show_loved", "Old heart (Like)", "Off since round 1. Only for apps older than this build.")}
          {toggle("show_file", "Open file on the post too", "The download arrow.")}
          {toggle("show_ask", "Ask on the post too", "Ask dore or comment.")}
          {toggle("show_bookmark", "Bookmark icon", "Save it for later (Profile > Saved).")}
          {toggle("double_tap_source", "Double tap opens who posted", "One tap always opens the file sheet.")}
        </>)}
        {group("Bulb and Repost animations", <>
          {toggle("fx_on", "Animations", "Off: the icons change with no embers, ratchet or rings.")}
          {slider("fx_particles", "Embers", "How many embers rise from the bulb.")}
          {slider("fx_speed", "Speed", "100 = as designed; 200 = twice as fast.", "%")}
          <div>
            <span className="text-sm font-medium">Colour</span>
            <div className="join mt-1 block">
              {(["ink", "colour"] as const).map((v) => <button key={v} className={`btn btn-sm join-item ${d.fx_tint === v ? "btn-primary" : ""}`} disabled={!s.editable}
                onClick={() => setD({ ...d, fx_tint: v })}>{v === "ink" ? "Text colour (monochrome)" : "Own colour"}</button>)}
            </div>
            {d.fx_tint === "colour" && <input type="color" className="mt-2 h-8 w-16" value={d.fx_hex} disabled={!s.editable} aria-label="Ember colour"
              onChange={(e) => setD({ ...d, fx_hex: e.target.value.toUpperCase() })} />}
            <p className="text-xs muted mt-1">Embers, the bulb's flare and Repost's rings.</p>
          </div>
        </>)}
        {group("Keywords at the edges", <>
          {toggle("keyword_chips", "Edge hashtags", "The reader's hashtags at the left and right edges. The only thing on Home that lights up.")}
          {toggle("led_colours", "LED colours", "On: each lit post gets its own colour (red, green, blue; at most 3). Its border and its edge hashtags light in that colour. Off: the plain system theme.")}
          <div>
            <span className="text-sm font-medium">Light up for</span>
            <div className="join mt-1 block">
              {(["visible", "top"] as const).map((v) => <button key={v} className={`btn btn-sm join-item ${d.lit_by === v ? "btn-primary" : ""}`} disabled={!s.editable}
                onClick={() => setD({ ...d, lit_by: v })}>{v === "visible" ? "Every post on screen" : "Only the top post"}</button>)}
            </div>
            <p className="text-xs muted mt-1">Which posts light their keywords (Bru: try both).</p>
          </div>
          {toggle("edge_dots", "Dots instead of words", "Unlit keywords become small dots; lit ones show their word.")}
          {slider("chip_sp", "Edge keyword size", "Text size of the edge keywords.", " sp")}
          {slider("chip_opacity", "Unlit visibility", "How visible an edge keyword is when it isn't lit.", "%")}
          {slider("chip_lit_scale", "Lit size", "How much a lit keyword grows.", "%")}
        </>)}
        {group("Scrolling and the top bar", <>
          {toggle("hide_head", "Hide the top bar while scrolling", "It slides away going down and slides back going up.")}
          {slider("hide_after_dp", "Hide after", "How far down Home scrolls before the top bar hides.", " dp")}
          {slider("show_again_dp", "Show again after", "How far up a scroll brings it back.", " dp")}
          {toggle("pull_refresh", "Pull down to refresh", "Off = pulling at the top does nothing.")}
          {slider("pull_dp", "Pull distance", "How far to pull before Home refreshes.", " dp")}
          {toggle("show_end", "\"You're all caught up\"", "The line after the last post.")}
        </>)}
        {group("Loading", <>
          {slider("page_size", "Posts per load", "How many posts Home asks for at a time.")}
          {slider("pages", "Loads when Home opens", "Home opens with this many loads, so it starts full.")}
          {slider("preload", "Load ahead", "Posts before the end when the next load starts (\"Loading more\").")}
        </>)}
        <p className="text-xs muted">Every user gets these. Phones pick up changes the next time the app opens (build 108 and later).</p>
      </div>
      <div className="lg:sticky lg:top-4 self-start"><LiveDemo d={d} live={s.home} dirty={dirty} /></div>
      </div>
      {save.error && <div className="mt-3"><ErrorBox error={save.error} /></div>}
      {s.editable && (
        <div className="flex justify-end gap-2 mt-4">
          <button className="btn btn-ghost btn-sm" disabled={!dirty} onClick={() => setD(s.home)}>Undo changes</button>
          <button className="btn btn-primary btn-sm" disabled={!dirty || save.isPending} onClick={() => save.mutate({ home: d })}>Save</button>
        </div>
      )}
    </Card>
  );
}

/** The live demo with a switch between the edits on this page and what phones have now. */
function LiveDemo({ d, live, dirty }: { d: Home; live: Home; dirty: boolean }) {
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
