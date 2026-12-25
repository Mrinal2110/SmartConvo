import type { PostType } from "./format";
/** A writer only posts, in the app's own communities. */
export type Role = "admin" | "moderator" | "writer";
export type Me = { uid: string; email: string; name: string; role: Role; brand?: Brand };
export type Platform = "android" | "ios" | "windows";

export type Overview = {
  range: { days: number; from: string; to: string; platform: "all" | Platform };
  headline: {
    active_avg: number | null; active_avg_prev: number | null;
    events: number; events_prev: number;
    questions: number; questions_prev: number;
    found_rate: number | null; found_rate_prev: number | null;
    opted_in: Partial<Record<Platform, number>>;
  };
  series: ({ day: string; active: number | null; events: number } & Record<`by_${Platform}`, number | null>)[];
  events: { name: string; count: number; prev: number }[];
  outcomes: { name: string; count: number; share: number }[];
  platforms: { platform: Platform; active_avg: number | null; events: number }[];
  community: Record<string, number | null>;
  getting_started: { name: string; people_days: number }[];
  versions: { version: string; people: number }[];
  versions_day: string | null;
  small: number;
  ga4: boolean;
};

export type ReportItem = {
  target: "community" | "publication" | "photo" | "comment" | "person"; id: string; count: number; reasons: Record<string, number>;
  details: string[]; first_at: string; last_at: string; title: string | null; community: string | null;
  community_id: string | null; status: string | null; verified: boolean; kind: string | null; mime: string | null;
  allow_saving: boolean;
  /** A nude or sexual picture shown without agreement, or harm to a child: decided within 48 hours, by due_at. */
  urgent?: boolean; due_at?: string | null;
  /** A comment's own words. title is then the post it stands under. */
  text?: string;
  /** Hidden by enough reports, not by staff. Something staff hid for now only has status "hidden". */
  auto_hidden: boolean; owner: string | null; owner_strikes: number;
  owner_name?: string; owner_username?: string;
  /** Only sent to admins, except for a photo, whose id is the account. */
  owner_uid?: string | null;
  photo_url?: string | null;
};

/** A post folenzo couldn't understand. Nobody but its poster and staff can see it until staff decide. */
export type WaitingFile = {
  id: string; title: string; description: string; kind: string; reason: "cant_open" | "unknown_type"; since: string;
  community_name: string | null; files: { index: number; name: string; mime: string | null; size: number | null }[];
  author: string; author_name: string; author_username?: string; author_strikes: number;
  /** Only sent to admins. */
  author_uid?: string;
};

/** Posted code that tried to leave its sealed box on somebody's phone. Admins only. */
export type Alarm = {
  id: string; publication_id: string | null; title: string; status: string | null; mime: string | null; kind: string | null;
  kinds: Partial<Record<"phone_files" | "other_app_data" | "start_app", number>>; files: number[]; people: number;
  /** The report came from the poster's own account. */
  own: boolean; hidden: boolean; paused: boolean; first_at: string; last_at: string;
  poster_uid: string | null; poster_name: string; poster_username?: string; poster_strikes: number;
};

export type Community = {
  id: string; handle: string; name: string; description: string; status: string; verified: boolean;
  followers: number; publications: number; reports: number; created_at: string; removed_at: string | null;
  removed_reason: string | null; owner: string | null; admins: number;
  kind?: string; owner_name?: string | null;
  /** Only sent to admins. */
  owner_uid?: string | null;
  /** What the person who made it said for the verified tick: their role and an official website or email. */
  check?: { role: string; proof: string } | null;
};

export type Publication = {
  id: string; title: string; kind: string; mime: string | null; size: number | null; status: string;
  community_id: string; community_handle: string | null; community_name: string | null; verified: boolean;
  reports: number; allow_saving: boolean; created_at: string; published_at: string | null; removed_at: string | null;
  removed_reason: string | null; purge_after: string | null; purged_at: string | null; author: string | null;
  useful?: number; reposts?: number; author_name?: string | null;
  /** People who opened it, how many files it has, and how big they are together. */
  opened?: number; files?: number; size_all?: number;
  /** Only sent to admins. */
  author_uid?: string | null;
};

