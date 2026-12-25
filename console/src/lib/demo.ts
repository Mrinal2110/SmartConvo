import { FIRST_ICONS } from "./postIcons";
import { BACK_ICONS } from "./backIcons";
import { FIRST as BRAND } from "./brand";
import type { PostType } from "./format";
import type { Alarm, AuditEntry, Capacity, Community, Group, Installs, Match, OfficialPost, Person, PostState, PostStats, Publication, RemovalRequest, ReportItem, Settings, Speed, TickRow, Uploaded, UserRow, WaitingFile } from "./types";

// A made-up server in the browser, for working on the panel without a real one (npm run dev with VITE_DEMO=1).
// It remembers changes until the page is reloaded. ?as=moderator and ?as=writer show what they see.
// Development only: production builds never include it. No real person, community or document.
const days = (n: number) => {
  const out: string[] = [];
  const now = new Date();
  for (let i = n - 1; i >= 0; i--) {
    const d = new Date(now.getTime() - i * 86400000);
    out.push(d.toISOString().slice(0, 10).replaceAll("-", ""));
  }
  return out;
};
const wave = (i: number, base: number, amp: number, seed: number) =>
  Math.max(0, Math.round(base + amp * Math.sin(i / 3 + seed) + (i % 7 === 5 || i % 7 === 6 ? -amp / 2 : 0) + i * 0.4));
const iso = (daysAgo: number) => new Date(Date.now() - daysAgo * 86400000).toISOString();

function overview(q: URLSearchParams) {
  const n = Number(q.get("days") || 30);
  const platform = q.get("platform") || "all";
  const ds = days(n);
  const series = ds.map((day, i) => {
    const a = wave(i, 38, 6, 0), io = wave(i, 14, 3, 1), w = wave(i, 9, 2, 2);
    const active = platform === "android" ? a : platform === "ios" ? io : platform === "windows" ? w : a + io + w;
    return { day, active, events: active * 11, by_android: a, by_ios: io, by_windows: w };
  });
  const k = platform === "all" ? 1 : platform === "android" ? 0.6 : platform === "ios" ? 0.25 : 0.15;
  const s = (x: number) => Math.round(x * k * (n / 30));
  const events = [
    ["beta_open", 1840, 1620], ["reading_open", 1310, 1190], ["question_answered", 1105, 980],
    ["source_open", 760, 640], ["import_success", 412, 388], ["community_open", 395, 301],
    ["publication_open", 352, 270], ["question_missing", 164, 181], ["question_calculated", 121, 96],
    ["question_clarification", 88, 92], ["community_follow", 64, 51], ["note_sent", 41, 33],
    ["note_replied", 29, 20], ["question_unsupported", 22, 30], ["beta_opt_in", 19, 27],
    ["question_conflicting", 9, 11], ["publication_publish", 7, 5], ["community_create", 2, 3],
  ].map(([name, c, p]) => ({ name: name as string, count: s(c as number), prev: s(p as number) }));
  const get = (nm: string) => events.find((e) => e.name === nm)!.count;
  const qn = ["question_answered", "question_calculated", "question_clarification", "question_missing",
    "question_unsupported", "question_conflicting"];
  const qs = qn.reduce((t, x) => t + get(x), 0);
  return {
    range: { days: n, from: ds[0], to: ds[ds.length - 1], platform },
    headline: {
      active_avg: Math.round(series.reduce((t, r) => t + r.active, 0) / n * 10) / 10,
      active_avg_prev: Math.round(series.reduce((t, r) => t + r.active, 0) / n * 9.1) / 10,
      events: events.reduce((t, e) => t + e.count, 0), events_prev: events.reduce((t, e) => t + e.prev, 0),
      questions: qs, questions_prev: Math.round(qs * 0.9),
      found_rate: (get("question_answered") + get("question_calculated")) / qs, found_rate_prev: 0.79,
      opted_in: platform === "all" ? { android: 212, ios: 74, windows: 41 } : { [platform]: platform === "android" ? 212 : platform === "ios" ? 74 : 41 },
    },
    series,
    events,
    outcomes: qn.map((nm) => ({ name: nm, count: get(nm), share: get(nm) / qs })),
    platforms: [
      { platform: "android", active_avg: 41.2, events: 5120 },
      { platform: "ios", active_avg: 15.3, events: 1840 },
      { platform: "windows", active_avg: 10.1, events: 1120 },
    ],
    community: {
      community_open: get("community_open"), community_follow: get("community_follow"),
      publication_open: get("publication_open"), publication_publish: get("publication_publish"),
      note_sent: get("note_sent"), note_replied: get("note_replied"), community_create: get("community_create"),
      reply_rate: get("note_sent") ? get("note_replied") / get("note_sent") : null,
    },
    getting_started: [
      { name: "beta_opt_in", people_days: 19 }, { name: "import_success", people_days: 15 },
      { name: "reading_open", people_days: 13 }, { name: "question_answered", people_days: 11 },
    ],
    versions: [
      { version: "android 0.9.3", people: 31 }, { version: "ios 0.4.0", people: 14 },
      { version: "windows 0.2.1", people: 9 }, { version: "android 0.9.2", people: 6 }, { version: "android 0.9.1", people: -1 },
    ],
    versions_day: ds[ds.length - 2],
    small: 5,
    ga4: true,
  };
}


