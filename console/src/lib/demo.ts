// Made-up data for working on the console's look without a server (npm run dev with VITE_DEMO=1).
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

const reports = {
  items: [
    { target: "publication", id: "p1a2b3c4d5", count: 5, reasons: { copyright: 4, spam: 1 }, details: ["This is a scan of a paid textbook", "Copied from the publisher's site"], first_at: iso(2), last_at: iso(0.2), title: "Class 10 maths guide, all chapters", community: "Bright Minds Tuition", community_id: "c9", status: "hidden", verified: false, kind: "file", mime: "application/pdf", allow_saving: true, auto_hidden: true, owner: "a81f02c3", owner_strikes: 1 },
    { target: "community", id: "c7x", count: 2, reasons: { impersonation: 2 }, details: ["Pretends to be the school's official page"], first_at: iso(1), last_at: iso(0.5), title: "Greenfield Public School Official", community: "greenfield_official", community_id: "c7x", status: "active", verified: false, kind: null, mime: null, allow_saving: false, auto_hidden: false, owner: "5be1c0d9", owner_strikes: 0 },
    { target: "publication", id: "p9z8y7", count: 1, reasons: { privacy: 1 }, details: ["Has students' phone numbers on page 2"], first_at: iso(0.3), last_at: iso(0.3), title: "Sports day volunteer list", community: "Riverside Parents", community_id: "c3", status: "ready", verified: true, kind: "file", mime: "application/pdf", allow_saving: false, auto_hidden: false, owner: "0c44e1aa", owner_strikes: 0 },
  ],
};

const communities = {
  items: [
    { id: "c3", handle: "riverside_parents", name: "Riverside Parents", description: "", status: "active", verified: true, followers: 412, publications: 38, reports: 1, created_at: iso(80), removed_at: null, removed_reason: null, owner: "0c44e1aa", admins: 2 },
    { id: "c9", handle: "brightminds", name: "Bright Minds Tuition", description: "", status: "active", verified: false, followers: 96, publications: 12, reports: 5, created_at: iso(40), removed_at: null, removed_reason: null, owner: "a81f02c3", admins: 0 },
    { id: "c7x", handle: "greenfield_official", name: "Greenfield Public School Official", description: "", status: "active", verified: false, followers: 23, publications: 2, reports: 2, created_at: iso(6), removed_at: null, removed_reason: null, owner: "5be1c0d9", admins: 0 },
    { id: "c1", handle: "city_library_reads", name: "City Library Reads", description: "", status: "removed", verified: false, followers: 4, publications: 0, reports: 6, created_at: iso(30), removed_at: iso(3), removed_reason: "spam", owner: "77d0e2b1", admins: 0 },
  ],
  next: null,
};

const publications = {
  items: [
    { id: "dp1", title: "Term 2 exam timetable", kind: "file", mime: "application/pdf", size: 2100, status: "ready", community_id: "d1", community_handle: "maplewood_school", community_name: "Maplewood Public School", verified: true, reports: 0, allow_saving: true, created_at: iso(0.2), published_at: iso(0.2), removed_at: null, removed_reason: null, purge_after: null, purged_at: null, author: "dore-dem", demo: true, saves: 12, discussions: 3 },
    { id: "p1", title: "Term 2 fee schedule", kind: "file", mime: "application/pdf", size: 182000, status: "ready", community_id: "c3", community_handle: "riverside_parents", community_name: "Riverside Parents", verified: true, reports: 0, allow_saving: true, created_at: iso(1), published_at: iso(1), removed_at: null, removed_reason: null, purge_after: null, purged_at: null, author: "0c44e1aa" },
    { id: "p9z8y7", title: "Sports day volunteer list", kind: "file", mime: "application/pdf", size: 64000, status: "ready", community_id: "c3", community_handle: "riverside_parents", community_name: "Riverside Parents", verified: true, reports: 1, allow_saving: false, created_at: iso(2), published_at: iso(2), removed_at: null, removed_reason: null, purge_after: null, purged_at: null, author: "0c44e1aa" },
    { id: "p1a2b3c4d5", title: "Class 10 maths guide, all chapters", kind: "file", mime: "application/pdf", size: 9400000, status: "hidden", community_id: "c9", community_handle: "brightminds", community_name: "Bright Minds Tuition", verified: false, reports: 5, allow_saving: true, created_at: iso(3), published_at: iso(3), removed_at: null, removed_reason: null, purge_after: null, purged_at: null, author: "a81f02c3" },
    { id: "p4", title: "Holiday homework", kind: "text", mime: "text/plain", size: 900, status: "removed", community_id: "c1", community_handle: "city_library_reads", community_name: "City Library Reads", verified: false, reports: 6, allow_saving: false, created_at: iso(10), published_at: iso(10), removed_at: iso(3), removed_reason: "spam", purge_after: iso(-27), purged_at: null, author: "77d0e2b1" },
  ],
  next: null,
};

