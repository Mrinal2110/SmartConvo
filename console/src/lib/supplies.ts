// What a code pin names from the internet: libraries, styles, fonts. It is fetched once, before posting, and travels with
// the post, so readers' phones never go to those sites (the app does the same: communities/Supplies.kt). The admin server
// fetches it, only from the few sites it knows.
import { post } from "./api";
import { attribute, finder, type Pin, textOf } from "./pin";

type Got = { address: string; from: string; type: string; data: string };
type Kind = "script" | "module" | "style" | "other";
type Want = { name: string; real: string; kind: Kind };
export type Brought = { held: { address: string; type: string; bytes: Uint8Array }[]; /** Named, but couldn't be had. */ missing: string[]; /** Asked for afresh each time it runs, which can't be brought along. */ live: string[] };

const HERE = "https://here.invalid/", MOST = 300, ROOM = 12 * 1024 * 1024, MANY_PARTS = 40, AT_ONCE = 40;
const TAG = /<(script|link|img|source|video|audio|input|image|track)\b(?:[^>"']|"[^"]*"|'[^']*')*>/gi;
const FACE = /@font-face\s*\{[^}]*\}/gi;
const URLS = /\burl\(\s*(?:&quot;)?(["']?)([^"')]+?)\1(?:&quot;)?\s*\)/gi;
const IMPORT = /@import\s+(?:url\(\s*(?:"([^"]+)"|'([^']+)'|([^)"']+))\s*\)|"([^"]+)"|'([^']+)')/gi;
const FROM = /(?:^|[;\s}*/)])(?:import|export)\b\s*(?:[\w$*{}\s,]+?\bfrom\s*|[\w$*{}\s,]*\}\s*from\s*|\*\s*from\s*)?["']([^"'\n]+)["']/g;
const CALLED = /\bimport\(\s*["'`]([^"'`\n]+)["'`]\s*\)/g;
const FILE = /https:\/\/[^\s"'`<>()\\]+?\.(js|mjs|css|png|jpe?g|webp|gif|svg|avif|woff2?|ttf|otf|mp3|ogg|wav|m4a)(?:\?[^\s"'`<>()\\]*)?(?=["'`])/gi;
const LIVE = /(?:\b(?:fetch|axios(?:\.\w+)?|\$\.(?:get|post|getJSON|ajax)|new\s+(?:WebSocket|EventSource))\(\s*|\.open\(\s*["'](?:GET|POST|PUT)["']\s*,\s*|<iframe\b[^>]*?\bsrc\s*=\s*)["'`]((?:https?|wss?):\/\/[^"'`\s$]+|\/api[^"'`\s$]*)/gi;
const TAKEN = /^(?:image|font|audio|video)\/|^application\/(?:x-)?(?:font|javascript|ecmascript|json|octet-stream|wasm|vnd\.ms-fontobject)|^text\/(?:javascript|ecmascript|css|plain)$|^binary\/octet-stream$/;

const resolve = (base: string, link: string) => { try { return new URL(link, base).href.split("#")[0]!; } catch { return null; } };
function want(link: string, base: string, real: string, kind: Kind): Want | null {
  const l = link.trim().replaceAll("&amp;", "&");
  if (!l || /^(?:data:|blob:|#)/.test(l) || l.includes("${")) return null;
  const name = resolve(base, l), at = resolve(real, l);
  return name?.startsWith("https://") && !name.startsWith(HERE) && at ? { name, real: at, kind } : null;
}
const outside = (link: string, kind: Kind) => (/^\s*(?:https:)?\/\//.test(link) ? want(link, HERE, HERE, kind) : null);
const some = <T,>(L: (T | null | undefined)[]) => L.filter((x): x is T => !!x);

function letters(range: string, page: Set<number>): boolean {
  return range.split(",").some((r) => {
    const [a, b = a] = r.trim().slice(2).split("-") as [string, string?];
    const from = parseInt(a.replaceAll("?", "0"), 16), to = parseInt(b!.replaceAll("?", "F"), 16);
    if (Number.isNaN(from) || Number.isNaN(to)) return true;
    for (const c of page) if (c >= from && c <= to) return true;
    return false;
  });
}

/** Fonts and pictures. A big family comes in a hundred parts by alphabet; then only the parts with this page's letters. */
function inStyle(css: string, name: string, real: string, page: Set<number>): Want[] {
  const link = (l: string, kind: Kind) => (name === HERE ? outside(l, kind) : want(l, name, real, kind));
  const out = some([...css.matchAll(IMPORT)].map((m) => link(m.slice(1).find(Boolean)!, "style")));
  const faces = (css.match(FACE) ?? []).map((f) => ({ range: /unicode-range\s*:\s*([^;}]+)/i.exec(f)?.[1], wants: some([...f.matchAll(URLS)].map((m) => link(m[2]!, "other"))) }));
  const many = new Set(faces.flatMap((f) => f.wants.map((w) => w.name))).size > MANY_PARTS;
  for (const { range, wants } of faces) {
    // An old font file is only for browsers that can't read the new kind.
    const best = wants.find((w) => w.name.includes(".woff2"));
    if (!many || !range || letters(range, page)) out.push(...(best ? [best] : wants));
  }
  return [...out, ...some([...css.replace(FACE, "").replace(IMPORT, "").matchAll(URLS)].map((m) => link(m[2]!, "other")))];
}

function inModule(js: string, name: string, real: string, names: Record<string, string>): Want[] {
  return some([...js.matchAll(FROM), ...js.matchAll(CALLED)].map((m) => {
    const l = m[1]!;
    if (/^(?:https:)?\/\//.test(l)) return outside(l, "module");
    if (/^\.{0,2}\//.test(l)) return name === HERE ? null : want(l, name, real, "module");
    const start = Object.keys(names).filter((k) => k.endsWith("/") && l.startsWith(k)).sort((a, b) => b.length - a.length)[0];
    const full = names[l] ?? (start ? names[start]! + l.slice(start.length) : null);
    return full ? outside(full, "module") : null;
  }));
}

function named(page: string, names: Record<string, string>, abc: Set<number>): Want[] {
  const out: (Want | null)[] = [];
  for (const [tag, kind] of page.matchAll(TAG)) {
    const a = (n: string) => attribute(tag, n), k = kind!.toLowerCase();
    if (k === "script") { const s = a("src"); if (s) out.push(outside(s, a("type")?.toLowerCase() === "module" ? "module" : "script")); }
    else if (k === "link") { const h = a("href"); if (h && (/stylesheet/i.test(a("rel") ?? "") || /stylesheet/.test(a("onload") ?? ""))) out.push(outside(h, "style")); }
    else for (const n of ["src", "poster", ...(k === "image" ? ["href", "xlink:href"] : [])]) { const v = a(n); if (v) out.push(outside(v, "other")); }
  }
  for (const [k, v] of Object.entries(names)) if (!k.endsWith("/")) out.push(outside(v, "module"));
  out.push(...inStyle(page, HERE, HERE, abc));
  for (const m of page.matchAll(/<script\b[^>]*>([\s\S]*?)<\/script/gi)) out.push(...inModule(m[1]!, HERE, HERE, names));
  for (const m of page.matchAll(FILE)) out.push(outside(m[0], /^m?js$/i.test(m[1]!) ? "script" : "other"));
  return some(out).sort((x, y) => Number(x.kind === "other") - Number(y.kind === "other")); // tools first, should there be too much
}

const bytes = (b64: string) => Uint8Array.from(atob(b64), (c) => c.charCodeAt(0));
const askServer = async (addresses: string[]) => (await post<{ items: Got[] }>("/official/bring", { addresses })).items;

/** Everything the pin names, fetched now. It only reads the text and runs none of it. */
export async function gather(p: Extract<Pin, { page: string }>, ask: (addresses: string[]) => Promise<Got[]> = askServer): Promise<Brought> {
  const own = p.own.map((f) => { const t = /\.(css|m?js|html?)$/i.exec(f.path)?.[1]?.toLowerCase(); return !t ? "" : t === "css" ? `\n<style>${textOf(f.bytes)}</style>` : /js$/.test(t) ? `\n<script type="module">${textOf(f.bytes).replace(/<\/script/gi, "<\\/script")}</script>` : textOf(f.bytes); }).join("");
  const page = (p.page + own).replace(/<!--(?!\[if)[\s\S]*?-->/g, ""), abc = new Set([...page].map((c) => c.codePointAt(0)!));
  let names: Record<string, string> = {};
  try { names = JSON.parse(/<script\b[^>]*\bimportmap\b[^>]*>([\s\S]*?)<\/script/i.exec(page)?.[1] ?? "{}").imports ?? {}; } catch { /* a broken list names nothing */ }
  const held: Brought["held"] = [], missing = new Set<string>(), seen = new Set<string>();
  let room = ROOM, next = named(page, names, abc);
  while (next.length) {
    const fresh = next.filter((w) => !seen.has(w.name) && seen.add(w.name));
    const now = fresh.slice(0, MOST - held.length);
    fresh.slice(now.length).forEach((w) => missing.add(w.name));
    next = [];
    for (let i = 0; i < now.length; i += AT_ONCE) {
      const part = now.slice(i, i + AT_ONCE), got = new Map((await ask([...new Set(part.map((w) => w.real))])).map((g) => [g.address, g]));
      for (const w of part) {
        const g = got.get(w.real), b = g && bytes(g.data);
        // A site that answers with a web page is saying the file isn't there.
        if (!g || !b || b.length > room || !TAKEN.test(g.type)) { missing.add(w.name); continue; }
        room -= b.length;
        held.push({ address: w.name, type: g.type, bytes: b });
        if (w.kind === "style" || g.type === "text/css") next.push(...inStyle(textOf(b), w.name, g.from, abc));
        if (w.kind === "module") next.push(...inModule(textOf(b), w.name, g.from, names));
      }
    }
  }
  const find = finder(p.own);
  const live = [...new Set([...page.matchAll(LIVE)].map((m) => m[1]!).filter((l) => !l.startsWith("/") || !find(l)))];
  return { held, missing: [...missing].filter((m) => !live.includes(m)), live };
}

/** The packet the app opens: list.json and the files, in a zip without squeezing. */
export function pack(b: Brought): Uint8Array<ArrayBuffer> {
  const list = { held: b.held.map((h, i) => ({ address: h.address, type: h.type, file: String(i) })), missing: b.missing.map((x) => x.slice(0, 300)), live: b.live.map((x) => x.slice(0, 300)) };
  return zip([["list.json", new TextEncoder().encode(JSON.stringify(list))], ...b.held.map((h, i) => [String(i), h.bytes] as [string, Uint8Array])]);
}

const TABLE = Array.from({ length: 256 }, (_, n) => { for (let k = 0; k < 8; k++) n = n & 1 ? 0xedb88320 ^ (n >>> 1) : n >>> 1; return n >>> 0; });
function crc(b: Uint8Array): number { let c = ~0; for (const x of b) c = TABLE[(c ^ x) & 255]! ^ (c >>> 8); return ~c >>> 0; }

export function zip(files: [string, Uint8Array][]): Uint8Array<ArrayBuffer> {
  const parts: Uint8Array[] = [], ends: Uint8Array[] = [];
  let at = 0;
  for (const [name, data] of files) {
    const n = new TextEncoder().encode(name), sum = crc(data);
    const row = (sign: number, extra: number) => { // the shared middle of both kinds of header
      const v = new DataView(new ArrayBuffer(30 + extra)), o = extra ? 2 : 0;
      v.setUint32(0, sign, true); if (extra) v.setUint16(4, 20, true);
      v.setUint16(4 + o, 20, true); v.setUint16(12 + o, 33, true); // 1 January 1980
      v.setUint32(14 + o, sum, true); v.setUint32(18 + o, data.length, true); v.setUint32(22 + o, data.length, true); v.setUint16(26 + o, n.length, true);
      if (extra) v.setUint32(42, at, true);
      return new Uint8Array(v.buffer);
    };
    ends.push(row(0x02014b50, 16), n);
    const head = row(0x04034b50, 0);
    parts.push(head, n, data);
    at += head.length + n.length + data.length;
  }
  const size = ends.reduce((t, p) => t + p.length, 0), end = new DataView(new ArrayBuffer(22));
  end.setUint32(0, 0x06054b50, true); end.setUint16(8, files.length, true); end.setUint16(10, files.length, true); end.setUint32(12, size, true); end.setUint32(16, at, true);
  const out = new Uint8Array(at + size + 22);
  let i = 0;
  for (const p of [...parts, ...ends, new Uint8Array(end.buffer)]) { out.set(p, i); i += p.length; }
  return out;
}
