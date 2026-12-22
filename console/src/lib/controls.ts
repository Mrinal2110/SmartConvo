// Every app setting the panel can change: what it is called, what it does, and whether it is a fine setting (folded
// away). Allowed ranges are not written here: they come from the server with the settings ("bounds").
import type { Settings } from "./types";

export type Value = number | boolean | string;
export type Control = {
  key: string; name: string; help: string; fine?: boolean; unit?: string;
  kind: "number" | "switch" | "choice" | "text" | "color"; options?: Record<string, string>; max?: number;
};
type Extra = { unit?: string; fine?: true };
const n = (key: string, name: string, help = "", x: Extra = {}): Control => ({ key, name, help, kind: "number", ...x });
const t = (key: string, name: string, help = "", x: Extra = {}): Control => ({ key, name, help, kind: "switch", ...x });
const c = (key: string, name: string, help: string, options: Record<string, string>, x: Extra = {}): Control => ({ key, name, help, kind: "choice", options, ...x });
const fine = { fine: true } as const;
const sp = { unit: " sp" }, dp = { unit: " dp", fine: true } as const, ms = { unit: " ms", fine: true } as const;

export const GROUPS: { name: string; sub: string; controls: Control[] }[] = [
  { name: "Posts", sub: "How a post reads on Home.", controls: [
    n("home.headline_sp", "Headline size", "The short bold line that opens a post.", sp),
    n("home.body_sp", "Text size", "Smaller text in a post.", sp),
    t("home.show_source", "Who posted", "The name on the left."),
    t("home.show_date", "Time", "“2 hours ago” on the right."),
    t("home.show_verified", "Verified tick", "The tick after a verified community."),
    t("home.show_file_size", "File line", "Type and pages under a file’s name."),
    t("home.file_dots", "Dotted line", "Between a post and its files."),
    t("home.show_pinned", "Pinned label", "On posts a community pinned.", fine),
    t("home.show_type_tag", "File type tile", "The PDF, Word or Excel tile.", fine),
    t("home.show_reason", "Why it’s here", "“Following” above a post.", fine),
    t("home.mark_keywords", "Bold keywords", "The reader’s keywords in bold.", fine),
    t("home.focus_border", "Stronger edge", "On the posts on screen.", fine),
    n("home.desc_lines", "Headline lines", "Lines before a headline is cut, at least 4. 0 shows the post’s name instead.", fine),
    n("home.card_pad_dp", "Space inside", "Around a post’s content.", dp),
    n("home.gap_dp", "Space between", "From one post to the next.", dp),
    n("home.side_dp", "Side space", "Room for hashtags at the edges.", dp),
    n("home.corner_dp", "Corners", "How round a post is.", dp),
    n("home.card_min_dp", "Least height", "0 is as tall as the content.", dp),
    n("home.panel_pad_dp", "File space", "Space inside the file block.", dp),
    n("home.tile_dp", "File icon", "Width of the file type icon.", dp),
    c("home.post_box", "Shape", "Full width with lines, or boxes.", { lines: "Lines", boxes: "Boxes" }, fine),
  ] },
  { name: "Buttons", sub: "What sits under a post, and how it moves when tapped.", controls: [
    t("home.show_useful", "Bulb", "Marks a file as useful."),
    t("home.show_repost", "Repost", "Counts up and ranks the post a little higher."),
    t("home.show_bookmark", "Bookmark", "Saves one file to My Space."),
    t("home.show_counts", "Counts", "Numbers beside the bulb and Repost."),
    t("home.fx_on", "Tap animation", "The bulb’s glow and embers, and Repost’s turn."),
    c("home.fx_tint", "Glow color", "Black and white, or a color of its own.", { ink: "Text color", colour: "Own color" }),
    { key: "home.fx_hex", name: "Own color", help: "Used when Glow color is set to its own.", kind: "color", fine: true },
    n("home.fx_particles", "Embers", "How many rise from the bulb.", fine),
    n("home.fx_speed", "Speed", "100 is as designed.", { unit: "%", fine: true }),
  ] },
  { name: "Hashtags", sub: "The reader’s hashtags at both edges of Home.", controls: [
    t("home.keyword_chips", "Edge hashtags", "Show them at the edges."),
    c("home.lit_by", "Light up for", "Which posts light their hashtags.", { visible: "All on screen", top: "Top post" }),
    t("home.led_colours", "Light colors", "Each lit post gets a color. Off keeps it black and white."),
    n("home.chip_sp", "Text size", "Edge hashtag size.", sp),
    t("home.edge_dots", "Dots", "Unlit hashtags become small dots.", fine),
    n("home.chip_opacity", "Unlit strength", "How visible an unlit one is.", { unit: "%", fine: true }),
    n("home.chip_lit_scale", "Lit size", "How much a lit one grows.", { unit: "%", fine: true }),
  ] },
  { name: "Home", sub: "Loading, pulling down and the top bar.", controls: [
    t("home.pull_refresh", "Pull for new", "Pull the page down to get new posts."),
    t("home.hide_head", "Hide top bar", "It leaves on the way down and comes back on the way up."),
    n("home.page_size", "Posts per load", "How many arrive at a time."),
    t("home.show_end", "End line", "“You’re all caught up” after the last post."),
    n("home.pages", "First loads", "Loads when Home opens.", fine),
    n("home.preload", "Load ahead", "Posts before the end when more are fetched.", fine),
    n("home.pull_dp", "Pull distance", "How far to pull.", dp),
    n("home.hide_after_dp", "Hide after", "Scroll before the bar leaves.", dp),
    n("home.show_again_dp", "Show after", "Scroll up before it returns.", dp),
  ] },
  { name: "Files", sub: "What a file’s details show.", controls: [
    t("files.expand_in_space", "Open in place", "A My Space row grows into its details."),
    t("files.show_opened", "People opened", "How many people opened it."),
    t("files.show_keywords", "Keywords", "Words found in the file."),
    t("files.show_top_word", "Top word", "The word used most."),
    t("files.show_picture_text", "Words in pictures", "Text read inside pictures."),
  ] },
  { name: "Chat", sub: "Asking a file.", controls: [
    n("chat.text_sp", "Text size", "Messages in a chat.", sp),
    t("chat.spotlight", "Spotlight", "Lights the line that answers. On until the person turns it off."),
    t("chat.source_line", "Source line", "“Page 2, line 4” under an answer."),
    t("motion.type_on", "Typed answers", "Answers appear letter by letter."),
    n("motion.type_lps", "Typing speed", "Letters a second.", fine),
    n("motion.type_max_ms", "Longest typing", "Long answers speed up to fit.", ms),
  ] },
  { name: "Motion", sub: "How things move outside Home.", controls: [
    n("motion.delete_hold_ms", "Hold to delete", "How long Delete must be held.", { unit: " ms" }),
    n("motion.details_ms", "Details open", "How long a row takes to grow.", { unit: " ms" }),
    t("motion.space_lines", "Row lines", "Thin lines between My Space files."),
    n("motion.row_delay_ms", "Row drop", "Gap between rows dropping in on first open.", ms),
    n("motion.tag_drift_s", "Hashtag drift", "Found hashtags drifting during an upload.", { unit: " s", fine: true }),
  ] },
  { name: "Limits", sub: "What one account can do, and when reports act by themselves.", controls: [
    n("access.preview_posts", "Free posts", "Posts people can look at before they give their details."),
    n("moderation.communities_total", "Communities each", "How many one account can make in all."),
    n("moderation.auto_hide_reports", "Hide after", "Different people who must report something before it is hidden for you to check.", { unit: " reports" }),
    n("moderation.new_account_days", "New account", "Accounts younger than this get the lower daily limits.", { unit: " days" }),
    n("moderation.strict_after_strikes", "Strikes", "Upheld reports before an account drops to the lower limits."),
  ] },
  { name: "AI button", sub: "The ink button at the bottom left. Admins and the people you choose see it.", controls: [
    t("ink_button.enabled", "Show button", "Off hides it from everyone, admins too."),
    c("ink_button.style", "Style", "How it opens.", { ink: "Ink", drops: "Drops", circle: "Circle" }),
    t("ink_button.lite_on_low_end", "Lighter on slow phones", "They always get the plain circle."),
    { key: "ink_button.label", name: "Label", help: "Up to 4 letters.", kind: "text", max: 4 },
    t("ink_button.scramble_on", "Scramble text", "“Coming soon” settles out of random letters.", fine),
    c("ink_button.easing", "Feel", "How the opening speeds up and slows down.",
      { "0.16,1,0.3,1": "Quick start", "0.05,0.7,0.1,1": "Stronger", "0.2,0,0,1": "Android", "0.33,0,0.67,1": "Even" }, fine),
    n("ink_button.open_ms", "Open", "Time to open.", ms),
    n("ink_button.close_ms", "Close", "Time to close.", ms),
    n("ink_button.lobes", "Waves", "Around the edge.", fine),
    n("ink_button.amp_dp", "Wave height", "", dp),
    n("ink_button.rough_dp", "Roughness", "", dp),
    n("ink_button.swirl_x10", "Swirl", "In tenths.", fine),
    n("ink_button.points", "Edge points", "", fine),
    n("ink_button.size_dp", "Size", "", dp),
    n("ink_button.margin_dp", "Side gap", "", dp),
    n("ink_button.reveal_at", "Content at", "", { unit: "%", fine: true }),
    n("ink_button.fade_ms", "Content fade", "", ms),
    n("ink_button.scramble_ms", "Letter time", "", ms),
  ] },
  { name: "Older app", sub: "Parts the new design took out. They only change phones that haven’t updated.", controls: [
    n("home.title_sp", "Title size", "The old post title.", sp),
    t("home.show_loved", "Heart", "Replaced by the bulb."),
    t("home.show_file", "Open file button", "The arrow on a post."),
    t("home.show_ask", "Ask button", "Chat is only in My Space now."),
    t("home.show_card_keywords", "Hashtags on posts", "Posts carry none now."),
    t("home.show_char_count", "Characters used", "“120/300”."),
    t("home.double_tap_source", "Double tap", "Opened who posted."),
    n("motion.plane_ms", "Paper plane", "Its glide between steps.", { unit: " ms" }),
    n("motion.plane_close_ms", "Plane closes", "After it lands.", { unit: " ms" }),
    n("motion.hide_btn_ms", "Hide button", "When it appears.", { unit: " ms" }),
  ] },
];

