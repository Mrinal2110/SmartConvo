// Many posts at once: finds the articles and code pins in a zip or folder, gives each its title, words and hashtags, and the
// pictures that belong to it. Nothing here talks to the server.
import { lead, MOST_LETTERS, type Para, read, write } from "./articletext";
import { apart, type How, isApp, onlyReads } from "./pins";
import { ending, joined, type Loose, nameOf, type Pin, kindOf, pasted, posted } from "./pin";
import type { Brought } from "./supplies";
import { type Packed, unzip } from "./unzip";
import type { Trial } from "./trial";
import { page } from "./webpage";
import { word } from "./word";

export type Found = { kind: "article" | "pin"; path: string; title: string; text: string; /** Hashtags written in the file itself. */ tags: string[]; pictures: Packed[]; pin: Pin | null; /** A web page can be posted either way: its files. */ web: Loose[] | null; /** Every file a code pin takes. */ files: string[]; /** Why it couldn't be read. */ broken?: string };
export type Batch = { found: Found[]; /** Pictures no post asked for. */ spare: Packed[]; /** Files that are neither. */ other: string[]; /** Pages that lead to each other became pins of their own. */ split: boolean };

export const WORDS = ["docx", "doc", "html", "htm", "txt", "md", "markdown"], PICTURES = ["jpg", "jpeg", "png", "webp", "gif"];
export const MOST_POSTS = 300, TITLE_MOST = 140;
const FILE_MOST = 25 * 1024 * 1024;
const OLD_WORD = "This is an old Word file (.doc). Open it in Word, save it as .docx and drop it again, or paste its text below.";
const UNREAD = "This file can’t be read. Paste its text below, or leave it out.";

const folder = (path: string) => path.slice(0, path.lastIndexOf("/") + 1);
const stem = (path: string) => nameOf(path).replace(/\.[^.]*$/, "");
const plain = (t: string) => t.normalize("NFKD").replace(/\p{M}/gu, "").toLowerCase().replace(/[^\p{L}\p{N}]+/gu, " ").trim();
/** The number a name starts or ends with: "12 rivers", "image_12". */
const numberIn = (path: string) => { const m = /^(\d{1,4})(?!\d)|(?<!\d)(\d{1,4})$/.exec(plain(stem(path))); return m ? String(Number(m[1] ?? m[2])) : null; };

/** What a file is called, as a title: "03-old_bridges.docx" is "Old bridges". */
export function titleOf(path: string): string {
  const bare = stem(path).replace(/^\d{1,4}\s*[-_.)\s]\s*/, "") || stem(path), t = bare.replace(/[-_]+/g, " ").replace(/\s+/g, " ").trim();
  return t.charAt(0).toUpperCase() + t.slice(1);
}

const addressed = (t: string) => { try { return decodeURIComponent(t); } catch { return t; } };

function decode(b: Uint8Array): string {
  if (b[0] === 0xff && b[1] === 0xfe) return new TextDecoder("utf-16le").decode(b);
  if (b[0] === 0xfe && b[1] === 0xff) return new TextDecoder("utf-16be").decode(b);
  try { return new TextDecoder("utf-8", { fatal: true }).decode(b); } catch { return new TextDecoder("windows-1252").decode(b); }
}

