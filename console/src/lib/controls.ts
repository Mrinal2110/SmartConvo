// Every app setting the panel can change: what it is called, what it does, and whether it is a fine setting (folded
// away). Allowed ranges are not written here: they come from the server with the settings ("bounds").
import { POST_ICONS } from "./postIcons";
import type { Settings } from "./types";

export type Value = number | boolean | string;
export type Control = {
  key: string; name: string; help: string; fine?: boolean; unit?: string;
  kind: "number" | "switch" | "choice" | "color" | "icons"; step?: number; options?: Record<string, string>;
  /** A number to type instead of a slider. */
  box?: true;
};
type Extra = { unit?: string; fine?: true; step?: number; box?: true };
const n = (key: string, name: string, help = "", x: Extra = {}): Control => ({ key, name, help, kind: "number", ...x });
const t = (key: string, name: string, help = "", x: Extra = {}): Control => ({ key, name, help, kind: "switch", ...x });
const c = (key: string, name: string, help: string, options: Record<string, string>, x: Extra = {}): Control => ({ key, name, help, kind: "choice", options, ...x });
const fine = { fine: true } as const;
const sp = { unit: " sp" }, dp = { unit: " dp", fine: true } as const, ms = { unit: " ms", fine: true } as const;

export type SwitchKey = keyof Settings["switches"];
export type LimitKind = "publication" | "comment" | "note" | "report";
/** A setting lives on the page of the thing it changes ("page": its address in the menu, App.tsx). [limits]: a table of
    daily limits. [switches]: they act within a minute and ask first (Switches.tsx). */