type U = UserRow & { day: number; seen: number; access: boolean };
const FIRST = "Aarav Ananya Arjun Bhavna Chirag Diya Esha Farhan Gauri Harsh Isha Jaya Karan Lakshmi Manav Neha Omkar Pooja Rahul Sana Tarun Uma Varun Zoya".split(" ");
const LAST = "Iyer Reddy Shetty Kulkarni Menon Gupta Das Pillai Joshi Khan Mehta Bose Rao Singh Naik Fernandes Shah Hegde".split(" ");
const COUNTRY = ["United States", "India", "United States", "Another country"] as const;
let seed = 7;
const roll = (n: number) => { seed = (Math.imul(seed, 1103515245) + 12345) & 0x7fffffff; return Math.floor(seed / 0x80000000 * n); };
const person = (uid: string, name: string, x: Partial<U> = {}): U => {
  const day = x.day ?? roll(40), seen = x.seen ?? Math.min(day, roll(12)), details = x.details_given ?? true, country = COUNTRY[roll(4)]!;
  const files = roll(4) ? roll(40) : 0;
  return {
    uid, name, username: name.toLowerCase().replace(/[^a-z]+/g, "."), email_masked: `${name[0]!.toLowerCase()}•••@example.com`, providers: ["google.com"],
    created_at: iso(day), last_sign_in: iso(seen), disabled: false, strikes: 0, role: null, exists: true, place: details ? country : "", details_given: details,
    usage: { android: { app_version: "0.9.91", first_seen: iso(day), last_seen: iso(seen) } }, access: false, day, seen, publications: 0, communities: [],
    came_by: day > 25 ? null : "plain",
    space: { files, pages: files * 13, words: files * 3900, pictures: files * 2, tables: files, topics: files * 3 },
    registration: details ? { first_name: name.split(" ")[0]!, last_name: name.split(" ").slice(1).join(" "), country, completed_at: iso(day) } : null, ...x,
  };
};
let users: U[] = [
  person("d00e5a11b2c3", "Demo Admin", { role: "admin", day: 39, came_by: null }), person("u5meera000", "Meera Nair", { day: 14, publications: 38, communities: [{ id: "c3", handle: "riverside_parents", status: "active" }] }),
  person("u4kabir000", "Kabir Sethi", { day: 10, publications: 9, communities: [{ id: "c2", handle: "ward12_council", status: "active" }] }),
  person("u6joseph00", "Joseph Pinto", { day: 16, strikes: 1, publications: 12, communities: [{ id: "c9", handle: "brightminds", status: "active" }] }),
  person("9e1f22aa33", "Nikhil Verma", { day: 21, role: "moderator" }), person("u8dev00000", "Dev Patel", { day: 20, disabled: true, strikes: 3, details_given: false }),
  ...Array.from({ length: 155 }, (_, i) => person(`x${String(i).padStart(4, "0")}abcd`, `${FIRST[(i * 7) % 24]} ${LAST[(i * 5 + Math.floor(i / 24)) % 18]}`, { day: roll(100) < 40 ? roll(8) : roll(40), details_given: roll(100) < 82 })),
];
type G = Group & { uids: string[] };
let groups: G[] = [
  { id: "g1", name: "First testers", count: 0, community: true, uids: users.filter((u) => u.details_given && !u.role).slice(0, 24).map((u) => u.uid) },
  { id: "g2", name: "Friends in India", count: 0, community: false, uids: users.filter((u) => u.registration?.country === "India").slice(-12).map((u) => u.uid) },
];
const has = (u: U) => u.access || groups.some((g) => g.community && g.uids.includes(u.uid));
const full = (u: U): UserRow => ({ ...u, community: has(u) });
const brief = (u: U): Person => ({ uid: u.uid, name: u.name!, username: u.username!, place: u.place!, created_at: u.created_at, details: !!u.details_given });
const groupOut = ({ uids, ...g }: G): Group => ({ ...g, count: uids.length });
const usable = () => users.filter((u) => !u.disabled);

const community = (id: string, name: string, handle: string, kind: string, x: Partial<Community>): Community => ({
  id, name, handle, kind, description: "", status: "active", verified: false, followers: 0, publications: 0, reports: 0, created_at: iso(30), removed_at: null,
  removed_reason: null, owner: null, admins: 0, check: { role: "", proof: "" }, ...x });
const ours = (id: string, name: string, kind: string, x: Partial<Community> = {}) =>
  community(id, name, name.toLowerCase().replace(/\W+/g, "_"), kind, { verified: true, owner: "folenzo-", owner_uid: "folenzo-official", owner_name: "", ...x });
let communities: Community[] = [
  ours("o1", "folenzo guides", "books", { description: "How to get the most out of folenzo.", followers: 231, publications: 2, created_at: iso(14) }),
  community("c2", "Ward 12 Council", "ward12_council", "government", { description: "Public notices for residents of Ward 12.", followers: 96, publications: 9, created_at: iso(9), owner_uid: "u4kabir000", owner_name: "Kabir Sethi", check: { role: "Staff", proof: "ward12.example/contact" } }),
  community("c3", "Riverside Parents", "riverside_parents", "school", { description: "Notices, timetables and forms for families at Riverside School.", verified: true, followers: 412, publications: 38, reports: 1, created_at: iso(13), owner_uid: "u5meera000", owner_name: "Meera Nair", check: { role: "Staff", proof: "riversideschool.example/parents" } }),
  community("c9", "Bright Minds Coaching", "brightminds", "coaching", { description: "Class 9 to 12 practice papers.", followers: 58, publications: 12, reports: 5, created_at: iso(15), owner_uid: "u6joseph00", owner_name: "Joseph Pinto", check: { role: "Member", proof: "" } }),
  community("c1", "City Library Reads", "city_library_reads", "books", { status: "removed", followers: 4, created_at: iso(19), removed_at: iso(3), removed_reason: "spam", owner_uid: "u8dev00000", owner_name: "Dev Patel" }),
];
const PDF = "application/pdf";
const publication = (id: string, title: string, cid: string, at: number, x: Partial<Publication> = {}): Publication => {
  const c = communities.find((y) => y.id === cid)!;
  return { id, title, kind: "file", mime: PDF, size: 182000, status: "ready", community_id: cid, community_handle: c.handle, community_name: c.name, verified: c.verified, reports: 0, allow_saving: true,
    created_at: iso(at), published_at: iso(at), removed_at: null, removed_reason: null, purge_after: null, purged_at: null, author: null, author_uid: c.owner_uid, author_name: c.owner_name, useful: 6, reposts: 2, opened: 48, files: 1, size_all: x.size ?? 182000, ...x };
};
let publications: Publication[] = [
  publication("p1", "Term 2 exam timetable", "c3", 0.2, { useful: 41 }),
  publication("p2", "Sports day volunteer list", "c3", 1, { reports: 1, mime: "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" }),
  publication("p3", "Water supply notice for December", "c2", 1.2, { useful: 19 }),
  publication("p4", "Class 10 maths guide, all chapters", "c9", 3, { status: "hidden", reports: 5, size: 9400000, useful: 33 }),
  publication("p6", "Holiday homework", "c1", 11, { status: "removed", kind: "text", mime: "text/plain", size: 900, removed_at: iso(3), removed_reason: "spam", purge_after: iso(-27) }),
];
const report = (x: Partial<ReportItem> & Pick<ReportItem, "target" | "id" | "count" | "reasons" | "title">): ReportItem => ({
  details: [], first_at: iso(1), last_at: iso(0.3), community: null, community_id: null, status: "ready", verified: false, kind: "file", mime: PDF, allow_saving: false, auto_hidden: false, owner: null, owner_strikes: 0, ...x });
