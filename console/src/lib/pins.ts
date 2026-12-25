// A folder with many code pins in it: which files belong together. A folder with an index.html is one pin, and so are the few
// pages of one site. A folder with three or more pages that each do something by themselves holds as many pins, also when a
// list page leads to them (Mrinal, 25 Dec: 50 pins with a list came in as one). Staff can turn either choice around.
import { attribute, BIG, ending, type Loose, MOST_BYTES, MOST_FILES, nameOf, type Pin, textOf } from "./pin";
import type { Packed } from "./unzip";

/** [path]: the file or folder it is named after, a folder with "/" at its end. [all]: every path it takes. */
export type Code = { path: string; files: Loose[]; all: string[]; big?: Extract<Pin, { kind: "no" }> };
/** Nothing: as it looks best. "each": every page is a pin. "one": pages that lead to each other stay together. */
export type How = "" | "each" | "one";
/** [split]: pages that lead to each other were taken as posts of their own. [lists]: pages that only lead to the others. */
export type Apart = { codes: Code[]; split: boolean; lists: string[] };

const PAGE = /^html?$/, PART = /^(?:jsx|tsx|py|js|mjs)$/, DOCUMENT = /^(?:docx?|zip|pdf)$/;
const READ = 5 * 1024 * 1024, MANY = 3, NO_SITE = 8;
const isPage = (f: { path: string }) => PAGE.test(ending(f.path)), isIndex = (f: { path: string }) => /^index\.html?$/i.test(nameOf(f.path));
const stem = (path: string) => nameOf(path).replace(/\.[^.]*$/, "").toLowerCase(), folder = (path: string) => path.slice(0, path.lastIndexOf("/") + 1);
const LINK = /(?:["'(]\s*)((?:\.\.\/)+[^"'()\s?#]+)/g;

export async function apart(files: Packed[], how: How = ""): Promise<Apart> {
  const words = new Map<string, string>(), codes: Code[] = [], by = new Map(files.map((f) => [f.path.toLowerCase(), f]));
  const lists: string[] = [];
  let split = false;
  for (const f of files) if (/^(?:html?|jsx|tsx|ts|py|m?js|css)$/.test(ending(f.path)) && f.size <= READ) { try { words.set(f.path, textOf(await f.read())); } catch { /* it is left out below */ } }

  const add = async (path: string, L: Packed[], more: string[] = []) => {
    const base = path.endsWith("/") ? path : folder(path), got = new Set(L);
    for (const f of got) for (const m of (words.get(f.path) ?? "").matchAll(LINK)) { // what it shares with others: "../shared/look.css"
      let at = folder(f.path), to = m[1]!;
      while (to.startsWith("../")) { at = folder(at.slice(0, -1)); to = to.slice(3); }
      const y = by.get((at + to).toLowerCase());
      if (y && !isPage(y)) got.add(y);
    }
    const now = [...got], all = [...now.map((f) => f.path), ...more];
    if (now.length > MOST_FILES || now.reduce((t, f) => t + f.size, 0) > MOST_BYTES) return void codes.push({ path, files: [], all, big: { kind: "no", why: BIG, count: now.length } });
    try {
      codes.push({ path, all, files: wired(await Promise.all(now.map(async (f) => ({ path: f.path.startsWith(base) ? f.path.slice(base.length) : nameOf(f.path), bytes: await f.read() })))) });
    } catch { codes.push({ path, files: [], all, big: { kind: "no", why: "One of its files can’t be read.", count: now.length } }); }
  };

  const look = async (at: string, L: Packed[]): Promise<void> => {
    const loose = L.filter((f) => !f.path.slice(at.length).includes("/")), pages = loose.filter(isPage);
    const rest = L.filter((f) => !loose.includes(f)), folders = [...new Set(rest.map((f) => f.path.slice(0, f.path.indexOf("/", at.length) + 1)))];
    const index = pages.find(isIndex), project = loose.some((f) => nameOf(f.path) === "package.json");
    /** Something in this folder can run by itself, so it isn't only what the pages beside it need. */
    const holding = new Set(folders.filter((d) => rest.some((f) => f.path.startsWith(d) && (isPage(f) || /^(?:jsx|tsx|py)$/.test(ending(f.path)) || nameOf(f.path) === "package.json"))));
    const names = (text: string, f: Packed) => {
      const near = f.path.slice(at.length), n = holding.has(at + near.slice(0, near.indexOf("/") + 1)) || (isIndex(f) && near.includes("/")) ? near : nameOf(f.path);
      return text.includes(n) || text.includes(encodeURI(n));
    };
    // CodePen gives the same work twice: as it was written (src) and as it runs (dist).
    const dist = ["dist", "build", "out"].map((d) => `${at}${d}/`).find((d) => L.some((f) => f.path === `${d}index.html`));
    if (at && !index && dist && (project || folders.includes(`${at}src/`))) return add(at, L.filter((f) => f.path.startsWith(dist)), L.filter((f) => !f.path.startsWith(dist)).map((f) => f.path));

    const inside = L.filter((f) => isPage(f) && f !== index), alone = inside.filter((f) => { const t = words.get(f.path) ?? ""; return isApp(t) || reads(t) || /<style\b/i.test(t); });
    const leads = (f: Packed) => inside.filter((x) => x !== f && names(words.get(f.path) ?? "", x)).length;
    // The few pages of one site all lead to most of the others. Nobody drops a site of many pages to have it as one post.
    const site = inside.length > 1 && inside.length < NO_SITE && inside.filter((f) => leads(f) >= (inside.length - 1) / 2).length > inside.length * 0.6;
    const many = how === "each" ? inside.length > 0 : how !== "one" && !dist && alone.length >= MANY && !site;
    if (at && !many && (project || (index && pages.every((p) => p === index || names(words.get(index.path) ?? "", p)))))
      return add(at, L.filter((f) => !DOCUMENT.test(ending(f.path))));
    if (many && (project || inside.some((f) => leads(f) > 0) || (index && leads(index) > 0))) split = true;

    const left = new Set(L), needs = (f: Packed) => { // the file and all it leads to, step by step
      const got = new Set([f]);
      for (const x of got) {
        const text = words.get(x.path);
        if (!text) continue;
        for (const y of L) if (!got.has(y) && !(many && isPage(y)) && !DOCUMENT.test(ending(y.path)) && (names(text, y) || folders.some((d) => y.path.startsWith(d) && !holding.has(d) && text.includes(d.slice(at.length))))) got.add(y);
      }
      for (const y of loose) if (y !== f && /^(?:css|m?js)$/.test(ending(y.path)) && stem(y.path) === stem(f.path)) got.add(y); // ball.html, ball.css, ball.js
      return got;
    };
    for (const p of pages) {
      if (!left.has(p)) continue;
      if (many && p === index && leads(p) >= Math.min(MANY, inside.length)) { left.delete(p); lists.push(p.path); continue; } // only a list of the others
      const group = needs(p);
      if (!many) for (const q of pages) if (!group.has(q) && left.has(q)) { const g = needs(q); if ([...g].some((x) => pages.includes(x) && group.has(x))) g.forEach((x) => group.add(x)); }
      group.forEach((x) => { if (isPage(x) || PART.test(ending(x.path))) left.delete(x); });
      await add(p.path, [p, ...[...group].filter((x) => x !== p)]);
    }
    const listed = index && lists.includes(index.path) ? words.get(index.path) ?? "" : "";
    for (const f of loose) if (left.has(f) && PART.test(ending(f.path)) && !(listed && names(listed, f))) { // the list page's own script is no pin
      const css = loose.filter((x) => ending(x.path) === "css" && stem(x.path) === stem(f.path));
      await add(f.path, [f, ...css]);
    }
    for (const d of folders) {
      const inside = rest.filter((f) => f.path.startsWith(d) && left.has(f));
      if (holding.has(d) || (!pages.length && inside.some((f) => PART.test(ending(f.path))))) await look(d, inside);
    }
  };
  // The folder that was dropped, when everything is in it, is the place to look.
  const top = files[0]?.path.includes("/") ? files[0].path.slice(0, files[0].path.indexOf("/") + 1) : "";
  await look(top && files.every((f) => f.path.startsWith(top)) ? top : "", files);
  return { codes, split, lists };
}

/** Styles and scripts that lie beside a page as "ball.css" or "style.css", though the page doesn't name them: CodePen keeps the three apart. */
function wired(L: Loose[]): Loose[] {
  const pages = L.filter(isPage), page = pages[0];
  if (pages.length !== 1 || !page) return L;
  let text = textOf(page.bytes);
  const here = folder(page.path);
  for (const f of L) {
    const end = ending(f.path), usual = end === "css" ? /^(?:styles?|main|index)$/ : /^(?:scripts?|main|index|app)$/;
    if (folder(f.path) !== here || !/^(?:css|js)$/.test(end) || !(stem(f.path) === stem(page.path) || usual.test(stem(f.path))) || text.includes(nameOf(f.path))) continue;
    // A page that brings its own code of that sort is whole as it is.
    if (end === "css" ? /<style\b|<link\b[^>]*stylesheet/i.test(text) : (text.match(/<script\b[^>]*>/gi) ?? []).some((t) => !/^https?:|^\/\//.test(attribute(t, "src") ?? ""))) continue;
    text += end === "css" ? `\n<link rel="stylesheet" href="${nameOf(f.path)}">` : `\n<script src="${nameOf(f.path)}"></script>`;
  }
  return L.map((f) => (f === page ? { ...f, bytes: new TextEncoder().encode(text) } : f));
}

const RUNS = /<script\b(?![^>]*type\s*=\s*["']?application\/(?:ld\+)?json)(?:[^>"']|"[^"]*"|'[^']*')*>/gi;
const COUNTED = /googletagmanager|google-analytics|gtag\(|adsbygoogle|disqus|platform\.twitter|connect\.facebook/i;

/** A page made to do something, not to be read. */
export function isApp(html: string): boolean {
  if (/<canvas\b/i.test(html)) return true;
  const scripts = [...html.matchAll(RUNS)].filter((m) => !COUNTED.test(html.slice(m.index, m.index + 600)));
  if (!scripts.length) return /@keyframes|<svg\b[\s\S]*<animate/i.test(html) && !reads(html);
  return /<(?:button|input|select|textarea)\b|\bid\s*=\s*["']?root\b/i.test(html) || !reads(html);
}
/** Only words and pictures, nothing that runs. */
export const onlyReads = (html: string) => !/<script\b/i.test(html) && !isApp(html) && reads(html);
/** Three real paragraphs make something to read. */
const reads = (html: string) => (html.match(/<p\b[^>]*>[\s\S]*?<\/p>/gi) ?? []).filter((p) => p.replace(/<[^>]*>/g, "").trim().length >= 40).length >= 3;