const users = {
  items: [
    { uid: "0c44e1aa91b2", email_masked: "r•••@gmail.com", providers: ["google.com"], created_at: iso(80), last_sign_in: iso(0.1), disabled: false, strikes: 0, role: null, exists: true, usage: { android: { app_version: "0.9.3", first_seen: iso(70), last_seen: iso(0.1) } } },
    { uid: "a81f02c3e4d5", email_masked: "b•••@outlook.com", providers: ["phone"], created_at: iso(40), last_sign_in: iso(1), disabled: false, strikes: 1, role: null, exists: true, usage: {} },
    { uid: "5be1c0d97a6f", email_masked: "", providers: ["phone"], created_at: iso(6), last_sign_in: iso(0.5), disabled: false, strikes: 0, role: null, exists: true, usage: { android: { app_version: "0.9.2", first_seen: iso(6), last_seen: iso(0.5) } } },
    { uid: "d00e5a11b2c3", email_masked: "m•••@gmail.com", providers: ["google.com"], created_at: iso(120), last_sign_in: iso(0), disabled: false, strikes: 0, role: "admin", exists: true, usage: { android: { app_version: "0.9.3", first_seen: iso(100), last_seen: iso(0) }, windows: { app_version: "0.2.1", first_seen: iso(20), last_seen: iso(2) } } },
  ],
  next: null,
};

const audit = {
  items: [
    { id: "a1", at: iso(0.05), actor: "d00e5a11", role: "admin", action: "publication.preview", target_kind: "publication", target_id: "p1a2b3c4d5", reason: "", before: null, after: null, extra: {}, via: "console" },
    { id: "a2", at: iso(0.9), actor: "9e1f22aa", role: "moderator", action: "moderation.remove", target_kind: "community", target_id: "c1", reason: "spam", before: "active", after: "removed", extra: { strike: true, reports_closed: 6 }, via: "console" },
    { id: "a3", at: iso(1.2), actor: "d00e5a11", role: "admin", action: "settings.update", target_kind: "config", target_id: "switches", reason: "maintenance window", before: null, after: null, extra: {}, via: "console" },
    { id: "a4", at: iso(2), actor: "d00e5a11", role: "admin", action: "staff.grant", target_kind: "user", target_id: "9e1f22aa33", reason: "", before: null, after: "moderator", extra: {}, via: "console" },
    { id: "a5", at: iso(2.1), actor: "scheduler", role: "system", action: "job.rollup", target_kind: "usage_rollup", target_id: "20261212", reason: "", before: null, after: null, extra: { days: 1 }, via: "job" },
  ],
  next: null,
};

