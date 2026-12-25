// A folder with many code pins in it: which files belong together. A folder with an index.html or a package.json is one pin. Pages
// that lead to each other are one pin, with the styles, scripts and pictures they name. Any other piece of code is its own.
import { BIG, ending, type Loose, MOST_BYTES, MOST_FILES, nameOf, type Pin, textOf } from "./pin";
import type { Packed } from "./unzip";

/** [path]: the file or folder it is named after, a folder with "/" at its end. [all]: every path it takes. */
export type Code = { path: string; files: Loose[]; all: string[]; big?: Extract<Pin, { kind: "no" }> };

const PAGE = /^html?$/, PART = /^(?:jsx|tsx|py|js|mjs)$/, DOCUMENT = /^(?:docx?|zip|pdf)$/;
const READ = 5 * 1024 * 1024;

export async function apart(files: Packed[]): Promise<Code[]> {
  const words = new Map<string, string>(), out: Code[] = [];
  for (const f of files) if (/^(?:html?|jsx|tsx|ts|py|m?js|css)$/.test(ending(f.path)) && f.size <= READ) { try { words.set(f.path, textOf(await f.read())); } catch { /* it is left out below */ } }

  const add = async (path: string, L: Packed[]) => {
    const all = L.map((f) => f.path), base = path.endsWith("/") ? path : path.slice(0, path.lastIndexOf("/") + 1);
    if (L.length > MOST_FILES || L.reduce((t, f) => t + f.size, 0) > MOST_BYTES) return void out.push({ path, files: [], all, big: { kind: "no", why: BIG, count: L.length } });
    try { out.push({ path, all, files: await Promise.all(L.map(async (f) => ({ path: f.path.slice(base.length), bytes: await f.read() }))) }); } catch { out.push({ path, files: [], all, big: { kind: "no", why: "One of its files can’t be read.", count: L.length } }); }
  };

  const look = async (at: string, L: Packed[]): Promise<void> => {
    const loose = L.filter((f) => !f.path.slice(at.length).includes("/")), pages = loose.filter((f) => PAGE.test(ending(f.path)));
    const rest = L.filter((f) => !loose.includes(f)), folders = [...new Set(rest.map((f) => f.path.slice(0, f.path.indexOf("/", at.length) + 1)))];
    const index = pages.find((f) => /^index\.html?$/i.test(nameOf(f.path)));
    const names = (text: string, f: Packed) => { const n = nameOf(f.path); return text.includes(n) || text.includes(encodeURI(n)); };
    if (at && (loose.some((f) => nameOf(f.path) === "package.json") || (index && pages.every((p) => p === index || names(words.get(index.path) ?? "", p)))))
      return add(at, L.filter((f) => !DOCUMENT.test(ending(f.path))));

    const left = new Set(L), needs = (f: Packed) => { // the file and all it leads to, step by step
      const got = new Set([f]);
      for (const x of got) {
        const text = words.get(x.path);
        if (!text) continue;
        for (const y of L) if (!got.has(y) && !DOCUMENT.test(ending(y.path)) && (names(text, y) || folders.some((d) => y.path.startsWith(d) && !holds(d) && text.includes(d.slice(at.length))))) got.add(y);
      }
      return got;
    };
    /** Something in this folder can run by itself, so it isn't only what the pages beside it need. */
    const holds = (d: string) => rest.some((f) => f.path.startsWith(d) && (PAGE.test(ending(f.path)) || /^(?:jsx|tsx|py)$/.test(ending(f.path)) || nameOf(f.path) === "package.json"));
    for (const p of pages) {
      if (!left.has(p)) continue;
      const group = needs(p);
      for (const q of pages) if (!group.has(q) && left.has(q)) { const g = needs(q); if ([...g].some((x) => pages.includes(x) && group.has(x))) g.forEach((x) => group.add(x)); }
      group.forEach((x) => { if (PAGE.test(ending(x.path)) || PART.test(ending(x.path))) left.delete(x); });
      await add(p.path, [p, ...[...group].filter((x) => x !== p)]);
    }
    for (const f of loose) if (left.has(f) && PART.test(ending(f.path))) {
      const css = loose.filter((x) => ending(x.path) === "css" && nameOf(x.path).replace(/\.css$/i, "") === nameOf(f.path).replace(/\.[^.]*$/, ""));
      await add(f.path, [f, ...css]);
    }
    for (const d of folders) {
      const inside = rest.filter((f) => f.path.startsWith(d) && left.has(f));
      if (holds(d) || (!pages.length && inside.some((f) => PART.test(ending(f.path))))) await look(d, inside);
    }
  };
  // The folder that was dropped, when everything is in it, is the place to look.
  const top = files[0]?.path.includes("/") ? files[0].path.slice(0, files[0].path.indexOf("/") + 1) : "";
  await look(top && files.every((f) => f.path.startsWith(top)) ? top : "", files);
  return out;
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
/** Three real paragraphs make something to read. */
const reads = (html: string) => (html.match(/<p\b[^>]*>[\s\S]*?<\/p>/gi) ?? []).filter((p) => p.replace(/<[^>]*>/g, "").trim().length >= 40).length >= 3;
