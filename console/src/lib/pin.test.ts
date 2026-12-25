import { describe, expect, it } from "vitest";
import { joined, kindOf, type Loose, pasted, posted, shown } from "./pin";
import { gather, pack } from "./supplies";

const f = (path: string, text = ""): Loose => ({ path, bytes: new TextEncoder().encode(text) });
const web = (p: ReturnType<typeof joined>) => { if (p.kind !== "web") throw new Error(JSON.stringify(p)); return p; };

describe("the code box", () => {
  it("tells kinds of code apart, as the app does", () => {
    expect(kindOf("<!doctype html><p>hi")).toBe("html");
    expect(kindOf("import React from 'react'\nexport default function App(){ return <div>hi</div> }")).toBe("tsx");
    expect(kindOf("def f(x):\n  return x\nprint(f(2))")).toBe("py");
    expect(kindOf("const a = 1;\ndocument.title = a;")).toBe("js");
    expect(kindOf("Dear all, the office is closed on Friday.")).toBe("txt");
  });
  it("joins an answer copied from an AI chat", () => {
    const p = web(pasted("Here:\n```html\n<div id=a></div>\n```\n```css\n#a{color:red}\n```\n```js\nconsole.log(1)\n```"));
    expect(p.page).toContain("<style>\n#a{color:red}");
    expect(p.page).toContain("<script>\nconsole.log(1)");
  });
  it("says why something can't run", () => {
    const why = (p: ReturnType<typeof joined>) => (p.kind === "no" ? p.why : "runs");
    expect(why(pasted("from flask import Flask\napp = Flask(__name__)"))).toContain("own server");
    expect(why(joined([f("x/package.json", "{}"), f("x/src/main.tsx", "")]))).toContain("unfinished project");
    expect(why(joined([f("a.py", "print(1)"), f("b.py", "print(2)")]))).toContain("Several Python files");
    expect(why(joined([f("letter.docx")]))).toContain("Use File");
    expect(why(joined([f("game.zip")]))).toContain("Open the zip");
  });
  it("opens index.html of a folder, and takes a finished project's own folder", () => {
    const p = web(joined([f("game/js/a.js", "1"), f("game/index.html", "<title>Tram</title>"), f("game/node_modules/x/index.html", "no")]));
    expect(p.name).toBe("Tram");
    expect(p.own.map((x) => x.path)).toEqual(["js/a.js"]);
    expect(web(joined([f("p/package.json", "{}"), f("p/dist/index.html", "<title>D</title>"), f("p/dist/a.css", "a{}")])).own.map((x) => x.path)).toEqual(["a.css"]);
  });
  it("posts one file with the others in the app's block at its end", () => {
    const text = new TextDecoder().decode(posted(web(joined([f("index.html", "<p>hi"), f("Img/My pic.png", "PNG")]))));
    expect(text).toBe('<p>hi\n<script type="application/x-folenzo-files">\nimg%2Fmy%20pic.png UE5H\n</script>\n');
  });
  it("puts a page's own files into the preview", () => {
    const p = web(joined([f("index.html", '<!doctype html><link rel="stylesheet" href="css/a.css"><script type="module" src="js/a.js"></script><img src="i.png">'),
      f("css/a.css", "b{background:url(../i.png)}"), f("js/a.js", "import {x} from './b.js'"), f("js/b.js", "export const x=1"), f("i.png", "PNG")]));
    const html = shown(p);
    expect(html.startsWith("<!doctype html><script>")).toBe(true);
    expect(html).toContain('<style>b{background:url("data:image/png;base64,UE5H")}</style>');
    expect(html).toContain('from \'@own/js/b.js\'');
    expect(html).toContain('"@own/js/b.js":"data:text/javascript;base64,');
    expect(html).toContain('<img src="data:image/png;base64,UE5H"');
  });
});

describe("what a pin brings along", () => {
  const site: Record<string, [string, string]> = {
    "https://esm.sh/three": ["application/javascript", 'export * from "/three@1/x.mjs"'], "https://esm.sh/three@1/x.mjs": ["application/javascript", "export const a=1"],
    "https://fonts.googleapis.com/css2?family=Inter": ["text/css", "@font-face{src:url(https://fonts.gstatic.com/i.woff2) format('woff2')}"], "https://fonts.gstatic.com/i.woff2": ["font/woff2", "W"],
  };
  const ask = async (L: string[]) => L.filter((a) => site[a]).map((a) => ({ address: a, from: a, type: site[a]![0], data: btoa(site[a]![1]) }));
  it("follows styles and modules, and lists what is missing or live", async () => {
    const b = await gather(web(pasted(`<link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Inter"><script type="importmap">{"imports":{"three":"https://esm.sh/three"}}</script>
      <script type="module">import * as T from "three"; fetch("https://api.example.com/now")</script><script src="https://nowhere.example/a.js"></script>`)), ask);
    expect(b.held.map((h) => h.address).sort()).toEqual(Object.keys(site).sort());
    expect(b.missing).toEqual(["https://nowhere.example/a.js"]);
    expect(b.live).toEqual(["https://api.example.com/now"]);
    const z = pack(b);
    expect([...z.slice(0, 4)]).toEqual([0x50, 0x4b, 3, 4]);
    expect(new TextDecoder().decode(z)).toContain('{"held":[{"address":');
  });
});