export type Space = { files: number; pages: number; words: number; pictures: number; tables: number; topics: number };

export type Content = {
  totals: { communities: number; publications: number; follows: number; saves: number; reactions: number;
    /** Everything people keep in My Space, added up. */
    space?: Space };
};

/** What an admin can give a person: for now only Community. */
export type What = "community";
export type Person = { uid: string; name: string; username: string | null; place: string; created_at: string | null; details: boolean };
export type AccessOptions = { places: string[]; accounts: number; in_community: number };
export type Match = {
  what: What; on: boolean; by: "filter" | "list" | "name";
  place?: string; joined_days?: number | null; did?: "" | "week" | "files" | "details";
  order?: "new" | "active" | "old" | "random"; seed?: number; limit?: number; list?: string[]; q?: string;
};
export type Matched = { people: Person[]; matches: number; already: number; missing: string[] };
export type Group = { id: string; name: string; count: number; community: boolean };
/** The install QR code and how it spreads. A person counts once. */
export type Installs = {
  code: { url: string | null; total: number; in_range: number };
  series: { day: string; count: number }[];
  places: { place: string; count: number }[];
};
export type GroupFull = Group & { people: Person[] };

export type UserRow = {
  uid: string; email_masked: string; providers: string[]; created_at: string | null; last_sign_in: string | null;
  disabled: boolean | null; strikes: number; role: Role | null; exists: boolean;
  usage: Partial<Record<Platform, { app_version: string | null; first_seen: string | null; last_seen: string | null }>>;
  communities?: { id: string; handle: string; status: string }[]; publications?: number;
  /** 22 Dec: gave the details that open Home; an admin let them into Community (both matter while the lock is on). */
  details_given?: boolean; community?: boolean; came_by?: "plain" | null;
  name?: string; username?: string | null; place?: string;
  /** What they added in My Space, as totals only. */
  space?: Space;
  registration?: { first_name: string; last_name: string; country: string; completed_at: string | null } | null;
  community_access?: { on: boolean; by: string | null; at: string | null };
  /** The tick, and what they wrote if they applied. later: staff said not now. */
  tick?: { on: boolean; asked: { say: string; proof: string; at: string; later: boolean } | null };
};

/** The kinds of community, the same list as the server's (cloud/smartcloud/communities/api.py KINDS). */
export const COMMUNITY_KINDS = {
  school: "School", government: "Government", company: "Company", residents: "Residents", club: "Club",
  books: "Books", coaching: "Coaching", society: "Society", other: "Other",
} as const;
export type CommunityKind = keyof typeof COMMUNITY_KINDS;

export type AuditEntry = {
  id: string; at: string; actor: string | null; role: string; action: string; target_kind: string; target_id: string;
  reason: string; before: unknown; after: unknown; extra: Record<string, unknown>; via: string;
};

export type StaffRow = {
  uid: string; email: string | null; role: Role; active: boolean; granted_at: string | null; granted_by: string | null;
  revoked_at: string | null;
};

/** Home's look (cloud config/home): Bru's monochrome file feed, 18 Dec. Colours and fonts are the app's own. */
export type Home = {
  page_size: number; pages: number; preload: number; pull_refresh: boolean; pull_dp: number;
  hide_head: boolean; hide_after_dp: number; show_again_dp: number;
  keyword_chips: boolean; edge_dots: boolean; lit_by: "visible" | "top"; led_colours: boolean; chip_sp: number; chip_opacity: number; chip_lit_scale: number;
  side_dp: number; gap_dp: number; card_pad_dp: number; corner_dp: number; headline_sp: number; desc_lines: number; card_min_dp: number;
  focus_border: boolean; show_source: boolean; show_date: boolean; show_verified: boolean; show_pinned: boolean; hashtag_filter: boolean; show_type_tag: boolean;
  show_file_size: boolean; show_reason: boolean; mark_keywords: boolean;
  show_bookmark: boolean; show_counts: boolean; show_char_count: boolean; show_end: boolean;
  post_box: "lines" | "boxes";
  /** 20 Dec (round 1): the bulb (Useful) and Repost replace the heart; their animations. */
  show_useful: boolean; show_repost: boolean; fx_on: boolean; fx_particles: number; fx_speed: number;
  fx_tint: "ink" | "colour"; fx_hex: string;
  /** 20 Dec: dotted line between a post and its files. */
  file_dots: boolean;
  /** 0.9.96: icons in code pin descriptions (icon_set: their names, joined with commas), and the name on one's own profile. */
  icons_on: boolean; icons_every_ms: number; icons_colors: "color" | "soft" | "mono"; icon_set: string; name_hold_s: number;
};

