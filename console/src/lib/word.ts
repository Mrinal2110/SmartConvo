// The words and pictures of a Word file (.docx), as an article: headings, paragraphs and lists. Tables become lines.
import { type Packed, unzip } from "./unzip";

export type WordText = { title: string; text: string; pictures: Packed[] };

const TOKEN = /<(\/?)(w:[A-Za-z]+|a:blip|v:imagedata)\b([^>]*?)(\/?)>|([^<]+)/g;
const said = (t: string) => t.replace(/&#x([0-9a-f]+);/gi, (_, n: string) => String.fromCodePoint(parseInt(n, 16))).replace(/&#(\d+);/g, (_, n: string) => String.fromCodePoint(Number(n)))
  .replaceAll("&lt;", "<").replaceAll("&gt;", ">").replaceAll("&quot;", '"').replaceAll("&apos;", "'").replaceAll("&amp;", "&");
const value = (a: string, n = "w:val") => new RegExp(`(?:^|\\s)${n}="([^"]*)"`).exec(a)?.[1];
const isOn = (a: string) => !/^(?:0|false|off|none)$/.test(value(a) ?? "1");

/** Which of the file's styles are headings, and which is the title. Word names them in English inside, whatever language it shows. */
function looks(styles: string): Map<string, "title" | "heading"> {
  const out = new Map<string, "title" | "heading">();
  for (const [, a, body] of styles.matchAll(/<w:style\b([^>]*)>([\s\S]*?)<\/w:style>/g)) {
    const id = value(a!, "w:styleId"), called = (/<w:name\b[^>]*w:val="([^"]*)"/.exec(body!)?.[1] ?? "").toLowerCase();
    if (id && called === "title") out.set(id, "title");
    else if (id && /^heading \d$/.test(called)) out.set(id, "heading");
  }
  return out;
}

export async function word(file: Blob): Promise<WordText> {
  const parts = new Map((await unzip(file)).map((p) => [p.path, p]));
  const text = async (path: string) => { const p = parts.get(path); return p && p.size <= 20 * 1024 * 1024 ? new TextDecoder().decode(await p.read()) : ""; };
  const body = await text("word/document.xml");
  if (!body) throw new Error("no words");
  const style = looks(await text("word/styles.xml"));
  const links = new Map([...(await text("word/_rels/document.xml.rels")).matchAll(/<Relationship\b([^>]*)>/g)].map(([, a]) => [value(a!, "Id"), value(a!, "Target")]));

  const lines: { kind: "title" | "heading" | "text"; text: string }[] = [], shown: string[] = [];
  let line = "", kind: "title" | "heading" | "text" = "text", listed = false, inText = false, inRun = false, runBold = false, allBold = true, some = false;
  // A drawing stands twice in the file, the second time for old versions of Word.
  for (const [, close, tag, a = "", alone, words] of body.replace(/<mc:Fallback>[\s\S]*?<\/mc:Fallback>/g, "").matchAll(TOKEN)) {
    if (words !== undefined) { if (inText) { line += said(words); if (words.trim()) { some = true; allBold &&= runBold; } } continue; }
    if (tag === "w:t") inText = !close && !alone;
    else if (tag === "w:r") { inRun = !close; if (!close) runBold = false; }
    else if (tag === "w:b" && inRun) runBold = isOn(a);
    else if (tag === "w:tab" && inRun) line += " ";
    else if (tag === "w:br" && inRun) line += "\n";
    else if (tag === "w:pStyle") kind = style.get(value(a) ?? "") ?? "text";
    else if (tag === "w:numId") listed = value(a) !== "0";
    else if ((tag === "a:blip" || tag === "v:imagedata") && !close) {
      const to = links.get(value(a, "r:embed") ?? value(a, "r:id"));
      if (to) shown.push(to.startsWith("/") ? to.slice(1) : `word/${to}`);
    } else if (tag === "w:p" && (close || alone)) {
      for (const l of line.split("\n").map((x) => x.replace(/\s+/g, " ").trim()).filter(Boolean))
        lines.push({ kind: kind === "text" && some && allBold && !listed && l.length <= 90 && !/[.,;]$/.test(l) ? "heading" : kind, text: kind === "text" && listed ? `• ${l}` : l });
      line = ""; kind = "text"; listed = false; allBold = true; some = false;
    }
  }
  const at = lines.findIndex((l) => l.kind === "title"), title = at >= 0 ? lines.splice(at, 1)[0]!.text : "";
  return {
    title, text: lines.map((l) => (l.kind === "text" ? l.text : `## ${l.text}`)).join("\n\n"),
    pictures: [...new Set(shown)].map((p) => parts.get(p)).filter((p) => !!p),
  };
}
