import { describe, expect, it } from "vitest";
import { lead, read, write } from "./articletext";
import { filled, type Item, match, open, ready, requestId, sort, take, titleOf, toSend, wants } from "./batch";
import { zip } from "./supplies";
import { unzip } from "./unzip";
import { page } from "./webpage";
import { word } from "./word";

const b = (t: string) => new TextEncoder().encode(t);
const file = (path: string, data: string | Uint8Array<ArrayBuffer> = "Some words.") => ({ path, file: new File([data], path.split("/").pop()!) });
const pairs = (articles: string[], pictures: string[]) => match(articles.map((path) => ({ path, names: [] })), pictures);

const P = (t: string, x = "", r = "") => `<w:p><w:pPr>${x}</w:pPr><w:r><w:rPr>${r}</w:rPr><w:t xml:space="preserve">${t}</w:t></w:r></w:p>`;
const docx = (body: string) => zip([
  ["word/document.xml", b(`<?xml version="1.0"?><w:document><w:body>${body}</w:body></w:document>`)],
  ["word/styles.xml", b(`<w:styles><w:style w:type="paragraph" w:styleId="Titre"><w:name w:val="Title"/></w:style><w:style w:type="paragraph" w:styleId="Titre1"><w:name w:val="heading 1"/></w:style></w:styles>`)],
  ["word/_rels/document.xml.rels", b(`<Relationships><Relationship Id="rId5" Type="image" Target="media/image1.png"/></Relationships>`)],
  ["word/media/image1.png", b("a picture")],
]);

describe("reading articles", () => {
  it("keeps the app's rules for text", () => {
    const parts = read("# Rivers\r\n\r\n**Why they bend**\n\nA river *never* runs [straight](https://x.y).\n---\n- one\n- two");
    expect(write(parts)).toBe("## Rivers\n\n## Why they bend\n\nA river never runs straight.\n\n• one\n\n• two");
    expect(lead(read(`${"word ".repeat(80)}`))).toMatch(/word…$/);
  });
  it("finds the title, the words and the hashtags", () => {
    expect(take("# Old bridges\n\nThey hum.\n\n#Engineering #StudyNotes", "a/x.md")).toEqual({ title: "Old bridges", text: "They hum.", tags: ["engineering", "study notes"] });
    expect(take("Old bridges\n\nThey hum in the wind.", "x.txt")).toMatchObject({ title: "Old bridges", text: "They hum in the wind." });
    expect(take("They hum in the wind.\n\nAnd more.", "03-old_bridges.txt")).toMatchObject({ title: "Old bridges", text: "They hum in the wind.\n\nAnd more." });
    expect(take("---\ntitle: \"Tides\"\ntags: [sea, Travel]\n---\nLow water first.", "t.md")).toEqual({ title: "Tides", text: "Low water first.", tags: ["sea", "travel"] });
    expect(titleOf("x/2024.txt")).toBe("2024");
  });
  it("reads a web page without its menus and scripts", () => {
    const p = page(`<!doctype html><html><head><title>Site | Tides</title><style>p{}</style></head><body><nav><a>Home</a></nav><article><h1>Tides &amp; time</h1><script>alert("<p>no</p>")</script>
      <p>Low <b>water</b>\n first&nbsp;&mdash; always.</p><h2>Moon</h2><ul><li>One</li><li><p>Two</p></li></ul><img alt="x > y" src="img/sea%20view.jpg?w=2"><p>a &lt;b&gt; c</p></article><footer>©</footer></body></html>`);
    expect(p).toEqual({ title: "Tides & time", text: "Low water first — always.\n\n## Moon\n\n• One\n\n• Two\n\na <b> c", pictures: ["img/sea view.jpg"], section: "" });
    expect(page("Just words")).toEqual({ title: "", text: "Just words", pictures: [], section: "" });
  });
  it("reads a Word file: title, headings, lists, and the picture in it", async () => {
    const doc = await word(new Blob([docx(P("Seed &amp; soil", '<w:pStyle w:val="Titre"/>') + P("Cold rooms", '<w:pStyle w:val="Titre1"/>') + P("Millions wait.") + P("Bold line", "", "<w:b/>") + P("one", '<w:numPr><w:numId w:val="2"/></w:numPr>')
      + '<w:p><w:r><w:drawing><a:blip r:embed="rId5"/></w:drawing></w:r></w:p>')]));
    expect(doc.title).toBe("Seed & soil");
    expect(doc.text).toBe("## Cold rooms\n\nMillions wait.\n\n## Bold line\n\n• one");
    expect(new TextDecoder().decode(await doc.pictures[0]!.read())).toBe("a picture");
  });
});