/** 20 Dec (Master): motion outside Home: chat typing, the paper-plane upload drawer, My Space rows. */
export type Motion = {
  type_on: boolean; type_lps: number; type_max_ms: number;
  plane_ms: number; plane_close_ms: number; hide_btn_ms: number; space_lines: boolean;
  /** 22 Dec: My Space rows, holding Delete, hashtags drifting during an upload. */
  row_delay_ms: number; details_ms: number; delete_hold_ms: number; tag_drift_s: number;
};

/** 22 Dec: what a file's details show. */
export type Files = {
  expand_in_space: boolean; show_opened: boolean; show_keywords: boolean; show_top_word: boolean; show_picture_text: boolean;
};

/** 22 Dec: chat with a file. */
export type Chat = { text_sp: number; spotlight: boolean; source_line: boolean };

/** view: the size of the symbol (an SVG viewBox). path: its outline, one colour. word_: the same for the name drawn in its own
 *  letters; empty when there is none, and then the name is plain text. */
export type Brand = { name: string; view: string; path: string; word_view: string; word_path: string };
/** Somebody asked on the web page to take something down (server: takedown.py). */
export type RemovalRequest = {
  id: string; kind: "intimate" | "child" | "copyright" | "other"; link: string; about: string; name: string; email: string;
  address: string; phone: string; work: string; signature: string; owner: boolean; urgent: boolean; status: "open" | "removed" | "refused";
  created_at: string; due_at: string | null; publication_id: string | null; post_title: string | null; post_status: string | null;
};

/** What lives behind Profile (you), Community (globe) and My Space (space). Speeds and push: 100 is as designed. [_pic]: the id of an
 *  uploaded one that stands there, "" = the original; My Space has none. [_fade]: how strong an uploaded one is. */
export type Backgrounds = {
  you_on: boolean; you_moves: boolean; you_count: number; you_size: number; you_ink: number; you_icons: string;
  you_beam: boolean; you_speed: number; you_push: number; you_tint: "ink" | "colour"; you_hex: string;
  globe_on: boolean; globe_moves: boolean; globe_size: number; globe_dots: number; globe_stars: number; globe_ink: number;
  globe_spin: number; globe_beams: number; globe_speed: number; globe_tint: "ink" | "colour"; globe_hex: string;
  you_pic: string; you_fade: number; globe_pic: string; globe_fade: number; space_on: boolean; space_moves: boolean; space_pic: string; space_fade: number;
};

type BackFile = { url: string; wide: number; high: number; size: number };
/** A background an admin uploaded. It is kept for good. */
export type Uploaded = { id: string; name: string; kind: "still" | "moving"; at: string; light: BackFile; dark: BackFile };

export type Settings = {
  moderation: {
    auto_hide_reports: number; new_account_days: number; strict_after_strikes: number; communities_total: number;
    limits_new: Record<string, number>; limits_old: Record<string, number>;
  };
  switches: { usage_paused: boolean; publishing_paused: boolean; premium_gate: boolean };
  home: Home;
  motion: Motion;
  files: Files;
  chat: Chat;
  /** With the lock on: how many posts Home shows before the details are given. */
  access: { preview_posts: number };
  /** Read before signing in and in Settings. A line starting with "# " is a heading. */
  /** The two texts, and the blanks they share: "{company}" in a text is what company says here. */
  legal: { privacy: string; terms: string; company: string; contact_email: string; law_state: string; effective: string };
  backgrounds: Backgrounds;
  /** Bru's originals, which never change. */
  backgrounds_first: Backgrounds;
  /** old_: the ones before, for Go back. */
  brand: Brand & { [K in keyof Brand as `old_${K}`]: string };
  bounds: Record<string, [number, number]>;
  editable: boolean;
  info: {
    usage_retention_days: number; audit_retention_days: number; removed_hold_days: number; ga4_forwarding: boolean;
    ga4_platforms: string[]; platforms: string[]; appcheck_mode: string;
  };
};

