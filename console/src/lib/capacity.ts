// Google's free amounts and prices, from its own pages on 23 December 2026, in US dollars, and how full each one is.
// Only counted numbers are shown as used. What one person uses is an estimate and only feeds "If more people come".
import { useQuery } from "@tanstack/react-query";
import { get } from "./api";
import { big } from "./format";
import type { Capacity, Speed, Used } from "./types";
import { app } from "./brand";

const GB = 1024 ** 3;
const FIREBASE = "https://firebase.google.com/pricing", RUN = "https://cloud.google.com/run/pricing", STORAGE = "https://cloud.google.com/storage/pricing", FIRESTORE = "https://cloud.google.com/firestore/pricing";
const gb = (n: number) => (n >= 100 * GB ? `${big(n / GB)} GB` : n && n < GB / 10 ? `${(n / 1024 ** 2).toFixed(1)} MB` : `${Number((n / GB).toFixed(1))} GB`);
const hours = (n: number) => `${n < 36000 && n > 0 ? (n / 3600).toFixed(1) : big(n / 3600)} hours`;

export type Guess = { people: number; opens: number; mb: number; posts: number };
export type FreeKey = keyof Used | "mau";
type Free = {
  name: string; what: string; per: "a month" | "a day" | "in all"; cap: number; show: (n: number) => string; url: string;
  /** What it costs beyond the free amount, for this much extra a month (or a day, for daily ones). */
  cost: (extra: number) => number; then: string; tips: string[];
  /** How much this many people would use. A guess. */
  guess: (g: Guess) => number;
};
const calls = (g: Guess) => g.people * (12 + g.opens * 2.5) * 30;

export const FREE: Record<FreeKey, Free> = {
  down: { name: "File downloads", what: "Every file someone opens is sent to their phone", per: "a month", cap: 100 * GB, show: gb, url: STORAGE, cost: (x) => x / GB * 0.12, then: "$0.12 for each extra GB",
    guess: (g) => g.people * g.opens * g.mb * 30 * 1024 ** 2, tips: ["Lower the biggest file people can post. It is 25 MB now.", "Show a small preview first, and send the whole file only on a second tap."] },
  reads: { name: "Database reads", what: "Each post that loads on a phone is one read", per: "a day", cap: 50_000, show: big, url: FIRESTORE, cost: (x) => x * 30 / 1e5 * 0.03, then: "$0.03 for each extra 100,000",
    guess: (g) => g.people * (240 + g.opens * 10), tips: ["In App controls, Home, lower First loads. Each opening of Home then reads fewer posts.", "Keep posts on the phone for a few minutes, so going back to Home doesn’t load them again."] },
  store: { name: "File storage", what: "Files people posted. My Space files stay on phones", per: "in all", cap: 5 * GB, show: gb, url: STORAGE, cost: (x) => x / GB * 0.02, then: "$0.02 a month for each extra GB",
    guess: (g) => g.people * g.posts / 100 * g.mb * 365 * 1024 ** 2, tips: ["Lower the biggest file people can post. It is 25 MB now.", "Removed posts free their space after 30 days."] },
  dbsize: { name: "Database size", what: "Accounts, posts’ text and usage counts", per: "in all", cap: GB, show: gb, url: FIRESTORE, cost: (x) => x / GB * 0.15, then: "$0.15 a month for each extra GB",
    guess: (g) => g.people * 0.0073 * GB, tips: ["Keep usage counts for a shorter time."] },
  dops: { name: "Files opened", what: "How many times a file is fetched", per: "a month", cap: 50_000, show: big, url: STORAGE, cost: (x) => x / 1e3 * 0.0004, then: "$0.0004 for each extra 1,000",
    guess: (g) => g.people * g.opens * 30, tips: ["Not worth acting on. The extra costs almost nothing."] },
  uops: { name: "Files added", what: "How many files are uploaded", per: "a month", cap: 5_000, show: big, url: STORAGE, cost: (x) => x / 1e3 * 0.005, then: "$0.005 for each extra 1,000",
    guess: (g) => g.people * g.posts / 100 * 60, tips: ["Not worth acting on. The extra costs almost nothing."] },
  writes: { name: "Database writes", what: "Posts, subscriptions, bookmarks and usage counts", per: "a day", cap: 20_000, show: big, url: FIRESTORE, cost: (x) => x * 30 / 1e5 * 0.09, then: "$0.09 for each extra 100,000",
    guess: (g) => g.people * 40, tips: ["Pause usage counts under Switches if it ever matters."] },
  cpu: { name: "Server time", what: "Time the server works", per: "a month", cap: 180_000, show: hours, url: RUN, cost: (x) => x * 0.000024, then: "$0.09 for each extra hour",
    guess: (g) => calls(g) * 0.25, tips: ["Look at the Speed tab first. A slow server also uses more time."] },
  req: { name: "Server calls", what: "Each time a phone asks for something", per: "a month", cap: 2e6, show: big, url: RUN, cost: (x) => x / 1e6 * 0.4, then: "$0.40 for each extra million",
    guess: calls, tips: ["Not worth acting on until there are thousands of people a day."] },
  mau: { name: "People signed in", what: `Different people who used ${app()} this month`, per: "a month", cap: 50_000, show: big, url: FIREBASE, cost: (x) => Math.min(x, 5e4) * 0.0055 + Math.max(0, x - 5e4) * 0.0046, then: "$0.0055 for each extra person",
    guess: (g) => g.people * 2.5, tips: [`A good problem to have. Decide how ${app()} earns money well before this.`] },
};
export const KEYS = Object.keys(FREE) as FreeKey[];