let requests: RemovalRequest[] = [
  { id: "R261224-9F2C1A", kind: "intimate", link: "https://example.com/p/p2", about: "This is a private picture of me. I never agreed to it.", name: "Dana Whitfield", email: "dana@example.com", address: "", phone: "", work: "", signature: "Dana Whitfield",
    owner: false, urgent: true, status: "open", created_at: iso(0.8), due_at: iso(-1.2), publication_id: "p2", post_title: "Sports day volunteer list", post_status: "ready" },
  { id: "R261222-04BE77", kind: "copyright", link: "https://example.com/p/zzzzzzzz", about: "Two chapters of my book.", name: "Lee Okafor", email: "lee@example.com", address: "12 Elm Street, Austin, TX", phone: "512 555 0148", work: "Rivers of the South, 2021", signature: "Lee Okafor",
    owner: true, urgent: false, status: "open", created_at: iso(3), due_at: null, publication_id: null, post_title: null, post_status: null },
];
let reports: ReportItem[] = [
  report({ target: "comment", id: "d1", count: 1, reasons: { minor: 1 }, urgent: true, due_at: iso(-1.7), first_at: iso(0.3), title: "Class 10 maths guide, all chapters", text: "Send me your photos, I know which school you go to", status: "hidden", auto_hidden: true, owner_name: "Dev Patel", owner_username: "dev.patel", owner_uid: "u8dev00000" }),
  report({ target: "person", id: "u6joseph00", count: 2, reasons: { underage: 2 }, details: ["He is in my brother’s class, he is 15"], first_at: iso(1.2), title: "Joseph Pinto", status: "reported", owner_strikes: 1, owner_name: "Joseph Pinto", owner_username: "joseph.pinto", owner_uid: "u6joseph00" }),
  report({ target: "publication", id: "p4", count: 5, reasons: { copyright: 4, spam: 1 }, details: ["This is a scan of a paid textbook", "Copied from the publisher’s site"], first_at: iso(2), title: "Class 10 maths guide, all chapters", community: "Bright Minds Coaching", status: "hidden", auto_hidden: true, owner_strikes: 1, owner_name: "Joseph Pinto", owner_username: "joseph.pinto", owner_uid: "u6joseph00" }),
  report({ target: "photo", id: "u6joseph00", count: 2, reasons: { impersonation: 2 }, details: ["This is a photo of an actor"], title: "Joseph Pinto", owner_strikes: 1, owner_name: "Joseph Pinto", owner_username: "joseph.pinto", owner_uid: "u6joseph00", photo_url: null }),
  report({ target: "publication", id: "p2", count: 1, reasons: { privacy: 1 }, details: ["Has students’ phone numbers on page 2"], first_at: iso(0.3), title: "Sports day volunteer list", community: "Riverside Parents", owner_name: "Meera Nair", owner_username: "meera.nair", owner_uid: "u5meera000" }),
  ...users.slice(12, 22).map((u, i) => report({ target: "publication", id: `r${i}`, count: 1 + i % 4, reasons: { [["spam", "copyright", "abuse", "other"][i % 4]!]: 1 + i % 4 }, first_at: iso(0.1 + i * 0.4), title: ["Win a phone today", "Physics notes, full book", "About our neighbours", "Old bus timings"][i % 4]!, owner_name: u.name, owner_username: u.username!, owner_uid: u.uid })),
];

let waitingFiles: WaitingFile[] = [
  { id: "w1", title: "Monsoon short stories", description: "Twelve stories I wrote during the rains.", kind: "file", reason: "cant_open", since: iso(0.4), community_name: "Asha Rao",
    files: [{ index: 0, name: "Monsoon short stories", mime: PDF, size: 2400000 }], author: "u5meera0", author_name: "Meera Nair", author_strikes: 0, author_uid: "u5meera000" },
  { id: "w2", title: "House plan", description: "", kind: "file", reason: "unknown_type", since: iso(0.1), community_name: "Kabir Sethi",
    files: [{ index: 0, name: "House plan", mime: "application/octet-stream", size: 810000 }], author: "u4kabir0", author_name: "Kabir Sethi", author_strikes: 0, author_uid: "u4kabir000" },
];
let alarms: Alarm[] = [
  { id: "a1", publication_id: "a1", title: "Free recharge game", status: "hidden", mime: "text/html", kind: "file", kinds: { phone_files: 2, start_app: 1 }, files: [0], people: 3,
    own: false, hidden: true, paused: true, first_at: iso(0.2), last_at: iso(0.02), poster_uid: "u6joseph00", poster_name: "Joseph Pinto", poster_strikes: 1 },
  { id: "a2", publication_id: "a2", title: "Tide clock", status: "ready", mime: "text/html", kind: "file", kinds: { start_app: 1 }, files: [0], people: 1,
    own: false, hidden: false, paused: false, first_at: iso(0.3), last_at: iso(0.3), poster_uid: "u5meera000", poster_name: "Meera Nair", poster_strikes: 0 },
];

const tickRow = (u: U, at: number, say: string, proof = ""): TickRow => ({ uid: u.uid, name: u.name!, username: u.username!, place: u.place!, at: iso(at), say, proof, strikes: u.strikes, admin: u.role === "admin", posts: u.publications ?? 0 });
let asking: TickRow[] = [
  tickRow(users[1]!, 1.3, "I run the parents’ group at Riverside School and post its notices.", "riversideschool.example/staff"),
  tickRow(users[9]!, 0.2, "I draw the comics people know as Little Tram."),
];
let ticked: TickRow[] = [tickRow(users[0]!, 30, ""), tickRow(users[11]!, 6, "")];
const GB = 1024 ** 3;
/** ?google=off shows the panel before Google's counts are connected. */
const capacity = (on: boolean): Capacity => {
  const now = new Date(), month = new Date(Date.UTC(now.getUTCFullYear(), now.getUTCMonth(), 1, 8));
  return { connected: on, google: on ? { reads: 37_400, writes: 2_100, dbsize: 0.21 * GB, down: 41.2 * GB, store: 1.4 * GB, dops: 9_300, uops: 410, cpu: 22_000, req: null } : {},
    ours: { files: 63, bytes: 0.24 * GB, bytes_30_days: 0.2 * GB, people: 131, accounts: users.length }, at: now.toISOString(), day_from: new Date(now.getTime() - 9 * 3600_000).toISOString(), month_from: month.toISOString() };
};
const speed = (on: boolean, n: number): Speed => {
  const steps = on ? Array.from({ length: n === 1 ? 24 : n }, (_, i, a = n === 1 ? 24 : n) => ({ at: new Date(Date.now() - (a - 1 - i) * (n === 1 ? 3600_000 : 86400_000)).toISOString(), usual: 90 + wave(i, 40, 25, 1), slow: 600 + wave(i, 200, 90, 2), calls: wave(i, 700, 380, 0) })) : [];
  return { connected: on, days: n, usual: on ? 140 : null, slow: on ? 1240 : null, steps };
};

const later = new Set<string>();
type Log = AuditEntry & { group: string };
const entry = (group: string, action: string, target_kind: string, target_id: string, x: Partial<Log> = {}): Log => ({
  id: crypto.randomUUID(), at: new Date().toISOString(), actor: "d00e5a11", role: "admin", action, target_kind, target_id, reason: "", before: null, after: null, extra: {}, via: "console", group, ...x });
const audit: Log[] = [
  entry("app", "settings.update", "config", "home", { at: iso(0.6), before: { headline_sp: 21 }, after: { headline_sp: 23 } }),
  entry("content", "moderation.remove", "community", "c1", { at: iso(3), actor: "9e1f22aa", role: "moderator", reason: "spam", before: "active", after: "removed" }),
  entry("app", "settings.update", "config", "switches", { at: iso(3.2), reason: "Testing starts", before: { premium_gate: false }, after: { premium_gate: true } }),
  entry("staff", "staff.grant", "user", "9e1f22aa33", { at: iso(4), after: "moderator" }),
  entry("app", "job.rollup", "usage_rollup", "20261221", { at: iso(0.3), actor: "scheduler", role: "system", via: "job" }),
];
const log = (...a: Parameters<typeof entry>) => audit.unshift(entry(...a));

