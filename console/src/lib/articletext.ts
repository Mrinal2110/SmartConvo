// An article is plain text: paragraphs with an empty line between them, and "## " in front of a heading. The same rules as the
// app (communities/ArticleText.kt), so what staff see here is what readers get.

export type Para = { heading: boolean; text: string };
/** The most letters the server takes in one article (rules.py MAX_TEXT_UPDATE). */
export const MOST_LETTERS = 20_000;

const HEADING = /^#{1,6}\s+(.+?)\s*#*$/;
const BOLD_LINE = /^(\*\*|__|\*)(?!\s)([^*]+)\1:?$/;
const RULE = /^([-*_=]\s*){3,}$/;
const LISTED = /^([#>*\-•]|\d+[.)])\s/;

const plain = (t: string) => t.replace(/!?\[([^\]]*)]\([^)]*\)/g, "$1").replace(/(\*\*|__)(.+?)\1/g, "$2")
  .replace(/(^|[\s(])[*_](\S(?:.*?\S)?)[*_](?=$|[\s).,;:!?])/g, "$1$2").replace(/`([^`]+)`/g, "$1").replace(/\s+/g, " ").trim();

export function read(raw: string): Para[] {
  return raw.replace(/\r\n?/g, "\n").split(/\n\s*\n/).flatMap((block) => {
    const lines = block.split("\n").map((l) => l.trim()).filter(Boolean);
    // Lines that an email program cut at the same width belong together.
    const cut = lines.length > 2 && lines.slice(0, -1).every((l) => l.length >= 50 && l.length <= 90 && !LISTED.test(l));
    return (cut ? [lines.join(" ")] : lines).filter((l) => !RULE.test(l)).map((line): Para => {
      const bold = BOLD_LINE.exec(line)?.[2], head = HEADING.exec(line)?.[1] ?? (bold && bold.length <= 90 && !".,;".includes(bold.at(-1)!) ? bold : null);
      return head ? { heading: true, text: plain(head) } : { heading: false, text: plain(line.replace(/^[-*]\s+/, "• ").replace(/^>\s?/, "")) };
    });
  }).filter((p) => p.text);
}

export const write = (parts: Para[]) => parts.map((p) => (p.heading ? `## ${p.text}` : p.text)).join("\n\n");
/** Reading time, at 200 words a minute. */
export const minutes = (parts: Para[]) => Math.max(1, Math.round(parts.reduce((t, p) => t + p.text.split(" ").filter(Boolean).length, 0) / 200));

/** The first words, for the post on Home. */
export function lead(parts: Para[]): string {
  const t = parts.find((p) => !p.heading)?.text ?? "";
  if (t.length <= 240) return t;
  const s = t.slice(0, 240), at = s.lastIndexOf(" ");
  return `${at < 0 ? s : s.slice(0, at)}…`;
}