export type CapRow = Free & { key: FreeKey; /** null: not counted yet. */ used: number | null; full: number | null; /** When it fills at the pace so far, in words. */ when: string };
const DAY = 86400_000;

/** When it fills, worked out only from what was counted: this month or day so far, or the files of the last 30 days. */
function fills(key: FreeKey, used: number, c: Capacity): string {
  const f = FREE[key], now = new Date(c.at).getTime();
  const on = (left: number) => (left < DAY ? "Today" : left > 365 * DAY ? "Over a year" : new Date(now + left).toLocaleDateString("en-GB", { day: "numeric", month: "short", ...(left > 300 * DAY ? { year: "numeric" } : {}) }));
  if (used >= f.cap) return "Full";
  if (key === "store") return c.ours.bytes_30_days ? on((f.cap - used) / c.ours.bytes_30_days * 30 * DAY) : "Not growing";
  if (f.per === "in all" || key === "mau") return "";
  const from = new Date(f.per === "a day" ? c.day_from : c.month_from).getTime(), gone = now - from;
  if (gone < 3600_000 || !used) return used ? "Too early to say" : "Not used yet";
  const left = (f.cap - used) / (used / gone);
  const until = f.per === "a day" ? DAY - gone : new Date(new Date(from).setUTCMonth(new Date(from).getUTCMonth() + 1)).getTime() - now;
  return left < until ? on(left) : f.per === "a day" ? "Not today" : "Not this month";
}

export function rows(c: Capacity): CapRow[] {
  return KEYS.map((key) => {
    // Files and people are counted by folenzo too, so those two never wait for Google.
    const used = key === "mau" ? c.ours.people : c.google[key] ?? (key === "store" ? c.ours.bytes : null);
    return { ...FREE[key], key, used, full: used === null ? null : used / FREE[key].cap * 100, when: used === null ? "" : fills(key, used, c) };
  }).sort((a, b) => (b.full ?? -1) - (a.full ?? -1));
}
export const useCapacity = (enabled = true) => useQuery({ enabled, queryKey: ["capacity"], queryFn: () => get<Capacity>("/capacity"), staleTime: 300_000, select: (data) => ({ data, rows: rows(data) }) });
export const useSpeed = (days: number) => useQuery({ queryKey: ["speed", days], queryFn: () => get<Speed>(`/speed?days=${days}`), staleTime: 300_000 });

export const secs = (ms: number) => (ms < 950 ? `${Math.max(0.01, ms / 1000).toFixed(ms < 95 ? 2 : 1)} s` : `${(ms / 1000).toFixed(1)} s`);
/** The server's own part of a wait should stay under a second. */
export const wait = (s: Speed) => ({ usual: secs(s.usual ?? 0), slow: secs(s.slow ?? 0), good: (s.usual ?? 0) < 1000 });

/** What a month would cost with this many people, and which free amount runs out first. */
export function crowd(g: Guess) {
  const L = KEYS.map((key) => {
    const f = FREE[key], used = f.guess(g), extra = Math.max(0, used - f.cap);
    return { ...f, key, used, extra, usd: f.cost(extra), upTo: Math.floor(f.cap / f.guess({ ...g, people: 1 })) };
  }).sort((a, b) => a.upTo - b.upTo);
  return { rows: L, total: L.reduce((t, r) => t + r.usd, 0), over: L.filter((r) => r.extra > 0), most: [...L].sort((a, b) => b.usd - a.usd)[0]! };
}
