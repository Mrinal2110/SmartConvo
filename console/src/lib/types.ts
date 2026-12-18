export type Role = "admin" | "moderator";
export type Me = { uid: string; email: string; name: string; role: Role };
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
  target: "community" | "publication"; id: string; count: number; reasons: Record<string, number>;
  details: string[]; first_at: string; last_at: string; title: string | null; community: string | null;
  community_id: string | null; status: string | null; verified: boolean; kind: string | null; mime: string | null;
  allow_saving: boolean; auto_hidden: boolean; owner: string | null; owner_strikes: number;
};

export type Community = {
  id: string; handle: string; name: string; description: string; status: string; verified: boolean;
  followers: number; publications: number; reports: number; created_at: string; removed_at: string | null;
  removed_reason: string | null; owner: string | null; admins: number; demo?: boolean;
};

export type Publication = {
  id: string; title: string; kind: string; mime: string | null; size: number | null; status: string;
  community_id: string; community_handle: string | null; community_name: string | null; verified: boolean;
  reports: number; allow_saving: boolean; created_at: string; published_at: string | null; removed_at: string | null;
  removed_reason: string | null; purge_after: string | null; purged_at: string | null; author: string | null;
  demo?: boolean; saves?: number; discussions?: number;
};

export type Content = {
  totals: { communities: number; publications: number; follows: number; saves: number; reactions: number;
    demo_communities: number; demo_publications: number };
  top: { id: string; name: string; handle: string; followers: number; publications: number; verified: boolean; demo: boolean }[];
};

export type DemoStatus = {
  counts: { communities: number; publications: number; handles: number; follows: number; users?: number; people_follows?: number };
  plan: { communities: number; publications: number };
};

export type UserRow = {
  uid: string; email_masked: string; providers: string[]; created_at: string | null; last_sign_in: string | null;
  disabled: boolean | null; strikes: number; role: Role | null; exists: boolean;
  usage: Partial<Record<Platform, { app_version: string | null; first_seen: string | null; last_seen: string | null }>>;
  communities?: { id: string; handle: string; status: string }[]; publications?: number;
};

export type AuditEntry = {
  id: string; at: string; actor: string | null; role: string; action: string; target_kind: string; target_id: string;
  reason: string; before: unknown; after: unknown; extra: Record<string, unknown>; via: string;
};

export type StaffRow = {
  uid: string; email: string | null; role: Role; active: boolean; granted_at: string | null; granted_by: string | null;
  revoked_at: string | null;
};

export type Deck = {
  shrink_pct: number; fade_pct: number; lag_pct: number; snap: boolean; snap_ms: number; page_size: number; corner_dp: number;
  gap_dp: number; pages: number; desc_lines: number;
  hide_head: boolean; pull_refresh: boolean; double_tap_source: boolean; show_sources: boolean; show_types: boolean;
  show_reason: boolean; mark_keywords: boolean; show_bookmark: boolean; show_loved: boolean; show_ask: boolean; show_end: boolean;
  style: "deck" | "list"; behind: number; tilt10: number; max_tilt: number; away_tilt10: number; away_dp: number; depth: number;
  back_shrink10: number; dim_pct: number; speed_pct: number; fling_pct: number; keyword_chips: boolean;
  follow_pct: number; tap_focus: boolean; show_counts: boolean; show_hud: boolean; show_char_count: boolean;
  light_bg_hex: string; light_text_hex: string; light_muted_hex: string; light_accent_hex: string;
  dark_bg_hex: string; dark_text_hex: string; dark_muted_hex: string; dark_accent_hex: string;
  dark_for: "people" | "verified" | "unverified" | "all" | "none";
  front_height_pct: number; strip_dp: number; side_dp: number; top_gap_dp: number; card_pad_dp: number; title_sp: number; body_sp: number; away_fade_pct: number; away_grow10: number; chip_sp: number; chip_blur10: number; chip_opacity: number; chip_lit_scale: number; pull_dp: number; preload: number; zoom_pct: number; camera: number; lean: "back" | "forward";
  show_source: boolean; show_date: boolean; show_verified: boolean; show_pinned: boolean; show_file: boolean; show_file_size: boolean; show_type_tag: boolean; card_min_dp: number;
};

export type Settings = {
  moderation: {
    auto_hide_reports: number; new_account_days: number; strict_after_strikes: number;
    limits_new: Record<string, number>; limits_old: Record<string, number>;
  };
  switches: { usage_paused: boolean; publishing_paused: boolean };
  deck: Deck;
  bounds: Record<string, [number, number]>;
  editable: boolean;
  info: {
    usage_retention_days: number; audit_retention_days: number; removed_hold_days: number; ga4_forwarding: boolean;
    ga4_platforms: string[]; platforms: string[]; appcheck_mode: string;
  };
};

export type Page<T> = { items: T[]; next: string | null };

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
export type OfficialPost = { id: string; title: string; kind: "file" | "text"; status: string; category?: string; published_at: string | null; created_at?: string | null; mime?: string };
export type OfficialItem = { community: OfficialCommunity; publications: OfficialPost[] };
