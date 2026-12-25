import { app } from "./brand";
export const nf = new Intl.NumberFormat("en-US");
export const pf = new Intl.NumberFormat("en-US", { style: "percent", maximumFractionDigits: 1 });

export const num = (n: number | null | undefined) => (n === null || n === undefined ? "–" : nf.format(n));
const compact = (digits: number) => new Intl.NumberFormat("en-US", { notation: "compact", maximumFractionDigits: digits });
const kf = compact(1), mf = compact(2);
/** 84,212 in full, then 308.2K and 1.28M. The full number goes in the title. */
export const short = (n: number | null | undefined) => (n === null || n === undefined ? "–" : n < 100_000 ? nf.format(n) : (n < 999_950 ? kf : mf).format(n));
export const pct = (n: number | null | undefined) => (n === null || n === undefined ? "–" : pf.format(n));
/** People counts under the server's small-number floor arrive as -1. */
export const people = (n: number, small = 5) => (n < 0 ? `fewer than ${small}` : nf.format(n));

export function change(cur: number | null, prev: number | null): { text: string; dir: "up" | "down" | "flat" } | null {
  if (cur === null || prev === null || prev === 0) return null;
  const d = (cur - prev) / prev;
  if (Math.abs(d) < 0.005) return { text: "no change", dir: "flat" };
  return { text: `${d > 0 ? "+" : ""}${pf.format(d)}`, dir: d > 0 ? "up" : "down" };
}

export function day(d: string): string {
  // YYYYMMDD -> 14 Dec
  const dt = new Date(Date.UTC(+d.slice(0, 4), +d.slice(4, 6) - 1, +d.slice(6, 8)));
  return dt.toLocaleDateString("en-GB", { day: "numeric", month: "short", timeZone: "UTC" });
}

export function when(iso: string | null | undefined): string {
  if (!iso) return "–";
  const t = new Date(iso);
  const mins = (Date.now() - t.getTime()) / 60000;
  if (mins < 0) return t.toLocaleDateString("en-GB", { day: "numeric", month: "short", year: "numeric" });
  if (mins < 1) return "just now";
  if (mins < 60) return `${Math.round(mins)} min ago`;
  if (mins < 90) return "1 hour ago";
  if (mins < 60 * 24) return `${Math.round(mins / 60)} hours ago`;
  if (mins < 60 * 36) return "1 day ago";
  if (mins < 60 * 24 * 7) return `${Math.round(mins / 1440)} days ago`;
  return t.toLocaleDateString("en-GB", { day: "numeric", month: "short", year: "numeric" });
}

export const bytes = (n: number | null) =>
  n === null ? "–" : n < 1024 ? `${n} B` : n < 1048576 ? `${(n / 1024).toFixed(0)} KB` : n < 1073741824 ? `${(n / 1048576).toFixed(1)} MB` : `${(n / 1073741824).toFixed(1)} GB`;
/** 1,204 or 1.2 million. */
export const big = (n: number) => (n >= 1e6 ? `${(n / 1e6).toFixed(n < 1e7 ? 1 : 0)} million` : nf.format(Math.round(n)));
/** What is left of the 48 hours: "20 h left", "Late". */
export const left = (iso: string) => { const h = (new Date(iso).getTime() - Date.now()) / 3600000; return h <= 0 ? "Late" : h < 1 ? "Under 1 h left" : `${Math.floor(h)} h left`; };
/** How long ago, as short as a row allows: now, 5 h, 3 d. */
export const ago = (iso: string | null | undefined) => {
  if (!iso) return "";
  const h = (Date.now() - new Date(iso).getTime()) / 3600000;
  return h < 1 ? "now" : h < 24 ? `${Math.floor(h)} h` : `${Math.round(h / 24)} d`;
};

/** The kinds of post the server counts (cloud/smartcloud/admin/stats.py), each with its own colour everywhere. */
export const POST_TYPES = { article: ["Articles", 1], code: ["Code pins", 2], pdf: ["PDFs", 3], picture: ["Pictures", 4], word: ["Word files", 5], slides: ["Slides", 6], text: ["Text files", 7], other: ["Other files", 0] } as const;
export type PostType = keyof typeof POST_TYPES;

