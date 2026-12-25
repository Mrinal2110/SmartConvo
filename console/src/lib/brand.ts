import type { Brand } from "./types";

/** The name and the logo of the panel and the app. They are set on the page Name and logo and come with the sign-in (/me).
 *  This copy is what a computer shows before its first sign-in. It is the same as cloud/smartcloud/communities/brand.py. */
export const FIRST: Brand = {
  name: "folenzo", view: "0 0 96 96",
  path: "M7.98 10.69L19.34 10.69L19.34 0L66.51 0L88.02 21.35L88.02 85.39L76.7 85.39L76.7 96L7.98 96ZM13.37 16L19.34 16L19.34 28.02L24.64 28.02L24.64 5.22L62.69 5.22L62.69 25.28L82.67 25.28L82.67 80L24.64 80L24.64 73.45L19.34 73.45L19.34 85.39L71.4 85.39L71.4 90.69L13.37 90.69ZM68.08 8.95L79.19 19.9L68.08 19.9ZM19.34 32L54.2 32L46.49 39.96L27.88 39.96L27.88 48L39.98 48L35.92 52.23L39.73 55.96L27.88 55.96L27.88 69.39L19.34 69.39ZM50.84 42.86L53.41 45.6L46.78 52.23L53.41 58.86L50.84 61.68L41.47 52.23ZM61.37 39.67L65.22 39.67L57.97 64.75L54.2 64.75ZM68.46 42.86L77.95 52.23L68.46 61.68L65.97 58.86L72.56 52.23L65.97 45.6Z",
  word_view: "0 0 407.41 96",
  word_path: "M9.89 15.9L25.41 0L25.41 15.9ZM25.41 0L39.55 0L39.55 12.89L31.42 12.89ZM9.89 15.9L25.41 28.79L39.05 28.79L39.05 40.43L25.41 40.43L25.41 94.12L9.89 94.12L9.89 40.43L0 40.43L0 28.79L9.89 28.79ZM75.54 27.04C94.03 27.04 108.02 41.17 108.02 61.71C108.02 81.67 94.03 95.87 75.54 95.87C56.54 95.87 42.81 81.67 42.81 61.71C42.81 41.17 56.54 27.04 75.54 27.04ZM75.54 39.3C87.22 39.3 91.99 50.62 91.99 61.52C91.99 72.41 87.22 83.55 75.54 83.55C63.04 83.55 58.7 72.41 58.7 61.52C58.7 50.62 63.04 39.3 75.54 39.3ZM117.53 15.9L133.17 0.13L133.17 15.9ZM117.53 15.9L133.17 28.79L133.17 94.12L117.53 94.12ZM206.14 65.52L158.77 65.52C159.58 76.54 164.9 83.73 177.73 83.73C183.18 83.73 187.62 79.42 190.06 75.16L204.83 75.16C201.51 88.37 190.12 95.87 175.1 95.87C159.08 95.87 143.06 84.23 143.06 61.83C143.06 39.24 159.08 27.04 173.98 27.04C193.5 27.04 206.14 39.24 206.14 65.52ZM158.77 55.2L190 55.2C189.56 46.25 184.62 38.99 174.92 38.99C164.9 38.99 160.21 46.25 158.77 55.2ZM215.66 28.79L230.8 28.79L230.8 38.49C236.06 30.1 243.94 27.04 250.45 27.04C263.53 27.04 273.17 34.61 273.17 51.5L273.17 94.12L257.71 94.12L257.71 53.32C257.71 46.69 253.71 40.37 246.32 40.37C237.25 40.37 231.24 46.31 231.24 57.2L231.24 94.12L215.66 94.12ZM285.25 28.79L335.56 28.79L335.56 40.8L301.71 81.23L337.06 81.23L337.06 94.12L282.87 94.12L282.87 82.36L317.04 41.43L285.25 41.43ZM375.24 27.04C393.23 27.04 407.41 40.92 407.41 61.71C407.41 81.61 393.23 96 375.24 96C356.12 96 342.2 81.61 342.2 61.71C342.2 40.92 356.12 27.04 375.24 27.04ZM375.24 39.24C386.3 39.24 391.51 50.37 391.51 61.64C391.51 72.54 386.3 83.55 375.24 83.55C362.68 83.55 358.03 72.54 358.03 61.64C358.03 50.37 362.68 39.24 375.24 39.24Z",
};
const KEY = "brand";

const read = (): Brand => {
  try {
    const b = JSON.parse(localStorage.getItem(KEY) ?? "") as Brand;
    return b.name && b.view && b.path && b.word_path !== undefined ? b : FIRST;
  } catch { return FIRST; }
};
let now = read();
const seen = new Set<() => void>();

export const brand = () => now;
/** The name, for any sentence. */
export const app = () => now.name;

export const pick = ({ name, view, path, word_view, word_path }: Brand): Brand => ({ name, view, path, word_view, word_path });
export const same = (a: Brand, b: Brand) => a.name === b.name && a.view === b.view && a.path === b.path && a.word_view === b.word_view && a.word_path === b.word_path;

export function setBrand(b: Brand) {
  if (same(b, now)) return;
  now = pick(b);
  try { localStorage.setItem(KEY, JSON.stringify(now)); } catch { /* private window: the built-in one shows next time */ }
  seen.forEach((f) => f());
}
export const watchBrand = (f: () => void) => { seen.add(f); return () => { seen.delete(f); }; };