const BACKS: Settings["backgrounds"] = {
  you_on: true, you_moves: true, you_count: 160, you_size: 20, you_ink: 22, you_icons: BACK_ICONS.map((x) => x[0]).join(","), you_beam: true, you_speed: 100, you_push: 100, you_tint: "ink", you_hex: "#F5B83D",
  globe_on: true, globe_moves: true, globe_size: 41, globe_dots: 3800, globe_stars: 300, globe_ink: 72, globe_spin: 100, globe_beams: 3, globe_speed: 100, globe_tint: "ink", globe_hex: "#F5B83D",
  you_pic: "", you_fade: 25, globe_pic: "", globe_fade: 25, space_on: false, space_moves: true, space_pic: "", space_fade: 25,
};
const settings: Settings = {
  moderation: { auto_hide_reports: 5, new_account_days: 30, strict_after_strikes: 2, communities_total: 3,
    limits_new: { publication: 100, note: 10, comment: 20, report: 10 }, limits_old: { publication: 300, note: 30, comment: 60, report: 30 } },
  switches: { usage_paused: false, publishing_paused: false, premium_gate: true },
  home: {hashtag_filter: true, page_size: 20, pages: 3, preload: 4, pull_refresh: true, pull_dp: 60, hide_head: true, hide_after_dp: 60, show_again_dp: 4, keyword_chips: true, edge_dots: false, lit_by: "visible", led_colours: true, chip_sp: 9, chip_opacity: 42, chip_lit_scale: 108, side_dp: 32, gap_dp: 14, card_pad_dp: 18, corner_dp: 22, headline_sp: 23, desc_lines: 4, card_min_dp: 0, focus_border: true, show_source: true, show_date: true, show_verified: true, show_pinned: true, show_type_tag: true, show_file_size: true, show_reason: false, mark_keywords: false, show_bookmark: true, show_counts: true, show_char_count: false, show_end: true, post_box: "lines", show_useful: true, show_repost: true, fx_on: true, fx_particles: 14, fx_speed: 100, fx_tint: "ink", fx_hex: "#F5B83D", file_dots: true, icons_on: true, icons_every_ms: 1800, icons_colors: "color", icon_set: FIRST_ICONS, name_hold_s: 7},
  motion: { type_on: true, type_lps: 45, type_max_ms: 1800, plane_ms: 900, plane_close_ms: 900, hide_btn_ms: 2000, space_lines: true,
    row_delay_ms: 55, details_ms: 380, delete_hold_ms: 2000, tag_drift_s: 14 },
  files: { expand_in_space: true, show_opened: true, show_keywords: true, show_top_word: true, show_picture_text: true },
  chat: { text_sp: 14, spotlight: true, source_line: true },
  access: { preview_posts: 20 },
  backgrounds: BACKS, backgrounds_first: BACKS,
  brand: { ...BRAND, old_name: BRAND.name, old_view: BRAND.view, old_path: BRAND.path, old_word_view: BRAND.word_view, old_word_path: BRAND.word_path },
  legal: { privacy: "# Your own files\nFiles you add to My Space stay on your phone.", terms: "# Using {name}\nUse it lawfully and be kind to other people.", company: "", contact_email: "", law_state: "", effective: "" },
  bounds: { auto_hide_reports: [2, 100], new_account_days: [0, 365], strict_after_strikes: [1, 50], limit: [0, 1000],
    page_size: [5, 50], pages: [1, 10], preload: [1, 15], pull_dp: [30, 150], hide_after_dp: [0, 300], show_again_dp: [0, 60],
    chip_sp: [7, 14], chip_opacity: [10, 100], chip_lit_scale: [100, 130], side_dp: [0, 48], gap_dp: [0, 40], card_pad_dp: [6, 32],
    corner_dp: [0, 40], desc_lines: [0, 12], card_min_dp: [0, 600], fx_particles: [0, 30], fx_speed: [50, 200], icons_every_ms: [600, 10000], name_hold_s: [3, 60],
    type_lps: [10, 120], type_max_ms: [500, 5000], plane_ms: [300, 3000], plane_close_ms: [0, 3000], hide_btn_ms: [500, 10000],
    row_delay_ms: [0, 120], details_ms: [150, 700], delete_hold_ms: [1000, 3000], tag_drift_s: [6, 30], text_sp: [12, 18],
    you_count: [20, 200], you_size: [12, 32], you_ink: [8, 35], you_speed: [40, 200], you_push: [0, 200], globe_size: [25, 48], globe_dots: [1500, 5000],
    globe_stars: [0, 500], globe_ink: [30, 85], globe_spin: [0, 300], globe_beams: [0, 6], globe_speed: [40, 200], you_fade: [5, 40], globe_fade: [5, 40], space_fade: [5, 40],
    headline_sp: [16, 28], communities_total: [1, 100], preview_posts: [10, 30] },
  editable: true,
  info: { usage_retention_days: 90, audit_retention_days: 365, removed_hold_days: 30, ga4_forwarding: true, ga4_platforms: ["windows"], platforms: ["android", "ios", "windows"], appcheck_mode: "enforce" },
};


const uploads: (Partial<Uploaded> & { id: string; name: string })[] = [];
let staff = [
  { uid: "d00e5a11b2c3", email: "owner@example.com", role: "admin", active: true, granted_at: iso(30), granted_by: "cli", revoked_at: null },
  { uid: "9e1f22aa33", email: "moderator@example.com", role: "moderator", active: true, granted_at: iso(4), granted_by: "d00e5a11", revoked_at: null },
];
let sent: OfficialPost[] = [
  { id: "op1", title: "How to ask a file a question", kind: "text", status: "ready", published_at: iso(1), community_name: "folenzo guides" },
  { id: "op2", title: "What folenzo can read", kind: "file", mime: PDF, status: "ready", published_at: iso(13), community_name: "folenzo guides" }];
const tag = (name: string, kind: string, uses: number, x: { pinned?: boolean; hidden?: boolean } = {}) =>
  ({ id: name.replaceAll(" ", "-"), tag: name, kind, uses, pinned: !!x.pinned, hidden: !!x.hidden, last_used: iso(1) });
const hashtags = [
  tag("scholarships", "government", 1503, { pinned: true }), tag("jee mains", "coaching", 1204), tag("neet", "coaching", 990), tag("water supply", "government", 318),
  tag("admissions", "school", 842, { pinned: true }), tag("exam timetable", "school", 611), tag("ncert", "books", 512), tag("monsoon advisory", "society", 305),
  tag("central limit theorem", "books", 96), tag("free pdf download", "other", 44, { hidden: true }),
];

const hashtagList = [{ name: "Kinds of post", tags: ["code pin", "article"] }, { name: "Kinds of work", tags: ["stories", "study notes", "games"] }, { name: "Subjects", tags: ["science", "technology", "code", "nature"] }, { name: "Farming and nature", tags: ["forests", "monsoon", "rivers"] }];
const words = [["mangroves", 14, 6], ["college fest", 0, 9], ["water cycle", 7, 0], ["kettle", 5, 0], ["tara comics", 0, 3], ["parking", 3, 1]].map(([t, posts, typed]) =>
  ({ id: String(t).replaceAll(" ", "-"), tag: String(t), posts: Number(posts), typed: Number(typed), last: iso(1), state: "open" }));