const TYPES: Record<string, string> = {
  "application/pdf": "PDF", "text/plain": "Text", "text/markdown": "Text", "text/html": "Code pin", "text/x-python": "Code pin", "text/javascript": "Code pin", "application/javascript": "Code pin", "image/webp": "Picture", "image/gif": "Picture", "image/jpeg": "Picture", "image/png": "Picture",
  "application/vnd.openxmlformats-officedocument.wordprocessingml.document": "Word",
  "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet": "Excel",
  "application/vnd.openxmlformats-officedocument.presentationml.presentation": "PowerPoint",
  "application/vnd.openxmlformats-officedocument.presentationml.slideshow": "PowerPoint",
};
export const fileType = (kind: string | null, mime: string | null | undefined) => (kind === "text" ? "Text" : TYPES[mime ?? ""] ?? "File");
/** "1 report", "2 reports". */
export const plural = (n: number, one: string, many = `${one}s`) => `${num(n)} ${n === 1 ? one : many}`;
/** How the phone writes a hashtag: "central limit theorem" -> #CentralLimitTheorem. */
export const hashtag = (t: string) => "#" + t.split(" ").map((w) => w.charAt(0).toUpperCase() + w.slice(1)).join("");

const EVENT_LABELS: Record<string, string> = {
  beta_open: "App opened", beta_opt_in: "Turned sharing on", import_success: "Document added",
  reading_open: "Document opened", source_open: "Evidence opened", question_answered: "Answered from documents",
  question_calculated: "Calculated from documents", question_clarification: "Asked to clarify",
  question_missing: "Not in the documents", question_unsupported: "Question type not supported",
  question_conflicting: "Documents disagree", community_open: "Community opened", community_follow: "Subscribed to a community",
  community_create: "Community created", publication_open: "Publication opened", publication_publish: "Publication published",
  note_sent: "Question sent to publisher", note_replied: "Publisher replied",
};
export const ROLE_NAME = { admin: "Admin", moderator: "Moderator", writer: "Writer" } as const;
export const eventLabel = (n: string) => EVENT_LABELS[n] ?? n;

const ACTION_LABELS: Record<string, string> = {
  "moderation.remove": "Removed", "moderation.restore": "Put back", "moderation.dismiss": "Kept",
  "moderation.hide": "Hid for now:", "tick.give": "Gave the tick to a person", "tick.later": "Not now: a person’s tick", "tick.take": "Took the tick from a person",
  "moderation.verify": "Gave the tick to", "moderation.unverify": "Took the tick from", "publication.preview": "Opened a file",
  "user.reveal_email": "Saw an email", "user.reveal_mobile": "Saw a mobile number", "user.access": "Changed Community access",
  "request.removed": "Took down what a request asked for", "request.refused": "Refused a removal request",
  "user.disable": "Disabled an account", "user.enable": "Enabled an account", "user.strikes_reset": "Cleared strikes",
  "user.delete": "Erased an account", "staff.grant": "Gave a staff role", "staff.revoke": "Took away a staff role",
  "settings.update": "Changed the app", "background.upload": "Uploaded a background", "demo.link": "Loaded demo data", "demo.people": "Loaded demo data", "demo.load": "Loaded demo data", "demo.remove": "Removed demo data",
  "job.rollup": "Nightly count", "job.purge": "Deleted removed files", "job.purge_unfinished": "Deleted unfinished uploads", "official.community_create": `Created a ${app()} community`,
  "official.publication_create": `Started a ${app()} post`, "official.publish": `Posted from ${app()}`,
  "access.apply": "Gave or took away access", "access.undo": "Undid an access change", "access.group": "Changed a group",
  "access.group_delete": "Deleted a group", "library.tick_later": "Left a community without the tick",
  "review.post": "Let a waiting file go live", "alarm.attack": "Confirmed a break-out attempt", "alarm.false": "Closed a false alarm",
  "hashtag.pin": "Pinned a hashtag", "hashtag.unpin": "Unpinned a hashtag", "hashtag.hide": "Hid a hashtag", "hashtag.unhide": "Showed a hashtag",
  "hashtag.add": "Added a hashtag to the list", "hashtag.ignore": "Ignored a word", "hashtag.reopen": "Put a word back in the backlog",
};
/** Moderation actions are about something, so say what: "Removed a post". */
const TARGET: Record<string, string> = { publication: "a post", community: "a community", photo: "a profile photo", comment: "a comment", person: "a report about a person" };
export function actionLabel(action: string, target = ""): string {
  const label = ACTION_LABELS[action] ?? action.replaceAll(".", " ").replaceAll("_", " ");
  return action.startsWith("moderation.") && TARGET[target] ? `${label} ${TARGET[target]}` : label;
}

export const PLATFORM_LABEL = { android: "Android", ios: "iOS", windows: "Windows" } as const;