const settings = {
  moderation: { auto_hide_reports: 5, new_account_days: 30, strict_after_strikes: 2, communities_total: 3,
    limits_new: { publication: 5, note: 10, comment: 20, report: 10 }, limits_old: { publication: 30, note: 30, comment: 60, report: 30 } },
  switches: { usage_paused: false, publishing_paused: false, premium_gate: false },
  home: {page_size: 20, pages: 3, preload: 4, pull_refresh: true, pull_dp: 60, hide_head: true, hide_after_dp: 60, show_again_dp: 4, keyword_chips: true, edge_dots: false, lit_by: "visible" as const, chip_sp: 9, chip_opacity: 42, chip_lit_scale: 108, side_dp: 32, gap_dp: 14, card_pad_dp: 18, corner_dp: 22, headline_sp: 21, title_sp: 17, body_sp: 13, desc_lines: 2, card_min_dp: 0, focus_border: true, show_source: true, show_date: true, show_verified: true, show_pinned: true, show_type_tag: true, show_file_size: true, show_card_keywords: false, show_reason: false, mark_keywords: false, show_file: false, show_bookmark: true, show_loved: false, show_ask: false, show_counts: true, show_char_count: false, show_end: true, double_tap_source: true, led_colours: true, panel_pad_dp: 12, tile_dp: 46, post_box: "lines" as const, show_useful: true, show_repost: true, fx_on: true, fx_particles: 14, fx_speed: 100, fx_tint: "ink" as const, fx_hex: "#F5B83D", file_dots: true},
  ink_button: { enabled: true, allow_usernames: ["greenreader"], style: "ink" as const, lite_on_low_end: true, open_ms: 520, close_ms: 340,
    easing: "0.16,1,0.3,1", lobes: 6, amp_dp: 16, rough_dp: 5, swirl_x10: 6, points: 32, size_dp: 50, margin_dp: 12, label: "AI", reveal_at: 70, fade_ms: 180, scramble_on: true, scramble_ms: 70 },
  motion: { type_on: true, type_lps: 45, type_max_ms: 1800, plane_ms: 900, plane_close_ms: 900, hide_btn_ms: 2000, space_lines: true,
    row_delay_ms: 55, details_ms: 380, delete_hold_ms: 2000, tag_drift_s: 14 },
  files: { expand_in_space: true, show_opened: true, show_keywords: true, show_top_word: true, show_picture_text: true },
  chat: { text_sp: 14, spotlight: true, source_line: true },
  access: { preview_posts: 20 },
  legal: { privacy: "# Your own files\nFiles you add to My Space stay on your phone.", terms: "# Using dore\nUse it lawfully and be kind to other people." },
  bounds: { auto_hide_reports: [2, 100], new_account_days: [0, 365], strict_after_strikes: [1, 50], limit: [0, 1000],
    page_size: [5, 50], pages: [1, 10], preload: [1, 15], pull_dp: [30, 150], hide_after_dp: [0, 300], show_again_dp: [0, 60],
    chip_sp: [7, 14], chip_opacity: [10, 100], chip_lit_scale: [100, 130], side_dp: [0, 48], gap_dp: [0, 40], card_pad_dp: [6, 32], panel_pad_dp: [6, 28], tile_dp: [32, 80],
    corner_dp: [0, 40], title_sp: [11, 30], body_sp: [9, 20], desc_lines: [0, 12], card_min_dp: [0, 600], fx_particles: [0, 30], fx_speed: [50, 200],
    open_ms: [200, 1200], close_ms: [150, 1000], lobes: [2, 12], amp_dp: [0, 40], rough_dp: [0, 14], swirl_x10: [0, 25], points: [16, 64],
    size_dp: [40, 60], margin_dp: [8, 24], reveal_at: [40, 100], fade_ms: [0, 400],
    scramble_ms: [30, 200], type_lps: [10, 120], type_max_ms: [500, 5000], plane_ms: [300, 3000], plane_close_ms: [0, 3000], hide_btn_ms: [500, 10000],
    row_delay_ms: [0, 120], details_ms: [150, 700], delete_hold_ms: [1000, 3000], tag_drift_s: [6, 30], text_sp: [12, 18],
    headline_sp: [16, 28], communities_total: [1, 10], preview_posts: [10, 30] },
  editable: true,
  info: { usage_retention_days: 90, audit_retention_days: 365, removed_hold_days: 30, ga4_forwarding: true, ga4_platforms: ["windows"], platforms: ["android", "ios", "windows"], appcheck_mode: "enforce" },
};

const staff = {
  items: [
    { uid: "d00e5a11b2c3", email: "owner@example.com", role: "admin", active: true, granted_at: iso(30), granted_by: "cli", revoked_at: null },
    { uid: "9e1f22aa33", email: "moderator@example.com", role: "moderator", active: true, granted_at: iso(2), granted_by: "d00e5a11", revoked_at: null },
  ],
};

let demoCounts = { communities: 59, publications: 311, handles: 59, follows: 466 };