function match(m: Match) {
  const pool = usable().filter((u) => u.role !== "admin"), ok = (u: U) => has(u) !== m.on;
  if (m.by === "name") return { people: pool.filter((u) => ok(u) && `${u.name} ${u.username}`.toLowerCase().includes(m.q!.toLowerCase())).slice(0, m.limit).map(brief), matches: 0, already: 0, missing: [] };
  if (m.by === "list") {
    const people: Person[] = [], missing: string[] = [];
    let already = 0;
    for (const x of m.list!) {
      const u = pool.find((y) => y.username === x.toLowerCase() || `${y.username}@example.com` === x.toLowerCase());
      if (!u) missing.push(x); else if (ok(u)) people.push(brief(u)); else already++;
    }
    return { people, matches: people.length, already, missing };
  }
  const mix = (u: U) => [...u.uid].reduce((h, c) => Math.imul(h ^ c.charCodeAt(0), 16777619) >>> 0, (m.seed ?? 1) * 7919);
  const by = { new: (u: U) => u.day, old: (u: U) => -u.day, active: (u: U) => u.seen, random: mix }[m.order!];
  const L = pool.filter((u) => ok(u) && (!m.place || u.place === m.place) && (m.joined_days == null || u.day < m.joined_days)
    && (!m.did || (m.did === "week" ? u.seen < 7 : m.did === "files" ? u.space!.files > 0 : u.details_given)));
  return { people: L.sort((a, b) => by(a) - by(b)).slice(0, m.limit).map(brief), matches: L.length, already: 0, missing: [] };
}
const undos = new Map<string, () => void>();
function undoable(run: () => void) {
  const g = structuredClone(groups), u = users.map((x) => x.access), id = crypto.randomUUID();
  undos.set(id, () => { groups = g; users.forEach((x, i) => { x.access = u[i]!; }); });
  run();
  return { undo: id };
}
function setOne(uids: string[], on: boolean) {
  users.filter((u) => uids.includes(u.uid)).forEach((u) => { u.access = on; });
  if (!on) groups.forEach((g) => { if (g.community) g.uids = g.uids.filter((x) => !uids.includes(x)); });
}
function installs(n: number): Installs {
  const by = users.filter((u) => u.came_by);
  return {
    code: { url: "https://example.com/get", total: by.length, in_range: by.filter((u) => u.day < n).length },
    series: days(n).map((day, i) => ({ day, count: by.filter((u) => u.day === n - 1 - i).length })),
    places: [...new Set(by.map((u) => u.place!))].map((place) => ({ place, count: by.filter((u) => u.place === place).length })).sort((a, b) => b.count - a.count),
  };
}
function moderate(b: { target: string; id: string; action: string; reason_code: string; note: string }) {
  const closed = reports.filter((r) => r.id === b.id).reduce((t, r) => t + r.count, 0);
  if (b.action === "verify" || b.action === "unverify") communities = communities.map((c) => (c.id === b.id ? { ...c, verified: b.action === "verify" } : c));
  else {
    reports = reports.filter((r) => r.id !== b.id);
    const gone = b.action === "remove", x = { removed_at: gone ? iso(0) : null, removed_reason: gone ? b.reason_code : null };
    if (b.target === "publication") publications = publications.map((p) => (p.id === b.id ? { ...p, ...x, status: gone ? "removed" : "ready" } : p));
    if (b.target === "community") communities = communities.map((c) => (c.id === b.id ? { ...c, ...x, status: gone ? "removed" : "active" } : c));
  }
  log("content", `moderation.${b.action}`, b.target, b.id, { reason: b.note ? `${b.reason_code}: ${b.note}` : b.reason_code });
  return { status: "ok", reports_closed: closed };
}

// ------------------------------------------------------------------ the charts, for a folenzo with a million posts (?size=small: a new one)
const small = () => new URLSearchParams(location.search).get("size") === "small";
const TYPE_SHARE = { article: 0.24, code: 0.2, pdf: 0.22, picture: 0.19, word: 0.06, slides: 0.05, text: 0.035, other: 0.005 } as const;
const STATE_SHARE = { ready: 1, waiting: 0.000007, hidden: 0.0011, removed: 0.0128 } as const;
const TAG_GROUPS: [string, number, string[]][] = [
  ["Subjects", 412_000, ["science", "maths", "technology", "code", "history", "nature", "health", "languages", "geography", "economics", "law", "music"]],
  ["Kinds of post", 318_000, ["article", "code pin"]], ["Kinds of work", 287_000, ["study notes", "stories", "art", "games", "poems", "comics", "books", "recipes", "photos", "songs"]],
  ["Studying and teaching", 176_000, ["class notes", "homework", "exam papers", "syllabus", "lecture notes", "lesson plans", "flashcards", "study guides"]],
  ["Code and computers", 148_000, ["javascript", "python", "web pages", "algorithms", "databases", "android", "css", "kotlin"]], ["Art and drawing", 97_000, ["sketches", "portraits", "doodles", "digital art", "watercolour"]],
  ["Science", 91_000, ["physics", "biology", "chemistry", "astronomy", "botany"]], ["Food", 64_000, ["cooking", "baking", "cakes", "bread"]], ["Stories and genres", 58_000, ["fiction", "fantasy", "mystery", "science fiction"]],
  ["Business and work", 44_000, ["startups", "small business", "freelancing"]], ["Health and wellbeing", 39_000, ["fitness", "exercise", "yoga"]], ["Travel and places", 31_000, ["travel guides", "road trips", "itineraries"]],
  ["Sports and games", 27_000, ["cricket", "football", "chess"]], ["History and society", 22_000, ["world history", "ancient history"]], ["Culture and belief", 17_000, ["festivals", "diwali"]],
  ["People’s own", 36_000, ["monsoon diaries", "block 12", "tara comics", "blue hour"]], ["Money", 12_000, ["budgeting", "investing"]], ["Everyday life", 9_000, ["cleaning", "gardening"]]];