export type Page<T> = { items: T[]; next: string | null; total?: number };

export type HashtagGroup = { name: string; tags: string[] };
/** A word outside the list, waiting for an admin. */
export type Word = { id: string; tag: string; posts: number; typed: number; last: string | null };
export type Hashtag = {
  id: string; tag: string; uses: number; kind: CommunityKind; pinned: boolean; hidden: boolean; last_used: string | null;
};

export type Audience = {
  days: number; small: number;
  accounts: { total: number; disabled: number; new_in_range: number; signups: { day: string; count: number }[] };
  questions_per_person: { people: number; buckets: { label: string; people: number }[]; median: number | null; average: number | null };
  ga4:
    | { connected: false; reason: "not_configured" | "no_access" | "no_export" }
    | { connected: true; people: number; sessions: number; countries: { country: string; people: number }[];
        minutes_per_person: number | null; minutes_per_session: number | null };
};

export type OfficialCommunity = { id: string; handle: string; name: string; description: string; kind: string; verified: boolean; followers: number; publications: number };
export type OfficialPost = { id: string; title: string; kind: "file" | "text"; status: string; category?: string; published_at: string | null; created_at?: string | null; mime?: string; hashtags?: string[]; community_name?: string | null; community_handle?: string | null; personal?: boolean };
/** The app's own communities, and the admin's own page for posting as themselves. No username: they have to choose one in the app first. */
export type Official = { items: OfficialCommunity[]; me: { name: string; username: string } | null };

/** A person and the tick: what they wrote when they applied, or since when they have it. Admins always do. */
export type TickRow = {
  uid: string; name: string; username: string | null; place: string; at: string | null; say: string; proof: string; strikes: number; admin: boolean; posts: number;
};

/** Google's counts by free amount, in bytes, seconds or times. null: nobody counts it, or not connected yet. */
export type Used = Partial<Record<"reads" | "writes" | "dbsize" | "down" | "store" | "dops" | "uops" | "cpu" | "req", number | null>>;
export type Capacity = {
  connected: boolean; google: Used;
  /** What folenzo counts itself. */
  ours: { files: number; bytes: number; bytes_30_days: number; people: number; accounts: number };
  at: string; day_from: string; month_from: string;
};
/** How long the server takes to answer, in milliseconds. usual: half of the answers. slow: 1 in 20 takes this long or more. */
export type Speed = {
  connected: boolean; days: number; usual: number | null; slow: number | null;
  steps: { at: string; usual: number | null; slow: number | null; calls: number }[];
};

/** What the charts show (cloud/smartcloud/admin/stats.py). [at]: when it was counted. */
export type PostState = "ready" | "waiting" | "hidden" | "removed";
export type PostStats = {
  at: string; total: number; before: number; states: Record<PostState, number>; types: { type: PostType; count: number }[];
  days: { first: string; last: string; count: number }[]; hashtags: { tag: string; count: number }[];
};
export type TagGroup = { name: string; uses: number; count: number; tags: { id: string; tag: string; uses: number; pinned: boolean; hidden: boolean }[] };
export type TagStats = { at: string; used: number; pinned: number; hidden: number; words: number; read: number; groups: TagGroup[] };
export type CommunityStats = {
  at: string; total: number; kinds: { kind: CommunityKind; count: number }[]; verified: number; hidden: number; removed: number; follows: number;
  top: { id: string; name: string; handle: string; followers: number; publications: number }[];
};
export type PeopleStats = { at: string; total: number; strikes: number; read: number; details: number; came_by_code: number; places: { place: string; count: number }[] };
