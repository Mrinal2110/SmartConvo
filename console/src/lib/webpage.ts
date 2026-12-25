// The words of a web page (.html), as an article: its title, headings, paragraphs and lists, and the pictures it names. The page
// is only read as text: nothing in it runs or loads.

const NAMED: Record<string, string> = { amp: "&", lt: "<", gt: ">", quot: '"', apos: "'", nbsp: " ", ndash: "–", mdash: "—", lsquo: "‘", rsquo: "’", ldquo: "“", rdquo: "”", hellip: "…", bull: "•", middot: "·", copy: "©", reg: "®", trade: "™",
  deg: "°", times: "×", euro: "€", pound: "£", cent: "¢", eacute: "é", egrave: "è", agrave: "à", aacute: "á", ccedil: "ç", ntilde: "ñ", ouml: "ö", uuml: "ü", auml: "ä", oacute: "ó", iacute: "í", uacute: "ú", frac12: "½", shy: "", zwnj: "", zwj: "" };
const letter = (n: number) => { try { return String.fromCodePoint(n); } catch { return ""; } };
const said = (t: string) => t.replace(/&(?:#x([0-9a-f]+)|#(\d+)|(\w+));/gi, (all, hex?: string, n?: string, name?: string) => (hex ? letter(parseInt(hex, 16)) : n ? letter(Number(n)) : NAMED[name!] ?? NAMED[name!.toLowerCase()] ?? all));
const flat = (t: string) => said(t.replace(/<[^>]*>/g, " ")).replace(/\s+/g, " ").trim();

const SILENT = /<(script|style|template|noscript|svg|nav|footer|aside|form|button|iframe|head)\b[\s\S]*?<\/\1\s*>/gi;
const TAG = /<(\/?)([a-z][a-z0-9]*)\b((?:[^>"']|"[^"]*"|'[^']*')*)>/gi;
const BREAKS = new Set("p div br li ul ol h1 h2 h3 h4 h5 h6 tr table section article header main blockquote pre figure figcaption dt dd hr body".split(" "));

export function page(html: string): { title: string; text: string; pictures: string[]; /** "Food", where the page says "Food · 12 / 100". */ section: string } {
  const whole = html.replace(/<!--[\s\S]*?-->/g, "").replace(/<\?xml[\s\S]*?\?>|<o:p>[\s\S]*?<\/o:p>/gi, "");
  const named = flat(/<title\b[^>]*>([\s\S]*?)<\/title>/i.exec(whole)?.[1] ?? "");
  let body = whole.replace(SILENT, " ");
  // What stands around the article on a saved page, menus and the like, isn't part of it.
  const own = [...body.matchAll(/<article\b[^>]*>([\s\S]*?)<\/article\s*>/gi)];
  body = own.length === 1 ? own[0]![1]! : /<main\b[^>]*>([\s\S]*?)<\/main\s*>/i.exec(body)?.[1] ?? body;
  // A header without a heading is the way back to the list. It can name the section.
  let section = "";
  body = body.replace(/<header\b[^>]*>([\s\S]*?)<\/header\s*>/gi, (all, x: string) => {
    if (/<h[1-6]\b/i.test(x)) return all;
    section ||= /^(\p{L}[\p{L} &-]{1,28}?)\s*[·|/–—-]\s*\d+/u.exec(flat(x.replace(/<a\b[\s\S]*?<\/a\s*>/gi, " ")))?.[1] ?? "";
    return " ";
  });
  const heads = [...body.matchAll(/<h1\b[^>]*>([\s\S]*?)<\/h1\s*>/gi)], title = heads.length === 1 ? flat(heads[0]![1]!) : "";
  if (title) body = body.replace(heads[0]![0], "");
  const pictures: string[] = [], lines: string[] = [];
  let line = "", head = false, item = false, at = 0;
  const flush = () => {
    const t = said(line).replace(/\s+/g, " ").trim();
    if (t) { lines.push(head ? `## ${t}` : item ? `• ${t}` : t); item = false; }
    line = "";
  };
  for (const m of body.matchAll(TAG)) {
    line += body.slice(at, m.index);
    at = m.index + m[0].length;
    const tag = m[2]!.toLowerCase(), close = !!m[1];
    if (tag === "img" && !close) { const src = /(?:^|\s)src\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))/i.exec(m[3]!), to = src?.[1] ?? src?.[2] ?? src?.[3]; if (to && !/^data:/i.test(to)) pictures.push(picture(to)); }
    if (tag === "td" || tag === "th") line += " ";
    if (!BREAKS.has(tag)) continue;
    flush();
    if (/^h[1-6]$/.test(tag)) head = !close;
    if (tag === "li") item = !close;
  }
  line += body.slice(at);
  flush();
  return { title: title || named, text: lines.join("\n\n"), pictures, section };
}
const picture = (src: string) => { const t = said(src).split(/[?#]/)[0]!; try { return decodeURIComponent(t); } catch { return t; } };