const part = (i: number, n: number) => (n - i) ** 1.6 / Array.from({ length: n }, (_, k) => (k + 1) ** 1.6).reduce((t, x) => t + x, 0);
const tagGroups = () => TAG_GROUPS.slice(0, small() ? 4 : 99).map(([name, uses, tags]) => {
  const n = small() ? Math.round(uses / 40_000) : uses;
  const L = tags.map((tag, i) => ({ id: tag.replaceAll(" ", "-"), tag, uses: Math.round(n * part(i, tags.length)), pinned: name === "Subjects" && i < 2, hidden: false })).filter((t) => t.uses);
  return { name, uses: n, count: small() ? L.length : L.length * 6 + (L.length % 5), tags: L };
});
/** The share of all posts that fall in these days, more of them lately. 0 is today. */
const within = (from: number, to: number) => { let t = 0; for (let d = from; d <= to; d++) t += small() ? (d < 12 ? 1 / 12 : 0) : 0.0042 * Math.exp(-d / 238) * (1 + 0.22 * Math.sin(d * 0.9) + 0.1 * Math.sin(d * 2.3)); return t; };
const agoOf = (d: string) => Math.round((Date.parse(`${iso(0).slice(0, 10)}T00:00Z`) - Date.parse(`${d.slice(0, 4)}-${d.slice(4, 6)}-${d.slice(6)}T00:00Z`)) / 86400000);
const lean = (type: string, tag: string) => (tag === "article" ? Number(type === "article") : tag === "code pin" ? Number(type === "code") : 0.6 + (([...type + tag].reduce((h, c) => (h * 31 + c.charCodeAt(0)) % 97, 7)) / 97) * 0.8);
function postStats(q: URLSearchParams): PostStats {
  const all = small() ? 40 : 1_284_310, g = (k: string) => q.get(k) ?? "", n = Number(q.get("days") ?? 30), types = Object.keys(TYPE_SHARE) as PostType[], tags = tagGroups().flatMap((x) => x.tags);
  const count = (type: string, tag: string, state: string, from = 0, to = 9999, whole = !g("first") && from === 0 && to === 9999): number => {
    const uses = tag ? (tags.find((t) => t.tag === tag)?.uses ?? 40) / (small() ? 40 : 1_284_310) : 1, norm = tag ? types.reduce((t, x) => t + TYPE_SHARE[x] * lean(x, tag), 0) : 1;
    const mix = type ? TYPE_SHARE[type as "pdf"] * (tag ? lean(type, tag) / norm : 1) : 1;
    return Math.round(all * uses * mix * (small() && state !== "ready" ? 0.03 : STATE_SHARE[state as "ready"]) * (whole ? 1 : within(from, to)));
  };
  const a = g("first") ? agoOf(g("last")) : 0, b = g("first") ? agoOf(g("first")) : 9999, state = (g("status") || "ready") as PostState, at = (t: string, h: string, s: string) => count(t, h, s, a, b);
  const width = n > 31 ? 7 : 1, steps = Math.ceil(n / width), at0 = (d: number) => iso(d).slice(0, 10).replaceAll("-", "");
  return {
    at: iso(0), total: at(g("type"), g("hashtag"), state), before: count(g("type"), g("hashtag"), state, steps * width, 2 * steps * width - 1, false),
    states: { ready: at(g("type"), g("hashtag"), "ready"), waiting: at(g("type"), g("hashtag"), "waiting"), hidden: at(g("type"), g("hashtag"), "hidden"), removed: at(g("type"), g("hashtag"), "removed") },
    types: types.map((type) => ({ type, count: at(type, g("hashtag"), state) })),
    days: Array.from({ length: steps }, (_, i) => { const end = (steps - 1 - i) * width; return { first: at0(end + width - 1), last: at0(end), count: count(g("type"), g("hashtag"), state, end, end + width - 1, false) }; }),
    hashtags: tags.map((t) => ({ tag: t.tag, count: at(g("type"), t.tag, state) })).filter((t) => t.count).sort((x, y) => y.count - x.count).slice(0, 12),
  };
}
const TITLES: Record<string, string[]> = {
  article: ["Why the river turned east", "A year without a car", "How bees find home", "Notes from a night market"], code: ["Tide clock", "Colour mixer", "Orbit of the moons", "Sorting, step by step"],
  pdf: ["Trigonometry in ten pages", "Field guide to local birds", "Reading a balance sheet", "Lab manual, second term"], picture: ["Fog over the harbour", "Study of hands", "Old tram depot"],
  word: ["Lesson plan, week 6", "Short stories, draft 2"], slides: ["The water cycle", "Photosynthesis for class 8"], text: ["Packing list", "Lyrics, first version"] };
const MIME: Record<string, string> = { article: "text/plain", code: "text/html", pdf: PDF, picture: "image/webp", word: "application/vnd.openxmlformats-officedocument.wordprocessingml.document", slides: "application/vnd.openxmlformats-officedocument.presentationml.presentation", text: "text/markdown" };
/** Made-up posts for a choice, as many as the chart says, 50 at a time. */
function sample(q: URLSearchParams) {
  const from = Number(q.get("cursor") ?? 0), total = postStats(q).total, one = q.get("type"), kinds = one ? [one] : Object.keys(TITLES), start = q.get("first") ? agoOf(q.get("last")!) : 0;
  const items = Array.from({ length: Math.min(50, total - from) }, (_, k) => {
    const i = from + k, t = kinds[i % kinds.length]!, names = TITLES[t]!, u = users[20 + (i * 7) % 120]!;
    return publication(`s${i}`, names[Math.floor(i / kinds.length) % names.length]!, ["o1", "c2", "c3", "c9"][i % 4]!, start + 0.02 + i * 0.013, {
      kind: t === "article" ? "text" : "file", mime: MIME[t]!, status: q.get("status") || "ready", author: u.uid.slice(0, 8), author_uid: u.uid, author_name: u.name, opened: (i * 37) % 420, useful: (i * 11) % 60, reports: i % 9 === 4 ? 1 : 0 });
  });
  return { items, next: from + 50 < total ? String(from + 50) : null };
}
/** Each made-up person stands for this many in the numbers. */
const crowd = () => (small() ? 1 : 523);
const peopleStats = () => {
  const by = (f: (u: U) => boolean) => users.filter(f).length * crowd(), places = [...new Set(users.map((u) => u.place ?? ""))];
  return { at: iso(0), total: users.length * crowd(), read: users.length * crowd(), strikes: by((u) => u.strikes > 0), details: by((u) => !!u.details_given), came_by_code: by((u) => !!u.came_by),
    places: places.map((place) => ({ place, count: by((u) => (u.place ?? "") === place) })).sort((x, y) => y.count - x.count) };
};
const KIND_COUNT = { school: 3120, coaching: 1840, books: 1410, club: 1265, society: 890, residents: 612, company: 540, government: 118, other: 455 } as const;
function communityStats() {
  const up = communities.filter((c) => c.status === "active"), of = (k: string) => (small() ? up.filter((c) => c.kind === k).length : KIND_COUNT[k as "school"]);
  const kinds = (Object.keys(KIND_COUNT) as (keyof typeof KIND_COUNT)[]).map((kind) => ({ kind, count: of(kind) }));
  return { at: iso(0), total: kinds.reduce((t, k) => t + k.count, 0), kinds, verified: small() ? up.filter((c) => c.verified).length : 384, hidden: small() ? 0 : 12, removed: small() ? 1 : 207, follows: small() ? 566 : 418_220,
    top: [...up].sort((x, y) => y.followers - x.followers).map(({ id, name, handle, followers, publications: p }) => ({ id, name, handle, followers, publications: p })) };
}