// ---------------------------------------------------------------- reading a logo file

export const NAME_MAX = 20;
export const PATH_MAX = 12_000;
/** The same rule as on the server. */
export const goodName = (s: string) => /^[A-Za-z0-9](?:[A-Za-z0-9 &.'-]{0,18}[A-Za-z0-9.])$/.test(s) && !s.includes("  ");

const TAKES: Record<string, number> = { m: 2, l: 2, h: 1, v: 1, c: 6, s: 4, q: 4, t: 2, a: 7, z: 0 };
const NUMBER = /^[ ,\t\r\n]*([+-]?(?:\d+\.?\d*|\.\d+)(?:[eE][+-]?\d+)?)/;
const FLAG = /^[ ,\t\r\n]*([01])/;

/** The outline written out plainly, so every phone reads it the same way: one space between numbers, no signs run together. */
export function plainPath(d: string): string {
  let rest = d.trim(), out = "";
  while (rest) {
    const c = rest[0]!, takes = TAKES[c.toLowerCase()];
    if (takes === undefined || (!out && c.toLowerCase() !== "m")) throw new Error("The drawing in that file is damaged.");
    rest = rest.slice(1);
    const nums: string[] = [];
    for (;;) {
      const flag = takes === 7 && [3, 4].includes(nums.length % 7);
      const m = (flag ? FLAG : NUMBER).exec(rest);
      if (!m) break;
      nums.push(flag ? m[1]! : String(Math.round(Number(m[1]) * 1000) / 1000));
      rest = rest.slice(m[0].length);
    }
    if (takes ? !nums.length || nums.length % takes : nums.length) throw new Error("The drawing in that file is damaged.");
    out += c + nums.join(" ");
    rest = rest.replace(/^[ ,\t\r\n]+/, "");
  }
  return out;
}

const ONE = "Ask for the logo as an SVG with one flattened shape in one colour.";
const num = (e: Element, k: string) => parseFloat(e.getAttribute(k) ?? "0") || 0;
function outline(e: Element): string {
  switch (e.localName) {
    case "path": return e.getAttribute("d") ?? "";
    case "circle": case "ellipse": {
      const x = num(e, "cx"), y = num(e, "cy"), rx = num(e, e.localName === "circle" ? "r" : "rx"), ry = num(e, e.localName === "circle" ? "r" : "ry");
      return `M${x - rx} ${y}A${rx} ${ry} 0 1 0 ${x + rx} ${y}A${rx} ${ry} 0 1 0 ${x - rx} ${y}Z`;
    }
    case "rect": {
      if (e.hasAttribute("rx") || e.hasAttribute("ry")) throw new Error(`That logo has rounded boxes in it. ${ONE}`);
      return `M${num(e, "x")} ${num(e, "y")}h${num(e, "width")}v${num(e, "height")}h${-num(e, "width")}Z`;
    }
    default: return `M${e.getAttribute("points") ?? ""}Z`;
  }
}

/** Only the outline is taken out of the file. Nothing else in it is kept or sent. */
export function readLogo(svg: string): Pick<Brand, "view" | "path"> {
  const root = new DOMParser().parseFromString(svg, "image/svg+xml").documentElement;
  if (root.localName !== "svg" || root.querySelector("parsererror")) throw new Error("That file isn’t an SVG drawing.");
  if (root.querySelector("image,text,use,linearGradient,radialGradient,pattern,mask,filter,foreignObject,line,polyline")) throw new Error(`That logo has pictures, letters or shading in it. ${ONE}`);
  if (root.querySelector("[transform]")) throw new Error(`That logo has moved or turned parts in it. ${ONE}`);
  const own = (e: Element, k: string): string | null => {
    for (let x: Element | null = e; x; x = x.parentElement) {
      const v = new RegExp(`(?:^|;)\\s*${k}\\s*:\\s*([^;]+)`).exec(x.getAttribute("style") ?? "")?.[1] ?? x.getAttribute(k);
      if (v) return v.trim().toLowerCase();
    }
    return null;
  };
  const shapes = [...root.querySelectorAll("path,circle,ellipse,rect,polygon")].filter((e) => !e.closest("defs,clipPath,symbol"));
  if (shapes.some((e) => (own(e, "stroke") ?? "none") !== "none")) throw new Error(`That logo is drawn with lines. ${ONE}`);
  const drawn = shapes.filter((e) => own(e, "fill") !== "none");
  if (!drawn.length) throw new Error(`There is no filled shape in that file. ${ONE}`);
  if (new Set(drawn.map((e) => own(e, "fill") ?? "black")).size > 1) throw new Error(`That logo has more than one colour, and it has to turn black or white with the theme. ${ONE}`);
  const path = drawn.map((e) => plainPath(outline(e))).join("");
  if (path.length > PATH_MAX) throw new Error("That drawing is too detailed for a small icon. Ask for a simpler one.");
  const box = (root.getAttribute("viewBox") ?? `0 0 ${num(root, "width")} ${num(root, "height")}`).trim().split(/[\s,]+/).map(Number);
  if (box.length !== 4 || box.some((n) => !Number.isFinite(n)) || box[2]! <= 0 || box[3]! <= 0) throw new Error("That file doesn’t say how big the drawing is.");
  return { view: box.map((n) => Math.round(n * 1000) / 1000).join(" "), path };
}