describe("which picture goes with which article", () => {
  it("goes by the file name, whatever the capitals, signs or folders", () => {
    expect(pairs(["text/Old Bridges.docx", "text/tides.html"], ["img/tides.PNG", "img/old-bridges.jpg"])).toEqual([["img/old-bridges.jpg"], ["img/tides.PNG"]]);
  });
  it("doesn't give one article's picture to another with a longer name", () => {
    expect(pairs(["tea.txt", "tea-time.txt"], ["tea-time-1.jpg", "tea-2.jpg", "tea-time-2.jpg"])).toEqual([["tea-2.jpg"], ["tea-time-1.jpg", "tea-time-2.jpg"]]);
    expect(pairs(["article-1.txt", "article-10.txt"], ["article-10.jpg", "article-1.jpg"])).toEqual([["article-1.jpg"], ["article-10.jpg"]]);
  });
  it("takes the same name in the same folder first", () => {
    expect(pairs(["a/article.txt", "b/article.txt"], ["b/article.jpg", "a/article.jpg"])).toEqual([["a/article.jpg"], ["b/article.jpg"]]);
  });
  it("then a folder of its own, then the number, and never a guess", () => {
    expect(pairs(["rivers/text.docx", "tides/text.docx"], ["rivers/IMG_1.jpg", "tides/photos/x.jpg"])).toEqual([["rivers/IMG_1.jpg"], ["tides/photos/x.jpg"]]);
    expect(pairs(["01 rivers.txt", "02 tides.txt"], ["image_2.jpg", "image_1.jpg"])).toEqual([["image_1.jpg"], ["image_2.jpg"]]);
    expect(pairs(["all/rivers.txt", "all/tides.txt"], ["all/IMG_7.jpg"])).toEqual([[], []]);
  });
});

