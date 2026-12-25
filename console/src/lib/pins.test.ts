import { describe, expect, it } from "vitest";
import { sort } from "./batch";
import type { Packed } from "./unzip";

const file = (path: string, text: string): Packed => { const b = new TextEncoder().encode(text) as Uint8Array<ArrayBuffer>; return { path, size: b.length, read: async () => b }; };
const app = (i: number, more = "") => `<title>Pin ${i}</title><button>Go</button><script>let a=${i}</script>${more}`;
const six = [1, 2, 3, 4, 5, 6], titles = (r: Awaited<ReturnType<typeof sort>>) => r.found.map((x) => x.title);
const links = (to: (i: number) => string) => file("z/index.html", `<input><script>1</script>${six.map((i) => `<a href="${to(i)}">x</a>`).join("")}`);

describe("a folder with many posts in it", () => {
  it("takes every pin a list page leads to, and leaves the list out", async () => {
    for (const [to, at] of [[(i: number) => `apps/0${i}-pin.html`, 1], [(i: number) => `0${i}.html`, 2], [(i: number) => `p${i}/index.html`, 3]] as const) {
      const r = await sort([links(to), ...six.map((i) => file(`z/${to(i)}`, app(i, `<a href="index.html">back</a>`)))]);
      expect(titles(r), String(at)).toEqual(six.map((i) => `Pin ${i}`));
      expect(r.other).toEqual(["z/index.html"]);
      expect(r.split).toBe(true);
    }
  });
  it("finds the list when a script writes it, and never makes one pin of all", async () => {
    const r = await sort([file("z/index.html", "<script>for(const x of apps)document.write(x)</script>"), ...six.map((i) => file(`z/apps/p${i}.html`, app(i)))]);
    expect(titles(r)).toEqual(expect.arrayContaining(six.map((i) => `Pin ${i}`)));
  });
  it("keeps one small site as one pin, and turns either way when asked", async () => {
    const site = ["index", "about", "shop", "contact"].map((n, i) => file(`z/${n}.html`, app(i, "index.html about.html shop.html contact.html")));
    expect((await sort(site)).found).toHaveLength(1);
    expect((await sort(site, false, undefined, "each")).found).toHaveLength(3);
    const pins = [links((i) => `${i}.html`), ...six.map((i) => file(`z/${i}.html`, app(i)))];
    expect((await sort(pins, false, undefined, "one")).found).toHaveLength(1);
  });
  it("brings along what pins share, and joins page, style and script of one name", async () => {
    const r = await sort([file("z/shared/a.css", "b{}"), ...six.map((i) => file(`z/apps/${i}.html`, app(i, `<link rel="stylesheet" href="../shared/a.css">`)))]);
    expect(r.found.map((x) => x.files)).toEqual(six.map((i) => [`z/apps/${i}.html`, "z/shared/a.css"]));
    const pens = await sort(six.flatMap((i) => [file(`z/${i}.html`, "<canvas></canvas>"), file(`z/${i}.css`, "a{}"), file(`z/${i}.js`, "let x")]));
    expect(pens.found).toHaveLength(6);
    expect(pens.found[0]!.pin).toMatchObject({ kind: "web", page: expect.stringContaining(`src="1.js"`) });
  });
  it("takes a site of articles as articles with their covers, on the code pin side too", async () => {
    const words = (i: number) => six.slice(0, 3).map((n) => `<p>Story ${i} goes on for a while in its part ${n}, about a river and the town beside it.</p>`).join("");
    const pages = Array.from({ length: 12 }, (_, i) => file(`articles/${i + 1}.html`, `<title>Story ${i + 1}</title><style>a{}</style><article><header><a href="../index.html">← All stories</a>Food · ${i + 1} / 12</header><img src="../covers/${i + 1}.jpg">${words(i + 1)}<nav><a href="${i}.html">Previous</a></nav></article>`));
    const all = [file("index.html", `<input><script>1</script>${pages.map((p) => `<a href="${p.path}">`).join("")}`), file("articles.json", "[]"),
      file("articles.txt", pages.map((_, i) => `Story ${i + 1}\n\n${words(i + 1).replace(/<[^>]+>/g, "\n")}`).join("\n\n")), ...pages, ...pages.map((_, i) => file(`covers/${i + 1}.jpg`, "x"))];
    for (const pins of [false, true]) {
      const r = await sort(all, pins);
      expect(r.found.map((x) => [x.kind, x.title, x.pictures.map((p) => p.path)])).toEqual(pages.map((_, i) => ["article", `Story ${i + 1}`, [`covers/${i + 1}.jpg`]]));
      expect(r.found[0]!.text).toMatch(/^Story 1 goes/);
      expect(r.found[0]!.tags).toEqual(["food"]);
      expect(r.other.sort()).toEqual(["articles.json", "articles.txt", "index.html"]);
    }
  });
});
