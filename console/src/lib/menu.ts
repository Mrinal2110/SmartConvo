// The menu, and the search over it. A page's settings sit in tabs beside it, so a topic is one place.
import { LayoutDashboard, AppWindow, ChartColumn, FileText, Gauge, Hash, History, Inbox, type LucideIcon, Plus, Scale, Sparkles, UserRound, Users, UsersRound, Wallpaper } from "lucide-react";
import { SWITCHES } from "../pages/Switches";
import { BY_KEY, GROUPS } from "./controls";

/** [words]: what someone may call it when they search. */
export type Entry = { id: string; name: string; admin?: true; words?: string };
export type Section = { group: string; name: string; icon: LucideIcon; pages: Entry[] };
export const MENU: Section[] = [
  { group: "", name: "Overview", icon: LayoutDashboard, pages: [{ id: "overview", name: "Overview", words: "home dashboard numbers totals charts graphs" }] },
  { group: "", name: "Post", icon: Plus, pages: [{ id: "post", name: "Post", admin: true, words: "write new article file code pin upload publish many bulk batch zip folder drop" }] },
  { group: "", name: "Waiting", icon: Inbox, pages: [
    { id: "waiting", name: "Waiting", words: "reports reported alarms files to check approve" }, { id: "reports-rules", name: "Report rules", admin: true, words: "hide automatically" }] },
  { group: "Content", name: "Posts", icon: FileText, pages: [
    { id: "posts", name: "Numbers and posts", words: "find remove put back articles files" }, { id: "posts-look", name: "How they look", admin: true, words: "design style card buttons" },
    { id: "posts-rules", name: "Limits", admin: true, words: "daily pause posting" }] },
  { group: "Content", name: "Communities", icon: Users, pages: [{ id: "communities", name: "Communities", words: "groups new create limit" }] },
  { group: "Content", name: "Hashtags", icon: Hash, pages: [
    { id: "hashtags", name: "Numbers and hashtags", words: "tags pin hide words" }, { id: "hashtags-look", name: "How they look", admin: true, words: "tags lights colors" }] },
  { group: "People", name: "People", icon: UserRound, pages: [
    { id: "find", name: "Everyone", admin: true, words: "accounts users members" }, { id: "ticks", name: "Ticks", words: "verified verify badge" },
    { id: "people-rules", name: "Access", admin: true, words: "limits lock details sign up strikes" }, { id: "codes", name: "QR code", admin: true, words: "install download share" }] },
  { group: "People", name: "Team", icon: UsersRound, pages: [{ id: "team", name: "Team", admin: true, words: "staff writers moderators admins add someone role" }] },
  { group: "The app", name: "App pages", icon: AppWindow, pages: [
    { id: "home-look", name: "Home", admin: true, words: "loading refresh filter" }, { id: "myspace-look", name: "My Space", admin: true, words: "files animation" },
    { id: "profile-look", name: "Profile", admin: true, words: "username" }] },
  { group: "The app", name: "Name and logo", icon: Sparkles, pages: [{ id: "brand", name: "Name and logo", admin: true, words: "brand rename icon" }] },
  { group: "The app", name: "Backgrounds", icon: Wallpaper, pages: [{ id: "backgrounds", name: "Backgrounds", admin: true, words: "wallpaper picture video icons globe profile community my space upload show hide" }] },
  { group: "The app", name: "Policies", icon: Scale, pages: [{ id: "policies", name: "Policies", admin: true, words: "privacy terms legal contact email" }] },
  { group: "Running it", name: "Numbers", icon: ChartColumn, pages: [
    { id: "numbers", name: "People", words: "statistics analytics how many" }, { id: "doing", name: "What they do", words: "usage analytics" }, { id: "space", name: "My Space", words: "usage files" },
    { id: "counting", name: "Counting", admin: true, words: "pause usage" }] },
  { group: "Running it", name: "Costs", icon: Gauge, pages: [
    { id: "caps", name: "Caps", admin: true, words: "capacity google free amounts bill price" }, { id: "crowd", name: "If more people come", admin: true, words: "cost estimate price" },
    { id: "speed", name: "Speed", admin: true, words: "slow server" }] },
  { group: "Running it", name: "Record", icon: History, pages: [
    { id: "record", name: "Record", words: "history log who did what audit" }, { id: "kept", name: "What is kept", admin: true, words: "how long deleted retention" }] },
];
/** Addresses from before the menu changed. */
export const MOVED: Record<string, string> = { reports: "waiting", own: "post", people: "find", groups: "find", controls: "posts-look", switches: "people-rules", staff: "team" };

export const menuFor = (admin: boolean): Section[] =>
  MENU.map((s) => ({ ...s, pages: s.pages.filter((p) => admin || !p.admin) })).filter((s) => s.pages.length);

/** One line in the search: where it is, and the address that opens it. */
export type Found = { to: string; name: string; where: string };

const plain = (t: string) => t.toLowerCase().normalize("NFKD").replace(/[\u0300-\u036f]/g, "").replace(/[’']/g, "");

/** Pages and settings whose words start with everything typed. A match in the name comes before one in the description. */
export function search(text: string, admin: boolean, limit = 8): Found[] {
  const pages: (Found & { words: string })[] = [], settings: (Found & { words: string })[] = [];
  const path: Record<string, string> = {};
  for (const s of menuFor(admin)) for (const p of s.pages) {
    const alone = s.pages.length === 1;
    path[p.id] = alone ? s.name : `${s.name}, ${p.name}`;
    pages.push({ to: p.id, name: alone || p.name === s.name ? s.name : path[p.id]!, where: s.group && s.group !== s.name ? s.group : "Page", words: p.words ?? "" });
  }
  if (admin) {
    for (const [key, c] of Object.entries(BY_KEY)) settings.push({ to: `${c.page}?at=${key}`, name: c.name, where: path[c.page]!, words: `${c.help} ${c.group} ${path[c.page]}` });
    for (const x of SWITCHES) {
      const page = GROUPS.find((g) => g.switches?.includes(x.key))!.page;
      settings.push({ to: `${page}?at=${x.key}`, name: x.name, where: path[page]!, words: `${x.about} ${path[page]}` });
    }
  }
  const typed = plain(text).split(/\s+/).filter(Boolean);
  const out = (L: Found[]) => L.map(({ to, name, where }) => ({ to, name, where }));
  if (!typed.length) return out(pages);
  const starts = (t: string) => { const words = plain(t).split(/[^\p{L}\p{N}]+/u); return (w: string) => words.some((x) => x.startsWith(w)); };
  const rank = (f: Found & { words: string }, page: boolean) => {
    const name = starts(f.name), all = starts(`${f.name} ${f.words}`);
    if (!typed.every(all)) return 0;
    return (typed.every(name) ? 4 : typed.some(name) ? 2 : 1) + (page ? 0.5 : 0);
  };
  return out([...pages.map((f) => ({ f, n: rank(f, true) })), ...settings.map((f) => ({ f, n: rank(f, false) }))]
    .filter((x) => x.n).sort((a, b) => b.n - a.n).slice(0, limit).map((x) => x.f));
}

/** The same words as a search among people, posts and communities. */
export function lookups(text: string, admin: boolean): Found[] {
  const q = text.trim();
  if (q.length < 2) return [];
  const go = (id: string, what: string): Found => ({ to: `${id}?q=${encodeURIComponent(q)}`, name: `Find “${q}” in ${what}`, where: "Search" });
  return [...(admin ? [go("find", "people")] : []), go("posts", "posts"), go("communities", "communities")];
}