describe("a whole batch", () => {
  it("opens a zip, squeezed or not, and says what it left", async () => {
    const got = await open([file("b.zip", zip([["set/tides.md", b("# Tides\n\nLow water.")], ["set/tides.jpg", b("x")], ["set/spare.png", b("y")], ["set/list.xlsx", b("z")], ["__MACOSX/set/._tides.md", b("no")]]))]);
    const batch = await sort(got);
    expect(batch.found.map((a) => [a.title, a.pictures.map((p) => p.path)])).toEqual([["Tides", ["set/tides.jpg"]]]);
    expect([batch.spare.map((p) => p.path), batch.other]).toEqual([["set/spare.png"], ["set/list.xlsx"]]);
  });
  it("takes a folder with every kind of article", async () => {
    const batch = await sort(await open([file("f/a.html", "<h1>A page</h1><p>Words.</p>"), file("f/a.jpg"), file("f/b.docx", docx(P("Words in Word."))), file("f/c.doc", "<html><body><p>Saved as doc.</p></body></html>"), file("f/d.doc", new Uint8Array([0xd0, 0xcf, 0x11, 0xe0])), file("f/e.docx", "not a zip")]));
    expect(batch.found.map((a) => [a.title, a.text, !!a.broken])).toEqual([["A page", "Words.", false], ["B", "Words in Word.", false], ["C", "Saved as doc.", false], ["D", "", true], ["E", "", true]]);
    expect(batch.found[3]!.broken).toContain(".docx");
    expect(batch.found[1]!.pictures).toHaveLength(0);
  });
  it("refuses a broken zip and a folder without articles", async () => {
    await expect(unzip(new Blob(["no zip"]))).rejects.toThrow("can’t be opened");
    await expect(sort(await open([file("a.jpg")]))).rejects.toThrow("nothing to post");
  });
  it("says what an article still needs, and gives the same one the same id", async () => {
    const pic = { name: "a.jpg", blob: new Blob(), url: "" };
    const x: Item = { id: "1", kind: "article", pin: null, web: null, brought: null, path: "a.txt", title: "Tides", text: "Low water.", tags: ["sea"], pictures: [pic], picture: pic, bare: false, broken: "", files: [], trial: null, anyway: false, looking: false, state: "", why: "", post: "", again: "" };
    expect(wants(x)).toBeNull();
    expect(ready(x)).toBe(true);
    expect(wants({ ...x, picture: null, pictures: [pic, pic] })?.short).toBe("2 pictures");
    expect(wants({ ...x, picture: null, pictures: [] })?.what).toBe("picture");
    expect(wants({ ...x, picture: null, pictures: [], bare: true })).toBeNull();
    expect(wants({ ...x, text: "a".repeat(20_001) })?.short).toBe("Too long");
    expect(wants({ ...x, tags: [] })?.what).toBe("tags");
    expect(toSend(x)).toEqual({ title: "Tides", text: "Low water.", description: "Low water." });
    const id = await requestId(x, "c1");
    expect(id).toHaveLength(40);
    expect(await requestId({ ...x, id: "2" }, "c1")).toBe(id);
    expect(await requestId(x, "c2")).not.toBe(id);
    expect(await requestId({ ...x, again: "x" }, "c1")).not.toBe(id);
    expect(filled([x, { ...x, tags: ["sea", "art"] }, { ...x, state: "out" }])).toEqual([["sea", 2], ["art", 1]]);
  });
  it("tells code pins from articles, and gives each its own files", async () => {
    const game = (n: string) => `<!doctype html><title>${n}</title><canvas></canvas><script>go()</script>`;
    const batch = await sort(await open([
      file("all/tides.html", "<h1>Tides</h1><p>Low water.</p>"), file("all/tides.jpg"),
      file("all/snake.html", `${game("Snake")}<link rel="stylesheet" href="snake.css"><img src="img/worm.png">`), file("all/snake.css", "a{}"), file("all/img/worm.png"), file("all/snake.jpg"),
      file("all/clock/index.html", `${game("Clock")}<script src="js/tick.js"></script>`), file("all/clock/js/tick.js", "tick()"), file("all/clock/README.md", "How to build"),
      file("all/primes.py", "print(2)"), file("all/app/package.json", "{}"), file("all/app/src/main.tsx", "x"), file("all/notes.docx", docx(P("Words.")))]));
    expect(batch.found.map((x) => [x.kind, x.title, x.pictures.map((p) => p.path), x.pin?.kind])).toEqual([
      ["pin", "App", [], "no"], ["pin", "Clock", [], "web"], ["article", "Notes", [], undefined], ["pin", "Primes", [], "py"], ["pin", "Snake", ["all/snake.jpg"], "web"], ["article", "Tides", ["all/tides.jpg"], undefined]]);
    const own = (t: string) => { const p = batch.found.find((x) => x.title === t)!.pin!; return p.kind === "no" ? [] : p.own.map((f) => f.path).sort(); };
    expect(own("Snake")).toEqual(["img/worm.png", "snake.css"]);
    expect(own("Clock")).toEqual(["README.md", "js/tick.js"]);
    expect(batch.spare).toEqual([]);
  });
  it("takes every page as a code pin when asked, and keeps a site of linked pages in one", async () => {
    const batch = await sort(await open([file("a.html", "<p>Plain</p>"), file("b.html", '<p>One</p><a href="c.html">on</a>'), file("c.html", '<a href="b.html">back</a>')]), true);
    expect(batch.found.map((x) => [x.kind, x.pin?.count])).toEqual([["pin", 1], ["pin", 2]]);
  });
});
