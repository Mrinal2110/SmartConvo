export const nf = new Intl.NumberFormat("en-IN");
export const pf = new Intl.NumberFormat("en-IN", { style: "percent", maximumFractionDigits: 1 });

export const num = (n: number | null | undefined) => (n === null || n === undefined ? "–" : nf.format(n));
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
  if (mins < 60 * 24) return `${Math.round(mins / 60)} h ago`;
  if (mins < 60 * 24 * 7) return `${Math.round(mins / 1440)} d ago`;
  return t.toLocaleDateString("en-GB", { day: "numeric", month: "short", year: "numeric" });
}

export const bytes = (n: number | null) =>
  n === null ? "–" : n < 1024 ? `${n} B` : n < 1048576 ? `${(n / 1024).toFixed(0)} KB` : `${(n / 1048576).toFixed(1)} MB`;

const EVENT_LABELS: Record<string, string> = {
  beta_open: "App opened", beta_opt_in: "Turned sharing on", import_success: "Document added",
  reading_open: "Document opened", source_open: "Evidence opened", question_answered: "Answered from documents",
  question_calculated: "Calculated from documents", question_clarification: "Asked to clarify",
  question_missing: "Not in the documents", question_unsupported: "Question type not supported",
  question_conflicting: "Documents disagree", community_open: "Community opened", community_follow: "Community followed",
  community_create: "Community created", publication_open: "Publication opened", publication_publish: "Publication published",
  note_sent: "Question sent to publisher", note_replied: "Publisher replied",
};
export const eventLabel = (n: string) => EVENT_LABELS[n] ?? n;

const ACTION_LABELS: Record<string, string> = {
  "moderation.remove": "Removed", "moderation.restore": "Restored", "moderation.dismiss": "Dismissed reports",
  "moderation.verify": "Verified", "moderation.unverify": "Removed verified badge", "publication.preview": "Previewed file",
  "user.reveal_email": "Revealed email", "user.disable": "Disabled account", "user.enable": "Enabled account",
  "user.strikes_reset": "Reset strikes", "user.delete": "Deleted account", "staff.grant": "Granted role",
  "staff.revoke": "Revoked role", "settings.update": "Changed settings", "demo.load": "Loaded demo data", "demo.remove": "Removed demo data", "job.rollup": "Analytics rollup",
  "job.purge": "Purged removed files", "official.community_create": "Created official community",
  "official.publication_create": "Started official post", "official.publish": "Published official post",
  "hashtag.pin": "Pinned hashtag", "hashtag.unpin": "Unpinned hashtag", "hashtag.hide": "Hid hashtag", "hashtag.unhide": "Showed hashtag",
};
export const actionLabel = (a: string) => ACTION_LABELS[a] ?? a;
export const ACTIONS = Object.keys(ACTION_LABELS);

export const PLATFORM_LABEL = { android: "Android", ios: "iOS", windows: "Windows" } as const;