export type Group = { page: string; name: string; sub: string; controls: Control[]; limits?: LimitKind[]; switches?: SwitchKey[] };
export const GROUPS: Group[] = [
  { page: "posts-look", name: "Posts", sub: "How a post reads on Home.", controls: [
    n("home.headline_sp", "Headline size", "Only on app builds up to 122. Newer ones use one fixed size.", sp),
    t("home.show_source", "Who posted", "The name on the left."),
    t("home.show_date", "Time", "“2 hours ago” on the right."),
    t("home.show_verified", "Verified tick", "The tick after a verified community. App builds after 122 show no ticks for now."),
    t("home.show_file_size", "File line", "Type and pages under a file’s name."),
    t("home.file_dots", "Dotted line", "Between a post and its files."),
    t("home.show_pinned", "Pinned label", "On posts a community pinned.", fine),
    t("home.show_type_tag", "File type tile", "The PDF, Word or Excel tile.", fine),
    t("home.show_reason", "Why it’s here", "“Subscribed” above a post.", fine),
    t("home.mark_keywords", "Bold keywords", "The reader’s keywords in bold.", fine),
    t("home.focus_border", "Stronger edge", "On the posts on screen.", fine),
    n("home.desc_lines", "Headline lines", "Lines before a headline is cut, at least 4. 0 shows the post’s name instead.", fine),
    n("home.card_pad_dp", "Space inside", "Around a post’s content.", dp),
    n("home.gap_dp", "Space between", "From one post to the next.", dp),
    n("home.side_dp", "Side space", "Room at the edges; builds up to 122 have hashtags there.", dp),
    n("home.corner_dp", "Corners", "How round a post is.", dp),
    n("home.card_min_dp", "Least height", "0 is as tall as the content.", dp),
    c("home.post_box", "Shape", "Full width with lines, or boxes.", { lines: "Lines", boxes: "Boxes" }, fine),
  ] },
  { page: "posts-look", name: "Buttons", sub: "What sits under a post, and how it moves when tapped.", controls: [
    t("home.show_useful", "Bulb", "Marks a file as useful."),
    t("home.show_repost", "Repost", "Counts up and ranks the post a little higher."),
    t("home.show_bookmark", "Bookmark", "Saves one file to My Space."),
    t("home.show_counts", "Counts", "Numbers beside the buttons. How many bookmarked a post shows only to who posted it."),
    t("home.fx_on", "Tap animation", "The bulb’s glow and embers, and Repost’s turn."),
    c("home.fx_tint", "Glow color", "Black and white, or a color of its own.", { ink: "Text color", colour: "Own color" }),
    { key: "home.fx_hex", name: "Own color", help: "Used when Glow color is set to its own.", kind: "color", fine: true },
    n("home.fx_particles", "Embers", "How many rise from the bulb.", fine),
    n("home.fx_speed", "Speed", "100 is as designed.", { unit: "%", fine: true }),
  ] },
  { page: "posts-look", name: "Code pin icons", sub: "Small icons inside the descriptions of code pin posts on Home. Other posts stay plain.", controls: [
    t("home.icons_on", "Show icons", "Off shows the description as plain text."),
    n("home.icons_every_ms", "Speed", "Time between changes. One icon changes at a time.", { unit: " ms", step: 200 }),
    c("home.icons_colors", "Colors", "How the little squares are filled.", { color: "Color", soft: "Soft", mono: "Black and grey" }),
    { key: "home.icon_set", name: "Icons", help: "Which ones may show. None shows descriptions as plain text.", kind: "icons" },
  ] },
  { page: "posts-look", name: "File details", sub: "What people see when they open a file’s details.", controls: [
    t("files.show_opened", "People opened", "How many people opened it."),
    t("files.show_keywords", "Keywords", "Words found in the file."),
  ] },
  { page: "posts-rules", name: "Posts and comments", sub: "How much one person can post in a day.", limits: ["publication", "comment", "note"], switches: ["publishing_paused"], controls: [] },
  { page: "communities", name: "Communities", sub: "What people can make.", controls: [
    n("moderation.communities_total", "Communities per person", "The most one person can make, 1 to 100. Ones that were removed count too. Yours have no limit.", { box: true }),
  ] },
  { page: "hashtags-look", name: "Hashtags on Home", sub: "The reader’s hashtags at both edges of Home.", controls: [
    t("home.keyword_chips", "Edge hashtags", "Show them at the edges."),
    c("home.lit_by", "Light up for", "Which posts light their hashtags.", { visible: "All on screen", top: "Top post" }),
    t("home.led_colours", "Light colors", "Hashtags light up in blue. Off keeps them black and white."),
    n("home.chip_sp", "Text size", "Edge hashtag size.", sp),
    n("home.tag_list_speed", "List speed", "How fast hashtags pass when someone holds a side and slides. Lower is calmer. 100 is as designed.", { unit: "%" }),
    t("home.edge_dots", "Dots", "Unlit hashtags become small dots.", fine),
    n("home.chip_opacity", "Unlit strength", "How visible an unlit one is.", { unit: "%", fine: true }),
    n("home.chip_lit_scale", "Lit size", "How much a lit one grows.", { unit: "%", fine: true }),
    n("motion.tag_drift_s", "Hashtag drift", "Found hashtags drifting during an upload.", { unit: " s" }),
  ] },
  { page: "people-rules", name: "Joining", sub: "What people need before they can use the app.", switches: ["premium_gate"], controls: [
    n("access.preview_posts", "Free posts", "Posts people can look at before they give their details."),
  ] },
  { page: "people-rules", name: "New and struck accounts", sub: "Who gets the lower daily limits.", controls: [
    n("moderation.new_account_days", "New account", "Accounts younger than this get the lower daily limits.", { unit: " days" }),
    n("moderation.strict_after_strikes", "Strikes", "Upheld reports before an account drops to the lower limits."),
  ] },
  { page: "reports-rules", name: "Reports", sub: "When reports act by themselves, and how many one person can send in a day.", limits: ["report"], controls: [
    n("moderation.auto_hide_reports", "Hide after", "Different people who must report something before it is hidden for you to check.", { unit: " reports" }),
  ] },
  { page: "home-look", name: "Home", sub: "The hashtag filter, loading, pulling down and the top bar.", controls: [
    t("home.hashtag_filter", "Filter by hashtag", "On: a tap on a hashtag on Home can show only its posts. Off: a tap does nothing. Starts working with the next app version. Today’s app always filters."),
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
  { page: "myspace-look", name: "My Space", sub: "How people’s own files look and move.", controls: [
    t("files.expand_in_space", "Open in place", "A My Space row grows into its details."),
    t("files.show_top_word", "Top word", "The word used most."),
    t("files.show_picture_text", "Words in pictures", "Text read inside pictures."),
    t("motion.space_lines", "Row lines", "Thin lines between My Space files."),
    n("motion.delete_hold_ms", "Hold to delete", "How long Delete must be held.", { unit: " ms" }),
    n("motion.details_ms", "Details open", "How long a row takes to grow.", { unit: " ms" }),
    n("motion.row_delay_ms", "Row drop", "Gap between rows dropping in on first open.", ms),
  ] },
  { page: "profile-look", name: "Profile", sub: "What moves on a person’s own profile.", controls: [
    n("home.name_hold_s", "Name and username", "How long the name stays before it types the @username, and back.", { unit: " s" }),
  ] },
  { page: "counting", name: "Counting", sub: "The usage counts these numbers come from.", switches: ["usage_paused"], controls: [] },
];

/** Settings the server still has for older apps, which the panel no longer offers (Master, 23 Dec). */
export const LEFT_OUT = [
  "chat.text_sp", "chat.spotlight", "chat.source_line", "motion.type_on", "motion.type_lps", "motion.type_max_ms",
  "home.show_char_count", "motion.plane_ms", "motion.plane_close_ms", "motion.hide_btn_ms",
];

/** The daily limits: moderation.limits_new.<kind> and moderation.limits_old.<kind>. */
export const LIMITS = [["publication", "Posts"], ["note", "Questions"], ["comment", "Comments"], ["report", "Reports"]] as const;
export const LIMIT_WHO = [["limits_new", "New or struck"], ["limits_old", "Everyone else"]] as const;

const where = (k: LimitKind) => { const g = GROUPS.find((x) => x.limits?.includes(k))!; return { group: g.name, page: g.page }; };

/** Every control by key, with the group and the page it sits in. */
export const BY_KEY: Record<string, Control & { group: string; page: string }> = Object.fromEntries([
  ...GROUPS.flatMap((g) => g.controls.map((x) => [x.key, { ...x, group: g.name, page: g.page }] as const)),
  ...LIMITS.flatMap(([k, name]) => LIMIT_WHO.map(([w, who]) => {
    const key = `moderation.${w}.${k}`;
    return [key, { key, name: `${name} a day, ${who.toLowerCase()}`, help: "", kind: "number" as const, ...where(k) }] as const;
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
  if (x?.kind === "icons") return `${v ? String(v).split(",").length : 0} of ${POST_ICONS.length}`;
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