/** The daily limits table under Limits: moderation.limits_new.<kind> and moderation.limits_old.<kind>. */
export const LIMITS = [["publication", "Posts"], ["note", "Questions"], ["comment", "Comments"], ["report", "Reports"]] as const;
export const LIMIT_WHO = [["limits_new", "New or struck"], ["limits_old", "Everyone else"]] as const;

/** Every control by key, with the group it sits in. */
export const BY_KEY: Record<string, Control & { group: string }> = Object.fromEntries([
  ...GROUPS.flatMap((g) => g.controls.map((x) => [x.key, { ...x, group: g.name }] as const)),
  ...LIMITS.flatMap(([k, name]) => LIMIT_WHO.map(([w, who]) => {
    const key = `moderation.${w}.${k}`;
    return [key, { key, name: `${name} a day, ${who.toLowerCase()}`, help: "", kind: "number" as const, group: "Limits" }] as const;
  })),
]);

type Tree = { [k: string]: Tree | Value };
export function read(s: Settings, key: string): Value | undefined {
  let at: unknown = s;
  for (const part of key.split(".")) at = (at as Tree | undefined)?.[part];
  return at as Value | undefined;
}

export function range(s: Settings, key: string): [number, number] {
  const parts = key.split(".");
  return (parts.length === 3 ? s.bounds.limit : s.bounds[parts[1]!]) ?? [0, 100];
}

export function show(key: string, v: Value | undefined): string {
  const x = BY_KEY[key];
  if (v === undefined) return "";
  if (typeof v === "boolean") return v ? "On" : "Off";
  return x?.options?.[String(v)] ?? `${v}${x?.unit ?? ""}`;
}

/** The whole sections to send for these changes: the server wants a section complete, so start from what it has now. */
export function sections(s: Settings, changes: Record<string, Value>): Partial<Settings> {
  const out: Tree = {};
  for (const [key, v] of Object.entries(changes)) {
    const parts = key.split(".");
    const name = parts[0]!;
    out[name] ??= structuredClone(s[name as keyof Settings]) as unknown as Tree;
    let at = out[name] as Tree;
    for (const p of parts.slice(1, -1)) at = at[p] as Tree;
    at[parts.at(-1)!] = v;
  }
  return out as Partial<Settings>;
}