const asTag = (t: string) => t.replace(/^#/, "").replace(/([\p{Ll}\p{N}])(\p{Lu})/gu, "$1 $2").replace(/[^\p{L}\p{M}\p{N} ]/gu, " ").replace(/\s+/g, " ").trim().toLowerCase().slice(0, 30);
const ALL_TAGS = /^(?:(?:hash)?tags?\s*:\s*)?(?:#[\p{L}\p{M}\p{N}_]+[\s,]*)+$/iu;

/** The title, words and hashtags of one article. [titled]: the title Word itself marks. */
export function take(raw: string, path: string, titled = ""): Pick<Found, "title" | "text" | "tags"> {
  let title = titled, text = raw.replace(/^\uFEFF/, "").replace(/\r\n?/g, "\n"), tags: string[] = [];
  const top = /^---\n([\s\S]*?)\n---(?:\n|$)/.exec(text); // the block some writing tools put on top
  if (top && /^[\w-]+\s*:/m.test(top[1]!)) {
    const say = (k: string) => new RegExp(`^${k}\\s*:\\s*(.+)$`, "im").exec(top[1]!)?.[1]?.trim().replace(/^(["'])(.*)\1$/, "$2");
    title ||= say("title") ?? "";
    tags = (say("(?:hash)?tags") ?? "").replace(/^\[|\]$/g, "").split(",").map((t) => t.replace(/["']/g, ""));
    text = text.slice(top[0].length);
  }
  let parts: Para[] = read(text.replace(/!\[[^\]]*]\([^)]*\)/g, ""));
  for (const p of [parts.at(-1), parts[0]]) if (p && ALL_TAGS.test(p.text)) { tags.push(...p.text.match(/#[\p{L}\p{M}\p{N}_]+/gu)!); parts = parts.filter((x) => x !== p); }
  const first = parts[0];
  if (!title && first) {
    const told = /^title\s*:\s*(.+)$/i.exec(first.text)?.[1];
    if (told) title = told;
    else if (parts.length > 1 && first.text.length <= TITLE_MOST && (first.heading || (first.text.length <= 100 && !/^[•\d]|[.,;:]$/.test(first.text)))) title = first.text;
    if (title) parts = parts.slice(1);
  } else if (first && plain(first.text) === plain(title)) parts = parts.slice(1); // the title stands above the words again
  return { title: (title || titleOf(path)).slice(0, TITLE_MOST), text: write(parts), tags: [...new Set(tags.map(asTag).filter(Boolean))].slice(0, 7) };
}

/** The pictures of each article: those with its file name (Mrinal, 25 Dec), then those it names in its text, then those alone with
 *  it in a folder, then those with its number. What is found first is taken, so a sure match never makes way for a guess. */
export function match(articles: { path: string; names: string[] }[], pictures: string[]): string[][] {
  const out: string[][] = articles.map(() => []), left = new Set(pictures);
  const give = (find: (a: { path: string; names: string[] }) => string[]) => {
    const got = articles.map((a, i) => (out[i]!.length ? [] : find(a)));
    got.forEach((L, i) => { out[i]!.push(...L); });
    got.flat().forEach((p) => left.delete(p));
  };
  const here = () => [...left];
  const near = (a: { path: string }, L: string[]) => { const same = L.filter((p) => p.startsWith(folder(a.path))); return folder(a.path) && same.length ? same : L; };
  give((a) => near(a, here().filter((p) => plain(stem(p)) === plain(stem(a.path)))));
  // "old-bridges-2.jpg" is of "old-bridges", unless another article's name fits it better.
  const names = articles.map((a) => plain(stem(a.path)));
  give((a) => { const me = plain(stem(a.path)); return near(a, here().filter((p) => { const n = plain(stem(p)); return n.startsWith(`${me} `) && !names.some((x) => x.length > me.length && (n === x || n.startsWith(`${x} `))); })); });
  give((a) => a.names.flatMap((n) => {
    const want = nameOf(n).toLowerCase(), L = here().filter((p) => nameOf(p).toLowerCase() === want);
    return L.find((p) => p.toLowerCase().endsWith(n.replace(/^\.?\//, "").toLowerCase())) ?? L[0] ?? [];
  }));
  give((a) => { const f = folder(a.path); return f && articles.filter((x) => x.path.startsWith(f)).length === 1 ? here().filter((p) => p.startsWith(f)) : []; });
  const once = (L: string[]) => { const n = new Map<string, number>(); for (const p of L) { const k = numberIn(p); if (k) n.set(k, (n.get(k) ?? 0) + 1); } return n; };
  const theirs = once(articles.map((a) => a.path)), ours = once(here());
  give((a) => { const k = numberIn(a.path); return k && theirs.get(k) === 1 && ours.get(k) === 1 ? here().filter((p) => numberIn(p) === k) : []; });
  return out.map((L) => [...new Set(L)].sort((x, y) => x.localeCompare(y, "en", { numeric: true })));
}

const JUNK = /(?:^|\/)(?:__macosx|\.[^/]+|~\$[^/]*|thumbs\.db|desktop\.ini)(?:\/|$)/i;

/** Everything in what was dropped. A zip is opened, also when it lies in a folder; a zip in a zip isn't. */
export async function open(given: { path: string; file: File }[]): Promise<Packed[]> {
  const out: Packed[] = [];
  for (const { path, file } of given) {
    if (ending(path) === "zip") out.push(...(await unzip(file)).map((p) => ({ ...p, path: given.length > 1 ? `${path.replace(/\.zip$/i, "")}/${p.path}` : p.path })));
    else out.push({ path, size: file.size, read: async () => new Uint8Array(await file.arrayBuffer()) });
  }
  return out.filter((f) => !JUNK.test(f.path));
}

/** [pins]: everything that is code is a code pin, but for pages with nothing to run. Otherwise a web page that is mostly text is an article. */
export async function sort(files: Packed[], pins = false, step: (done: number, all: number) => void = () => {}, how: How = ""): Promise<Batch> {
  files = [...files].sort((a, b) => a.path.localeCompare(b.path, "en", { numeric: true }));
  const { codes, split, lists } = await apart(files, how), used = new Set<string>(lists), articles = new Map<string, Loose[]>();
  let found: (Found & { names: string[] })[] = [];
  for (const c of codes) {
    const pin = c.big ?? joined(c.files), pages = c.files.filter((f) => /^html?$/.test(ending(f.path))), alone = nameOf(c.path) !== "" ? c.path : c.path.slice(0, -1);
    if (!c.big && pages.length && (pins ? pages.every((f) => onlyReads(decode(f.bytes))) : !pages.some((f) => isApp(decode(f.bytes))))) { for (const f of pages) articles.set(f.path, pages.length > 1 ? [f] : c.files); continue; }
    c.all.forEach((x) => used.add(x));
    const titled = pin.kind === "web" ? /<title[^>]*>([^<]{2,140})/i.exec(pin.page)?.[1]?.replace(/\s+/g, " ").trim() : "";
    found.push({ kind: "pin", path: alone, title: (titled || titleOf(alone)).slice(0, TITLE_MOST), text: "", tags: [], names: [], pictures: [], pin, files: c.all, web: pages.length ? c.files : null });
  }
  // Code that was saved as text.
  for (const f of files) if (ending(f.path) === "txt" && !used.has(f.path) && f.size <= 5 * 1024 * 1024) {
    const raw = await f.read().then(decode, () => ""), code = /^\s*(?:<!doctype html|<html\b)/i.test(raw) || (pins && ["html", "tsx"].includes(kindOf(raw)));
    if (!code) continue;
    used.add(f.path);
    found.push({ kind: "pin", path: f.path, title: (/<title[^>]*>([^<]{2,140})/i.exec(raw)?.[1]?.replace(/\s+/g, " ").trim() || titleOf(f.path)).slice(0, TITLE_MOST), text: "", tags: [], names: [], pictures: [], pin: pasted(raw), files: [f.path], web: null });
  }
  const notes = new Set(files.filter((f) => /^(?:readme|licen[cs]e|changelog|notice)(?:\.\w+)?$/i.test(nameOf(f.path)) && used.size).map((f) => f.path));
  const texts = files.filter((f) => WORDS.includes(ending(f.path)) && !used.has(f.path) && !notes.has(f.path)), pictures = files.filter((f) => PICTURES.includes(ending(f.path)) && !used.has(f.path));
  const all = texts.length + found.length;
  if (!all) throw new Error("There is nothing to post in here. Use Word (.docx), web page (.html), text (.txt) or Markdown (.md) files, or code.");
  if (all > MOST_POSTS) throw new Error(`That is ${all} posts. Drop up to ${MOST_POSTS} at a time.`);
  for (const f of texts) {
    step(found.length, all);
    const web = articles.get(f.path) ?? null;
    try {
      if (f.size > FILE_MOST) throw new Error("too big");
      found.push({ ...(await article(f.path, await f.read())), web, files: web ? [f.path] : [] });
    } catch (e) { found.push({ kind: "article", path: f.path, title: titleOf(f.path), text: "", tags: [], names: [], pictures: [], pin: null, web, files: [], broken: e instanceof Error && e.message === OLD_WORD ? OLD_WORD : UNREAD }); }
  }
  // One file with all the articles in it again is no article.
  const starts = found.filter((x) => x.text).map((x) => ({ x, start: plain(x.text.slice(0, 160)) })).filter((s) => s.start.length > 30);
  const copies = found.filter((x) => { if (x.kind === "pin" || x.text.length < 500) return false; const t = plain(x.text); return starts.filter((s) => s.x !== x && t.includes(s.start)).length >= 3; });
  found = found.filter((x) => !copies.includes(x));
  const by = new Map(pictures.map((p) => [p.path, p])), got = match(found, pictures.map((p) => p.path)), taken = new Set(got.flat());
  return {
    // A picture beside the article comes before those inside its Word file.
    found: found.map(({ names: _, ...a }, i) => ({ ...a, pictures: got[i]!.length ? got[i]!.map((p) => by.get(p)!) : a.pictures })).sort((a, b) => a.path.localeCompare(b.path, "en", { numeric: true })),
    spare: pictures.filter((p) => !taken.has(p.path)),
    other: files.filter((f) => (lists.includes(f.path) || !used.has(f.path)) && ![...texts.filter((t) => !copies.some((x) => x.path === t.path)), ...pictures].includes(f) && ending(f.path) !== "css").map((f) => f.path),
    split,
  };
}

/** One file as an article. */
async function article(path: string, bytes: Uint8Array<ArrayBuffer>): Promise<Found & { names: string[] }> {
  const end = ending(path), zipped = bytes[0] === 0x50 && bytes[1] === 0x4b;
  // A .doc is often a web page or a new Word file under the old name. A real old one can't be opened in a browser.
  if (end === "doc" && bytes[0] === 0xd0 && bytes[1] === 0xcf) throw new Error(OLD_WORD);
  const doc = end === "docx" || (end === "doc" && zipped) ? await word(new Blob([bytes])) : null, said = doc ? "" : decode(bytes);
  if (end === "doc" && !doc && !/<(?:html|body|p)\b/i.test(said)) throw new Error(OLD_WORD);
  const web = /^(?:html?|doc)$/.test(end) && !doc ? page(said) : null, raw = doc?.text ?? web?.text ?? said;
  const names = doc ? [] : web ? web.pictures : [...raw.matchAll(/!\[[^\]]*]\(\s*<?([^)>\s]+)/g)].map((m) => addressed(m[1]!));
  const words = take(raw, path, doc?.title ?? web?.title);
  return { kind: "article", path, ...words, tags: words.tags.length || !web?.section ? words.tags : [asTag(web.section)], names, pin: null, web: null, files: [], pictures: (doc?.pictures ?? []).filter((p) => PICTURES.includes(ending(p.path))) };
}

/** A web page the other way: an article as a code pin, or a code pin as an article. */
export async function turned(x: Item): Promise<Partial<Item>> {
  if (x.kind === "article") return { kind: "pin", pin: joined(x.web!), brought: null };
  const pin = joined(x.web!), main = pin.kind === "web" ? pin.page : "", { title, text, tags } = await article("page.html", new TextEncoder().encode(main));
  return { kind: "article", text, title: x.title || title, tags: x.tags.length ? x.tags : tags };
}

// ------------------------------------------------------------------ what stands on the page

export type Picture = { name: string; blob: Blob; url: string };
export type Item = {
  id: string; kind: "article" | "pin"; path: string; pin: Pin | null; web: Loose[] | null;
  /** The libraries the code names, fetched to travel with it. */
  brought: Brought | null;
  title: string; text: string; tags: string[];
  /** The ones it could have. More than one: staff pick. */
  pictures: Picture[]; picture: Picture | null;
  /** Staff said it goes without one. */
  bare: boolean; broken: string;
  /** Of a code pin: its files, what its test run said, and whether staff post it with its errors. */
  files: string[]; trial: Trial | null; anyway: boolean;
  /** Hashtags haven't been looked for yet. */
  looking: boolean;
  state: "" | "going" | "posted" | "failed" | "out"; why: string;
  /** Its post, once it is up. */
  post: string;
  /** Goes up as a new post, though the same one was sent before. */
  again: string;
};

/** What has to be settled before it can go: a short name for the list, and what to do. */
export function wants(x: Item): { short: string; long: string; what: "words" | "title" | "picture" | "tags" | "fault" } | null {
  const n = x.kind === "pin" ? 1 : write(read(x.text)).length;
  if (x.pin?.kind === "no" && x.kind === "pin") return { short: "Can’t run", long: x.pin.why, what: "words" };
  if (x.kind === "pin" && x.trial?.state === "errors" && !x.anyway) return { short: "Has errors", long: `The test run found ${x.trial.faults.length === 1 ? "an error" : `${x.trial.faults.length} errors`}. Fix the code and drop it again, or leave it out.`, what: "fault" };
  if (x.kind === "article" && x.broken && !x.text.trim()) return { short: "Can’t be read", long: x.broken, what: "words" };
  if (!n) return { short: "No text", long: "There is no text in this file. Paste it below, or leave it out.", what: "words" };
  if (n > MOST_LETTERS) return { short: "Too long", long: `${n.toLocaleString("en-US")} letters. The most is ${MOST_LETTERS.toLocaleString("en-US")}. Shorten the text below.`, what: "words" };
  if (x.title.trim().length < 2) return { short: "No title", long: "It needs a title.", what: "title" };
  // The app draws a code pin's card itself, so a picture is only extra there.
  if (!x.picture && !x.bare && x.pictures.length > 1) return { short: `${x.pictures.length} pictures`, long: "The app shows one picture. Choose which.", what: "picture" };
  if (!x.picture && !x.bare && x.kind === "article") return { short: "No picture", long: "No picture was found for this article.", what: "picture" };
  if (!x.looking && !x.tags.length) return { short: "No hashtag", long: "No hashtag fits the text. Type at least one.", what: "tags" };
  return null;
}
export const ready = (x: Item) => !x.state && !x.looking && !wants(x);
export const toSend = (x: Item) => { const parts = read(x.text); return { title: x.title.trim(), text: write(parts), description: lead(parts) }; };

export const sha256 = async (b: ArrayBuffer) => [...new Uint8Array(await crypto.subtle.digest("SHA-256", b))].map((x) => x.toString(16).padStart(2, "0")).join("");

/** The same article into the same place has the same id, also after the page was closed, so it is never posted twice. */
export async function requestId(x: Item, as: string): Promise<string> {
  const { title, text } = toSend(x), code = x.kind === "pin" && x.pin && x.pin.kind !== "no" ? await sha256(posted(x.pin).buffer) : "";
  return (await sha256(new TextEncoder().encode(JSON.stringify([as, title, code || text, x.again])).buffer)).slice(0, 40);
}

/** Which group a code pin is in after its test run. */
export type Group = "works" | "errors" | "cannot" | "untried" | "testing";
export const groupOf = (x: Item): Group | null => (x.kind !== "pin" ? null : x.pin?.kind === "no" ? "cannot" : x.trial?.state ?? "testing");

/** How many of these articles carry each hashtag, most first. */
export function filled(items: Item[]): [string, number][] {
  const n = new Map<string, number>();
  for (const x of items) if (x.state !== "out") for (const t of x.tags) n.set(t, (n.get(t) ?? 0) + 1);
  return [...n].sort((a, b) => b[1] - a[1] || a[0].localeCompare(b[0]));
}