export async function demoFetch(method: string, path: string, body?: unknown): Promise<Response> {
  await new Promise((r) => setTimeout(r, 80));
  const [p = "", query] = path.split("?");
  const q = new URLSearchParams(query), at = p.split("/").slice(1), b = body as never;
  const json = (d: unknown, status = 200) => new Response(JSON.stringify(d), { status, headers: { "Content-Type": "application/json" } });
  const as = new URLSearchParams(location.search).get("as"), pen = as === "writer", mod = as === "moderator" || pen;
  if (pen && at[0] !== "me" && at[0] !== "official" && p !== "/hashtags/list") return json({ detail: "This isn’t open to writers." }, 403);
  const live = new URLSearchParams(location.search).get("google") !== "off";
  const text = (q.get("q") ?? "").toLowerCase(), page = <T,>(items: T[]) => json({ items, next: null, total: items.length });
  if (mod && ["users", "access", "installs", "staff", "capacity", "speed"].includes(at[0]!)) return json({ detail: "Only admins can do this." }, 403);
  if (method === "GET") switch (at[0]) {
    case "me": return json(pen ? { uid: "77c0de1a22", email: "writer@example.com", name: "Demo Writer", role: "writer" } : mod ? { uid: "9e1f22aa33", email: "moderator@example.com", name: "Demo Moderator", role: "moderator" } : { uid: "d00e5a11b2c3", email: "owner@example.com", name: "Demo Admin", role: "admin" });
    case "overview": return json(overview(q));
    case "audience": return json({ days: Number(q.get("days")), small: 5, accounts: { total: users.length * crowd(), disabled: users.filter((u) => u.disabled).length * crowd(), new_in_range: users.filter((u) => u.day < Number(q.get("days"))).length * crowd(), signups: days(Number(q.get("days"))).map((day, i, L) => ({ day, count: users.filter((u) => u.day === L.length - 1 - i).length * crowd() })) },
      questions_per_person: { people: 61, buckets: [{ label: "1 to 5", people: 31 }, { label: "6 to 20", people: 22 }, { label: "Over 20", people: 8 }], median: 5, average: 9 },
      ga4: { connected: true, people: 140, sessions: 900, countries: [{ country: "India", people: 131 }, { country: "Other", people: 9 }], minutes_per_person: 34, minutes_per_session: 5 } });
    case "stats": {
      if (at[1] === "posts") return json(postStats(q));
      if (at[1] === "communities") return json(communityStats());
      if (at[1] === "people") return mod ? json({ detail: "Only admins can do this." }, 403) : json(peopleStats());
      const groups = tagGroups().sort((x, y) => y.uses - x.uses), used = groups.reduce((t, x) => t + x.count, 0);
      return json({ at: iso(0), used, read: used, pinned: 2, hidden: 1, words: words.filter((w) => w.state === "open").length, groups });
    }
    case "content": return json({ totals: { communities: 3, publications: 59, follows: 566, saves: 41, reactions: 96, space: users.reduce((t, u) => { for (const k of Object.keys(t) as (keyof typeof t)[]) t[k] += u.space![k]; return t; }, { files: 0, pages: 0, words: 0, pictures: 0, tables: 0, topics: 0 }) } });
    case "reports": return json({ items: reports });
    case "removal-requests": return json({ items: requests });
    case "waiting-files": return json({ items: waitingFiles });
    case "alarms": return mod ? json({ detail: "Only admins can do this." }, 403) : json({ items: alarms });
    case "ticks": return json({ items: q.get("show") === "on" ? ticked : asking });
    case "capacity": return json(capacity(live));
    case "speed": return json(speed(live, Number(q.get("days"))));
    case "installs": return json(installs(Number(q.get("days"))));
    case "settings": return json({ ...settings, editable: !mod });
    case "backgrounds": return json({ items: uploads.filter((x) => x.light && x.dark).reverse() });
    case "staff": return json({ items: staff });
    case "official": return at[1] === "publications" ? page(sent) : json({ items: communities.filter((c) => c.owner === "folenzo-" && c.status !== "removed").sort((a, b) => a.name.localeCompare(b.name)), me: mod ? null : { name: "Demo Admin", username: "demo.admin" } });
    case "publications": return json({ kind: "text", title: "Sample", text: "Read chapters 3 and 4. Solve exercise 4.2." });
    case "audit": return page(audit.filter((e) => (!q.get("group") || e.group === q.get("group")) && (!mod || e.actor === "9e1f22aa")));
    case "hashtags": {
      if (at[1] === "list") return json({ groups: hashtagList });
      if (at[1] === "backlog") return json({ items: words.filter((w) => w.state === (q.get("show") ?? "open")), editable: !mod });
      const kind = q.get("kind"), show = q.get("show");
      const items = hashtags.filter((t) => (kind === "all" || t.kind === kind) && (show === "all" || (show === "pinned" ? t.pinned : t.hidden)) && t.tag.replaceAll(" ", "").startsWith(text.replaceAll(" ", "")));
      return json({ items, total: items.length, editable: !mod });
    }
    case "library": {
      const status = q.get("status"), tick = q.get("tick");
      if (at[1] === "publications" && (q.get("type") || q.get("hashtag") || q.get("first") || (status && !text))) return json(sample(q));
      if (at[1] === "publications") return page(publications.filter((x) => (!status || x.status === status) && `${x.title} ${x.community_name}`.toLowerCase().includes(text)));
      return page(communities.filter((c) => (!q.get("ours") || c.owner === "folenzo-") && (!status || c.status === status) && (!q.get("kind") || (c.kind === q.get("kind") && c.status === "active")) && `${c.name} ${c.handle}`.toLowerCase().includes(text)
        && (!tick || (tick === "verified" ? c.verified : !c.verified && c.status === "active" && !!c.check?.proof && !later.has(c.id)))));
    }
    case "users": {
      if (at[1]) { const u = users.find((x) => x.uid === at[1]); return u ? json({ ...full(u), tick: { on: ticked.some((x) => x.uid === u.uid), asked: asking.filter((x) => x.uid === u.uid).map((x) => ({ say: x.say, proof: x.proof, at: x.at!, later: false }))[0] ?? null } }) : json({ detail: "This account no longer exists." }, 404); }
      const show = q.get("show"), size = 50, from = Number(q.get("cursor") ?? 0);
      const L = users.map(full).filter((u) => `${u.name} ${u.username} ${u.username}@example.com`.toLowerCase().includes(text)
        && (!show || (show === "community" ? u.community : show === "none" ? !u.community && !u.disabled : show === "off" ? u.disabled : show === "strikes" ? u.strikes > 0 : !u.details_given)) && (!q.get("place") || u.place === q.get("place")));
      L.sort((x, y) => y.created_at!.localeCompare(x.created_at!));
      return json({ items: L.slice(from, from + size), next: L.length > from + size ? String(from + size) : null, total: L.length * (text ? 1 : crowd()) });
    }
    case "access":
      if (at[1] === "options") return json({ places: [...new Set(users.map((u) => u.place!).filter(Boolean))].sort(), accounts: usable().length, in_community: usable().filter((u) => has(u)).length });
      if (at[2]) { const g = groups.find((x) => x.id === at[2]); return g ? json({ ...groupOut(g), people: users.filter((u) => g.uids.includes(u.uid)).map(brief) }) : json({ detail: "This group no longer exists." }, 404); }
      return json({ items: groups.map(groupOut) });
  }
  if (at[0] === "removal-requests") {
    const { decision, note } = b as { decision: string; note: string }, r = requests.find((x) => x.id === at[1]);
    if (!r) return json({ detail: "somebody already decided this one" }, 409);
    requests = requests.filter((x) => x !== r);
    if (decision === "removed" && r.publication_id) publications = publications.map((x) => (x.id === r.publication_id ? { ...x, status: "removed" } : x));
    log("content", `request.${decision}`, "request", r.id, { reason: note });
    return json({ ok: true });
  }
  if (p === "/moderation/hide") { const { id, target } = b as { id: string; target: string }; reports = reports.map((r) => (r.id === id ? { ...r, status: "hidden" } : r)); publications = publications.map((x) => (x.id === id ? { ...x, status: "hidden" } : x)); log("content", "moderation.hide", target, id); return json({ ok: true }); }
  if (at[0] === "ticks") {
    const { decision } = b as { decision: string }, uid = at[1]!, u = users.find((x) => x.uid === uid)!, was = asking.find((x) => x.uid === uid);
    asking = asking.filter((x) => x.uid !== uid);
    if (decision === "give") ticked.push(was ?? tickRow(u, 0, ""));
    if (decision === "take") ticked = ticked.filter((x) => x.uid !== uid);
    log("content", `tick.${decision}`, "user", uid);
    return json({ ok: true });
  }
  if (p === "/official/bring") return json({ items: [] });
  if (p === "/official/hashtags") return json({ items: q.get("mime") === "text/html" ? ["technology", "code", "planets", "science", "games", "web pages"] : ["science", "rivers", "nature", "monsoon", "articles"] });
  if (p === "/moderation") return json(moderate(b));
  if (at[0] === "waiting-files") {
    const x = b as { decision: string; note?: string };
    waitingFiles = waitingFiles.filter((f) => f.id !== at[1]);
    log("content", x.decision === "post" ? "review.post" : "moderation.remove", "publication", at[1]!, { reason: x.note ?? "" });
    return json({ ok: true });
  }
  if (at[0] === "alarms") {
    const a = alarms.find((y) => y.id === at[1]), attack = (b as { decision: string }).decision === "attack";
    alarms = alarms.filter((y) => y !== a);
    if (attack) users.filter((u) => u.uid === a?.poster_uid).forEach((u) => { u.disabled = true; });
    log("content", attack ? "alarm.attack" : "alarm.false", "publication", at[1]!);
    return json({ ok: true });
  }
  if (at[3] === "tick-later") { later.add(at[2]!); return json({ ok: true }); }
  if (p === "/access/match") return json(match(b));
  if (p === "/access/undo") { undos.get((b as { undo: string }).undo)?.(); return json({ ok: true }); }
  if (p === "/access/apply") {
    const x = b as { on: boolean; uids: string[]; group?: string; new_group?: string };
    log("people", "user.access", "user", x.uids[0]!, { after: x.on });
    return json(undoable(() => {
      if (x.new_group) groups.push({ id: crypto.randomUUID(), name: x.new_group, count: 0, community: true, uids: x.uids });
      else if (x.group) { const g = groups.find((y) => y.id === x.group)!; if (!g.community) setOne(x.uids, true); g.uids = [...new Set([...g.uids, ...x.uids])]; }
      else setOne(x.uids, x.on);
    }));
  }
  if (at[0] === "access" && at[1] === "groups") {
    const g = groups.find((x) => x.id === at[2])!, x = (b ?? {}) as { community?: boolean; remove_uids?: string[] };
    if (method === "DELETE") return json(undoable(() => { groups = groups.filter((y) => y !== g); }));
    return json(undoable(() => {
      if (x.remove_uids) g.uids = g.uids.filter((u) => !x.remove_uids!.includes(u));
      if (x.community !== undefined) { g.community = x.community; if (!x.community) users.filter((u) => g.uids.includes(u.uid)).forEach((u) => { u.access = false; }); }
    }));
  }
  if (at[0] === "backgrounds") {
    if (method === "POST") { const id = crypto.randomUUID().replaceAll("-", "").slice(0, 20); uploads.push({ id, name: (b as { name: string }).name, at: iso(0) }); return json({ id }); }
    const data = b as ArrayBuffer, x = uploads.find((u) => u.id === at[1])!, film = new TextDecoder().decode(data.slice(4, 8)) === "ftyp";
    x.kind = film ? "moving" : "still"; x[at[2] as "light"] = { url: URL.createObjectURL(new Blob([data], { type: film ? "video/mp4" : "" })), wide: 1440, high: 3200, size: data.byteLength };
    return json({ ok: true, ready: !!(x.light && x.dark), kind: x.kind });
  }
  if (p === "/settings") {
    const { reason, ...sections } = b as Partial<Settings> & { reason?: string };
    for (const [k, sent] of Object.entries(sections)) {
      const was = settings.brand;
      const v = k === "brand" ? { ...(sent as Settings["brand"]), old_name: was.name, old_view: was.view, old_path: was.path, old_word_view: was.word_view, old_word_path: was.word_path } : sent;
      log("app", "settings.update", "config", k, { reason, before: settings[k as "home"], after: v }); Object.assign(settings, { [k]: v }); }
    return json({ ok: true, changed: Object.keys(sections) });
  }
  if (at[0] === "hashtags" && at[1] === "backlog") { const w = words.find((x) => x.id === at[2])!, d = b as { group?: string; state?: string }; w.state = d.group ? "added" : d.state!; return json({ ok: true }); }
  if (at[0] === "hashtags") { const t = hashtags.find((x) => x.id === decodeURIComponent(at[1]!))!; Object.assign(t, b); return json({ ok: true }); }
  if (at[0] === "staff") {
    if (method === "DELETE") staff = staff.filter((s) => s.uid !== at[1]);
    else staff = [...staff, { uid: crypto.randomUUID(), active: true, granted_at: iso(0), granted_by: "d00e5a11", revoked_at: null, ...(b as { email: string; role: string }) }];
    return json({ ok: true });
  }
  if (at[0] === "users") {
    const u = users.find((x) => x.uid === at[1])!;
    log("people", at[2] ? `user.${at.slice(2).join("_").replace("-", "_")}` : "user.delete", "user", u.uid, { reason: (b as { reason: string }).reason });
    if (method === "DELETE") users = users.filter((x) => x !== u);
    if (at[2] === "disable" || at[2] === "enable") u.disabled = at[2] === "disable";
    if (at[2] === "strikes") u.strikes = 0;
    return json({ ok: true, email: `${u.username}@example.com` });
  }
  if (p === "/official/communities") {
    const c = b as { name: string; kind: string; description: string }, plain = (t: string) => t.toLowerCase().replace(/[^\p{L}\p{N}]/gu, "");
    if (communities.some((x) => x.status !== "removed" && plain(x.name) === plain(c.name))) return json({ detail: "another community has this name, choose a different one" }, 409);
    const made = ours(crypto.randomUUID(), c.name, c.kind, { description: c.description });
    communities.unshift(made);
    return json({ community: made }, 201);
  }
  if (at[0] === "official" && at.at(-1) === "publications") {
    const c = communities.find((x) => x.id === at[2]);
    if (c) c.publications++;
    const publication: OfficialPost = { id: crypto.randomUUID(), status: "ready", published_at: iso(0), ...(b as { title: string; kind: "file" | "text" }),
      ...(c ? { community_name: c.name } : { personal: true, community_handle: "demo.admin" }) };
    sent.unshift(publication);
    return json({ publication });
  }
  if (method === "DELETE" && at[0] === "official") { sent = sent.map((x) => (x.id === at[2] ? { ...x, status: "removed" } : x)); return json({ ok: true }); }
  if (at[0] === "official" && at[1] === "publications") return json(at[3] === "publish" ? { publication: sent.find((x) => x.id === at[2]) } : { ok: true });
  return json({ detail: "The sample server doesn’t do this." }, 404);
}
