import type { Brand } from "./types";

/** The name and the logo of the panel and the app. They are set on the page Name and logo and come with the sign-in (/me).
 *  This copy is what a computer shows before its first sign-in. It is the same as cloud/smartcloud/communities/brand.py. */
export const FIRST: Brand = {
  name: "folenzo", view: "0 0 96 96",
  path: "M12,79.05v-31.05c0,-19.882 16.118,-36 36,-36h36v36c0,19.882 -16.118,36 -36,36h-31.05l19.5,-19.5h19.55c1.933,0 3.5,-1.567 3.5,-3.5c0,-1.933 -1.567,-3.5 -3.5,-3.5l-12.55,0l5,-5h20.55c1.933,0 3.5,-1.567 3.5,-3.5c0,-1.933 -1.567,-3.5 -3.5,-3.5h-13.55l8.025,-8.025c1.367,-1.367 1.367,-3.583 0,-4.95c-1.367,-1.367 -3.583,-1.367 -4.95,0z",
};
const KEY = "brand";

const read = (): Brand => {
  try {
    const b = JSON.parse(localStorage.getItem(KEY) ?? "") as Brand;
    return b.name && b.view && b.path ? b : FIRST;
  } catch { return FIRST; }
};
let now = read();
const seen = new Set<() => void>();

export const brand = () => now;
/** The name, for any sentence. */
export const app = () => now.name;

export function setBrand({ name, view, path }: Brand) {
  if (name === now.name && view === now.view && path === now.path) return;
  now = { name, view, path };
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