const content = {
  totals: { communities: 63, publications: 318, follows: 472, saves: 41, reactions: 96, demo_communities: 59, demo_publications: 311 },
  top: [
    { id: "d1", name: "Maplewood Public School", handle: "maplewood_school", followers: 7, publications: 4, verified: true, demo: true },
    { id: "c3", name: "Riverside Parents", handle: "riverside_parents", followers: 6, publications: 38, verified: false, demo: false },
    { id: "d2", name: "Kestrel Heights Residents' Society", handle: "kestrel_heights", followers: 7, publications: 10, verified: true, demo: true },
  ],
};

const tag = (tag: string, kind: string, uses: number, extra: { pinned?: boolean; hidden?: boolean } = {}) =>
  ({ id: tag.replaceAll(" ", "-"), tag, kind, uses, kinds: { [kind]: uses }, pinned: !!extra.pinned, hidden: !!extra.hidden, last_used: "2026-12-18T09:00:00Z" });
const hashtags = [
  tag("scholarships", "other", 1503, { pinned: true }), tag("jee mains", "coaching", 1204), tag("neet", "coaching", 990),
  tag("hyderabad", "other", 880), tag("admissions", "school", 842, { pinned: true }), tag("exam timetable", "school", 611),
  tag("ncert", "books", 512), tag("monsoon advisory", "society", 305), tag("central limit theorem", "books", 96),
  tag("oceanofpdf", "books", 44, { hidden: true }),
];

export async function demoFetch(method: string, path: string, _body?: unknown): Promise<Response> {
  await new Promise((r) => setTimeout(r, 120));
  const [p, query] = path.split("?");
  const q = new URLSearchParams(query || "");
  const json = (d: unknown, status = 200) => new Response(JSON.stringify(d), { status, headers: { "Content-Type": "application/json" } });
  if (method === "POST" && p.startsWith("/demo/account/")) return json({ done: true, result: { linked: true }, counts: demoCounts });
  if (method === "POST" && p.startsWith("/demo/")) {
    demoCounts = p.endsWith("/remove") ? { communities: 0, publications: 0, handles: 0, follows: 0 } : { communities: 59, publications: 311, handles: 59, follows: 466 };
    return json({ done: true, counts: demoCounts });
  }
  if (method !== "GET") return json({ ok: true, status: "removed", reports_closed: 1, email: "person@example.com", mobile: "+910000000000", changed: [] });
  if (p === "/me") return json({ uid: "d00e5a11b2c3", email: "owner@example.com", name: "Demo Admin", role: "admin" });
  if (p === "/overview") return json(overview(q));
  if (p === "/reports") return json(reports);
  if (p === "/library/communities") {
    const st = q.get("status");
    return json({ ...communities, items: communities.items.filter((c) => !st || c.status === st) });
  }
  if (p === "/library/publications") {
    const st = q.get("status");
    return json({ ...publications, items: publications.items.filter((c) => !st || c.status === st) });
  }
  if (p.startsWith("/publications/")) return json({ kind: "text", title: "Holiday homework", text: "Read chapters 3 and 4. Solve exercise 4.2." });
  if (p === "/users") return json(users);
  if (p.startsWith("/users/")) return json({ ...users.items[0], communities: [{ id: "c3", handle: "riverside_parents", status: "active" }], publications: 38,
    details_given: true, community: true, community_access: { on: true, by: "d00e5a11", at: iso(3) },
    space: { files: 34, pages: 512, words: 148200, pictures: 61, tables: 18, topics: 96 },
    registration: { first_name: "Asha", last_name: "Rao", country: "India", state: "Karnataka", city: "Mysuru", mobile_masked: "+91•••••210", completed_at: iso(3) } });
  if (p === "/audit") return json(audit);
  if (p === "/settings") return json(settings);
  if (p === "/content") return json(content);
  if (p === "/demo") return json({ counts: demoCounts, plan: { communities: 59, publications: 311 } });
  if (p === "/official") return json({ items: [] });
  if (p === "/staff") return json(staff);
  if (p === "/hashtags") {
    const k = q.get("kind") || "all", show = q.get("show") || "all", f = (q.get("q") || "").toLowerCase();
    const items = hashtags.filter((t) => (k === "all" || t.kind === k) && (show === "all" || (show === "pinned" ? t.pinned : t.hidden)) && t.tag.startsWith(f));
    return json({ items, total: items.length, editable: true });
  }
  return json({ detail: "not found" }, 404);
}
