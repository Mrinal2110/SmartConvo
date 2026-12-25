import { app } from "./brand";
// The one code box, as in the app (communities/CodeBox.kt and OwnFiles.kt): code pasted, files or a folder. Nobody is
// asked what kind of code it is or which file opens first. Nothing is run here; Preview runs it in a sealed frame.

export type Loose = { path: string; bytes: Uint8Array };
export type Pin =
  /** web: [page] with its [own] files beside it. py: only the code in [page]. */
  | { kind: "web" | "py"; name: string; page: string; own: Loose[]; count: number }
  | { kind: "no"; why: string; count: number };

const SERVER = `This code needs its own server to run, and ${app()} doesn’t have one for it. Web pages, games and apps that run in a browser work here.`;
const UNBUILT = "This is an unfinished project. Build it first, then add its “dist” or “build” folder.";
const PART = "This is one part of a bigger project, so it can’t run alone. Add the finished web page instead.";
export const BIG = "This folder is too big. All its files together can be up to 300 files and 18 MB.";
const NOTHING = `There is no code here that ${app()} can run. It runs web pages, JavaScript, React and Python.`;
const PYTHONS = `Several Python files can’t work together in ${app()} yet. Put the code in one file.`;
const ZIP = "Open the zip on your computer first, then add the folder that was in it.";
export const MOST_FILES = 300, MOST_BYTES = 18 * 1024 * 1024;

const PAGES = ["html", "htm"], PARTS = ["jsx", "tsx"], CODE = [...PAGES, ...PARTS, "js", "mjs", "ts", "py", "css"];
const JUNK = /(?:^|\/)(?:node_modules|__macosx|__pycache__|\.[^/]+|thumbs\.db|desktop\.ini)(?:\/|$)|\.map$/i;
const FENCE = /```([\w+-]*)[^\n]*\n([\s\S]*?)```/g;
const HTML_START = /^(?:<!doctype|<\?xml|<!--|<(?:html|head|body|script|style|meta|title|link|div|main|section|canvas|svg|button|h1|p)\b)/i;
const HTML = /<\/(?:html|body|div|script|style|p|h1|h2|button|canvas|svg|span|ul|table)>/i;
const JSX = /(?:return|=>|render\(|\()\s*\(?\s*<(?:[A-Za-z][\w.]*[\s/>]|>)/;
const REACT = /from\s+["']react|\bReact\.|\buse(?:State|Effect|Ref|Memo|Callback)\b|export\s+default|className=|function\s+App\b/;
const PYTHON = /^\s*(?:def \w+\(.*\).*:|class \w+.*:|from [\w.]+ import .+|import [\w., ]+|print\(.*\)|(?:for|while|if|elif|with|try|else|except)\b[^{]*:|@\w+.*)\s*(?:#.*)?$/gm;
const SCRIPT = /^\s*(?:const|let|var)\s+[\w$[{]|\bfunction\b\s*\w*\(|=>|\bdocument\.|\bwindow\.|\bconsole\.|;\s*$|^\s*import\b.*["'];?\s*$/gm;
const SCRIPT_TAG = /<script\b(?:[^>"']|"[^"]*"|'[^']*')*>/gi;
const SKETCH = /function\s+setup\s*\([\s\S]*\bcreateCanvas\s*\(/;
const SERVED = /require\(\s*["'](?:express|http|https|fs|net|child_process|koa|fastify|mongoose|pg|mysql2?|discord\.js|socket\.io)["']|from\s+["'](?:express|node:[\w/]+|http|fs|koa|fastify|mongoose|pg)["']/;
const PY_SERVED = /^\s*(?:from|import)\s+(?:flask|django|fastapi|uvicorn|streamlit|gradio|aiohttp|bottle|tornado|socketserver|http\.server|discord|telegram)\b/m;
const SHEET = /^\s*import\s+["'][^"']+\.s?css["'];?/gm;
const NEARBY = /(?:from|import)\s*\(?\s*["'](?:\.{1,2}\/|@\/|~\/)(?![^"']*\.(?:css|scss)["'])/;
const BARE = /(?:^|[;\s])(?:import|export)\b[^"'`;]*?["']((?:@[\w-]+\/)?[A-Za-z][\w.-]*(?:\/[\w./-]+)?)["']/gm;

export const nameOf = (path: string) => path.slice(path.lastIndexOf("/") + 1);
export const ending = (path: string) => { const n = nameOf(path); return n.includes(".") ? n.slice(n.lastIndexOf(".") + 1).toLowerCase() : ""; };
const bare = (path: string) => nameOf(path).replace(/\.[^.]*$/, "");
export const textOf = (b: Uint8Array) => new TextDecoder().decode(b).replace(/^\uFEFF/, "");
const bytesOf = (t: string) => new TextEncoder().encode(t);
export const skipped = (path: string) => JUNK.test(path);
export const attribute = (tag: string, name: string) => {
  const m = new RegExp(`(?<![\\w:-])${name}\\s*=\\s*(?:"([^"]*)"|'([^']*)'|([^\\s"'>]+))`, "i").exec(tag);
  return m ? m[1] ?? m[2] ?? m[3] ?? "" : undefined;
};

// ---------------------------------------------------------------- pasted

export function kindOf(code: string): "html" | "tsx" | "py" | "js" | "txt" {
  if (HTML_START.test(code.trimStart())) return "html";
  if (JSX.test(code) && REACT.test(code)) return "tsx";
  const python = code.match(PYTHON)?.length ?? 0, script = code.match(SCRIPT)?.length ?? 0;
  return python && python >= script ? "py" : script ? "js" : HTML.test(code) ? "html" : "txt";
}

/** Answers copied from an AI chat come with ``` lines around each file. */
function unfenced(text: string): string {
  const parts = [...text.matchAll(FENCE)].map((m) => ({ kind: m[1]!.toLowerCase(), code: m[2]! }));
  if (parts.length < 2) return parts[0]?.code.trim() ?? text;
  const page = parts.find((p) => PAGES.includes(p.kind) || kindOf(p.code) === "html");
  if (!page) return parts.reduce((a, b) => (b.code.length > a.code.length ? b : a)).code.trim();
  return page.code.trim() + parts.filter((p) => p !== page).map(({ kind, code }) =>
    kind === "css" ? `\n<style>\n${code}</style>` : kind === "js" || kind === "javascript" ? `\n<script>\n${code}</script>` : "").join("");
}

export function pasted(raw: string): Pin {
  const code = unfenced(raw.trim()), kind = kindOf(code);
  if (kind === "txt") return { kind: "no", why: `${NOTHING} Use Article for words.`, count: 1 };
  return joined([{ path: { html: "index.html", tsx: "app.tsx", py: "main.py", js: "main.js" }[kind], bytes: bytesOf(code) }]);
}

// ---------------------------------------------------------------- files

export function joined(given: Loose[]): Pin {
  let files = given.filter((f) => !skipped(f.path));
  const no = (why: string): Pin => ({ kind: "no", why, count: files.length });
  const top = new Set(files.map((f) => (f.path.includes("/") ? f.path.slice(0, f.path.indexOf("/")) : "")));
  if (top.size === 1 && !top.has("")) files = files.map((f) => ({ ...f, path: f.path.slice(f.path.indexOf("/") + 1) }));
  if (files.length > MOST_FILES || files.reduce((t, f) => t + f.bytes.length, 0) > MOST_BYTES) return no(BIG);

  const project = files.some((f) => nameOf(f.path) === "package.json");
  const done = project && ["dist", "build", "out"].find((d) => files.some((f) => f.path === `${d}/index.html`));
  if (done) files = files.filter((f) => f.path.startsWith(`${done}/`));

  const of = (...kinds: string[]) => files.filter((f) => kinds.includes(ending(f.path)));
  const web = (name: string, page: string, own: Loose[]): Pin => ({ kind: "web", name: name || "Code", page, own, count: files.length });
  const pages = of(...PAGES);
  if (pages.length) {
    const main = first(pages), page = textOf(main.bytes);
    if (unbuilt(page)) return no(UNBUILT);
    const root = main.path.slice(0, main.path.lastIndexOf("/") + 1), own = new Map<string, Loose>();
    // A file above the page's own folder is found from the top.
    for (const f of files.filter((x) => x !== main).sort((a, b) => Number(b.path.startsWith(root)) - Number(a.path.startsWith(root)))) {
      const path = f.path.startsWith(root) ? f.path.slice(root.length) : f.path;
      if (!own.has(path)) own.set(path, { path, bytes: f.bytes });
    }
    const title = /<title[^>]*>([^<]{1,60})/i.exec(page)?.[1]?.trim() ?? "";
    return web(/^index$/i.test(bare(main.path)) ? title : bare(main.path), page, [...own.values()]);
  }
  const parts = of(...PARTS), scripts = of("js", "mjs"), pythons = of("py"), styles = of("css");
  const held = (main: Loose) => files.filter((f) => f !== main && !["css", "ts", ...PARTS, "py"].includes(ending(f.path)));
  if (project) return no(scripts.some((f) => SERVED.test(textOf(f.bytes))) ? SERVER : UNBUILT);
  if (parts.length > 1) return no(UNBUILT);
  if (parts[0]) {
    const code = textOf(parts[0].bytes);
    return NEARBY.test(code) ? no(PART) : web(bare(parts[0].path), reactPage(code, styles), held(parts[0]));
  }
  if (pythons.length > 1) return no(PYTHONS);
  if (pythons[0]) {
    const page = textOf(pythons[0].bytes);
    return PY_SERVED.test(page) ? no(SERVER) : { kind: "py", name: bare(pythons[0].path), page, own: [], count: files.length };
  }
  if (scripts.length) {
    if (scripts.some((f) => SERVED.test(textOf(f.bytes)))) return no(SERVER);
    const main = scripts.find((f) => ["main.js", "index.js", "app.js", "script.js", "sketch.js", "game.js"].includes(nameOf(f.path).toLowerCase()))
      ?? [...scripts].sort((a, b) => a.path.localeCompare(b.path))[0]!;
    const code = textOf(main.bytes), react = JSX.test(code) && REACT.test(code) && !NEARBY.test(code);
    return web(bare(main.path), react ? reactPage(code, styles) : scriptPage(code, styles), held(main));
  }
  if (of("ts").length) return no(UNBUILT);
  return no(of("zip").length ? ZIP : of("txt", "md", "pdf", "docx").length || !files.some((f) => CODE.includes(ending(f.path))) ? `${NOTHING} Use File for documents and pictures.` : NOTHING);
}

/** The page that opens first: index.html nearest the top, else the one the others lead to least. */
function first(pages: Loose[]): Loose {
  const depth = (f: Loose) => f.path.split("/").length;
  const index = pages.filter((f) => /^index\.html?$/i.test(nameOf(f.path))).sort((a, b) => depth(a) - depth(b))[0];
  if (index) return index;
  const led = (p: Loose) => pages.filter((x) => x !== p && textOf(x.bytes).includes(nameOf(p.path))).length;
  return [...pages].sort((a, b) => led(a) - led(b) || depth(a) - depth(b) || a.path.localeCompare(b.path))[0]!;
}

const unbuilt = (page: string) => (page.match(SCRIPT_TAG) ?? []).some((tag) =>
  /\.(tsx?|jsx)$/i.test((attribute(tag, "src") ?? "").split("?")[0]!) && attribute(tag, "type") !== "text/babel");

const HEAD = `<!doctype html>\n<meta charset="utf-8">\n<meta name="viewport" content="width=device-width, initial-scale=1">\n`;
const closed = (code: string) => code.replace(SHEET, "").replace(/<\/script/gi, "<\\/script");
const sheets = (styles: Loose[]) => styles.map((f) => `<style>${textOf(f.bytes).replace(/<\/style/gi, "<\\/style")}</style>\n`).join("");

/** Short names of libraries in the code ("recharts") lead to a site that has them ready for a browser, each as one file. */
function names(code: string, known: Record<string, string>): string {
  const all = { ...known };
  for (const m of code.matchAll(BARE)) all[m[1]!] ??= `https://esm.sh/${m[1]}?standalone&external=react,react-dom`;
  return `<script type="importmap">${JSON.stringify({ imports: all })}</script>\n`;
}

/** A script on its own gets a page to run in, and p5.js when it is a sketch. */
function scriptPage(code: string, styles: Loose[]): string {
  const module = /^\s*(?:import\b[^(]|export\b)/m.test(code);
  return `${HEAD}${sheets(styles)}<body>\n${SKETCH.test(code) ? `<script src="https://cdn.jsdelivr.net/npm/p5@1.11.0/lib/p5.min.js"></script>\n` : ""}${module ? names(code, {}) : ""}<script${module ? ` type="module"` : ""}>\n${closed(code)}\n</script>\n`;
}

/** One React part, as AI chats write them, with the page and the tools it takes for granted. */
const reactPage = (code: string, styles: Loose[]) => `${HEAD}<script src="https://cdn.tailwindcss.com"></script>\n<script src="https://unpkg.com/@babel/standalone@7.26.4/babel.min.js"></script>\n${names(code, {
  react: "https://esm.sh/react@18.3.1", "react/jsx-runtime": "https://esm.sh/react@18.3.1/jsx-runtime?external=react",
  "react-dom": "https://esm.sh/react-dom@18.3.1?external=react", "react-dom/client": "https://esm.sh/react-dom@18.3.1/client?external=react",
})}${sheets(styles)}<body>\n<div id="root"></div>\n<script type="text/plain" id="folenzo-code">\n${closed(code)}\n</script>\n<script>${MOUNT}</script>\n`;

// The same words as MOUNT in CodeBox.kt, so a pin made here and one made on a phone are the same file.
const MOUNT = "(()=>{const code=document.getElementById('folenzo-code').textContent;" +
  "const shown=({types:t})=>{const put=x=>t.expressionStatement(t.assignmentExpression('=',t.memberExpression(t.identifier('window'),t.identifier('folenzoApp')),x));" +
  "return{visitor:{ExportDefaultDeclaration(p){const d=p.node.declaration;if(d.id)p.replaceWithMultiple([d,put(t.cloneNode(d.id))]);else p.replaceWith(put(t.toExpression(d)))}," +
  "ExportNamedDeclaration(p){if(p.node.declaration)p.replaceWith(p.node.declaration);else if(!p.node.source)p.remove()}}}};" +
  "const made=Babel.transform(code,{filename:'app.tsx',plugins:[shown],presets:[['react',{runtime:'automatic'}],['typescript',{allExtensions:true,isTSX:true}]]}).code;" +
  "const s=document.createElement('script');s.type='module';s.textContent=made+" +
  "\"\\n;{const c=window.folenzoApp||(typeof App!=='undefined'?App:null);if(c)Promise.all([import('react'),import('react-dom/client')]).then(([r,d])=>d.createRoot(document.getElementById('root')).render(r.createElement(c)))}\";" +
  "s.onerror=()=>console.error('A library this code uses could not be loaded');document.body.append(s)})()";

// ---------------------------------------------------------------- one file to post

export function base64(b: Uint8Array): string {
  let s = "";
  for (let i = 0; i < b.length; i += 0x8000) s += String.fromCharCode(...b.subarray(i, i + 0x8000));
  return btoa(s);
}

/** The file that is posted: the page, with its other files in one block at its end, as the app reads it. */
export function posted(p: Extract<Pin, { page: string }>): Uint8Array<ArrayBuffer> {
  if (!p.own.length) return bytesOf(p.page);
  return bytesOf(`${p.page}\n<script type="application/x-folenzo-files">\n${p.own.map((f) => `${encodeURIComponent(f.path.toLowerCase())} ${base64(f.bytes)}\n`).join("")}</script>\n`);
}

const TYPES: Record<string, string> = {
  html: "text/html", htm: "text/html", css: "text/css", js: "text/javascript", mjs: "text/javascript", json: "application/json", png: "image/png", jpg: "image/jpeg",
  jpeg: "image/jpeg", webp: "image/webp", gif: "image/gif", svg: "image/svg+xml", avif: "image/avif", ico: "image/x-icon", mp3: "audio/mpeg", wav: "audio/wav", ogg: "audio/ogg",
  m4a: "audio/mp4", mp4: "video/mp4", webm: "video/webm", woff2: "font/woff2", woff: "font/woff", ttf: "font/ttf", otf: "font/otf", wasm: "application/wasm", txt: "text/plain", csv: "text/plain",
};
function clean(path: string): string {
  const out: string[] = [];
  for (const p of path.replaceAll("\\", "/").split("/")) if (p === "..") out.pop(); else if (p && p !== ".") out.push(p);
  return out.join("/").toLowerCase();
}

/** By its place. Files picked one by one have no folders, so a name only one file has is enough. */
export function finder(own: Loose[]) {
  const by = new Map(own.map((f) => [clean(f.path), f]));
  return (link: string): Loose | undefined => {
    let path = link.split(/[?#]/)[0]!;
    try { path = decodeURIComponent(path); } catch { /* as it is written */ }
    const same = own.filter((f) => nameOf(clean(f.path)) === nameOf(clean(path)));
    return by.get(clean(path)) ?? (same.length === 1 ? same[0] : undefined);
  };
}
const away = (link: string) => /^(?:[\w+.-]+:|\/\/|#|$)/.test(link.trim());

/** What Preview runs. The app answers a page's requests for its own files; here they are put into the page instead. */
export function shown(p: Extract<Pin, { page: string }>): string {
  const find = finder(p.own), data = (f: Loose) => `data:${TYPES[ending(f.path)] ?? "application/octet-stream"};base64,${base64(f.bytes)}`;
  const near = (link: string, base = "") => (away(link) ? undefined : find(base + link) ?? find(link));
  const css = (t: string, base = "") => t.replace(/url\(\s*["']?([^"')]+)["']?\s*\)/gi, (m, u: string) => { const f = near(u, base); return f ? `url("${data(f)}")` : m; });
  const dir = (f: Loose) => f.path.slice(0, f.path.lastIndexOf("/") + 1);
  // Scripts that take in each other by place do so by a name of their own here.
  const linked = (code: string, base: string) => code.replace(/((?:\bfrom|\bimport)\s*\(?\s*["'])(\.{0,2}\/[^"']+)(["'])/g, (m, a: string, u: string, z: string) => {
    const f = near(u, base);
    return f ? `${a}@own/${clean(f.path)}${z}` : m;
  });
  const map = Object.fromEntries(p.own.filter((f) => /^m?js$/.test(ending(f.path))).map((f) => [`@own/${clean(f.path)}`, data({ path: f.path, bytes: bytesOf(linked(textOf(f.bytes), dir(f))) })]));
  let page = p.page
    .replace(/<link\b[^>]*>/gi, (m) => { const f = /stylesheet/i.test(attribute(m, "rel") ?? "") ? near(attribute(m, "href") ?? "") : undefined; return f ? `<style>${css(textOf(f.bytes), dir(f))}</style>` : m; })
    .replace(/<script\b((?:[^>"']|"[^"]*"|'[^']*')*)>([\s\S]*?)<\/script>/gi, (m, a: string, code: string) => {
      const f = near(attribute(a, "src") ?? ""), rest = f ? a.replace(/\bsrc\s*=\s*(?:"[^"]*"|'[^']*'|[^\s>]+)/i, "") : a;
      if (!f && !/\bmodule\b/.test(a)) return m;
      return `<script${rest}>${f ? linked(textOf(f.bytes), dir(f)).replace(/<\/script/gi, "<\\/script") : linked(code, "")}</script>`;
    })
    .replace(/(<(?:img|audio|video|source|input|image)\b[^>]*?\b(?:src|poster|href)\s*=\s*)(?:"([^"]*)"|'([^']*)')/gi, (m, a: string, x?: string, y?: string) => { const f = near(x ?? y ?? ""); return f ? `${a}"${data(f)}"` : m; })
    .replace(/<style\b[^>]*>[\s\S]*?<\/style>/gi, (m) => css(m));
  if (Object.keys(map).length) {
    const was = /<script\b[^>]*\bimportmap\b[^>]*>([\s\S]*?)<\/script>/i.exec(page);
    let imports: Record<string, string> = {};
    try { imports = JSON.parse(was?.[1] ?? "{}").imports ?? {}; } catch { /* a broken list helps nobody */ }
    const all = `<script type="importmap">${JSON.stringify({ imports: { ...imports, ...map } })}</script>`;
    page = was ? page.replace(was[0], () => all) : before(page, all);
  }
  const rest = p.own.length ? `const own=${JSON.stringify(Object.fromEntries(p.own.map((f) => [clean(f.path), data(f)]))).replaceAll("<", "\\u003c")};${ANSWERS}` : "";
  return before(page, `<script>${LIKE_THE_APP}${rest}</script>`);
}
/** Right after the doctype, which has to stay first. */
const before = (page: string, what: string) => { const d = /^\s*<!doctype[^>]*>/i.exec(page)?.[0] ?? ""; return d + what + page.slice(d.length); };

/** A sealed page has no storage and no message boxes. The app gives it a memory while it is open, and so does Preview. */
const LIKE_THE_APP = `{const tell=t=>parent.postMessage({folenzoError:String(t).slice(0,300)},"*");
addEventListener("error",e=>{const t=e.target;t&&t!==window&&(t.src||t.href)?tell("Couldn’t load "+String(t.src||t.href).slice(0,120)):tell(e.message||"A library it uses couldn’t be loaded")},true);
addEventListener("load",()=>{const t0=Date.now(),shows=()=>{const b=document.body;if(!b)return false;if(b.innerText.trim()||document.querySelector("canvas,svg,img,video,audio,input,button,select,textarea,iframe"))return true;
return [b,...b.querySelectorAll("*")].slice(0,500).some(x=>{const r=x.getBoundingClientRect(),c=getComputedStyle(x);return r.width>4&&r.height>4&&(c.backgroundImage!=="none"||!/^rgba\\(.*, 0\\)$/.test(c.backgroundColor))})};
const look=()=>{const s=shows(),t=Date.now()-t0;if((s&&t>1200)||t>6000)parent.postMessage({folenzoShows:s},"*");else setTimeout(look,250)};look()});
addEventListener("unhandledrejection",e=>tell(e.reason&&e.reason.message||e.reason));
for(const k of ["localStorage","sessionStorage"]){const m=new Map(),f={getItem:n=>m.has(""+n)?m.get(""+n):null,setItem:(n,v)=>{m.set(""+n,""+v)},removeItem:n=>{m.delete(""+n)},clear:()=>m.clear(),key:i=>[...m.keys()][i]??null};
Object.defineProperty(window,k,{configurable:true,value:new Proxy({},{get:(t,n)=>n in f?f[n]:n==="length"?m.size:m.get(n),set:(t,n,v)=>(m.set(n,""+v),true),deleteProperty:(t,n)=>(m.delete(n),true)})})}
Object.defineProperty(document,"cookie",{configurable:true,get:()=>"",set:()=>{}});window.alert=t=>console.log(t)}`;
/** Files the code asks for while it runs. */
const ANSWERS = `const at=u=>{u=String(u);if(/^(data|blob):/.test(u))return u;const p=decodeURIComponent(u.replace(location.origin,"").split(/[?#]/)[0]).split("/").filter(x=>x&&x!==".").join("/").toLowerCase();if(own[p])return own[p];const n=Object.keys(own).filter(k=>k.split("/").pop()===p.split("/").pop());return n.length===1&&!/^https?:/.test(p)?own[n[0]]:u};
const f0=fetch;window.fetch=(u,o)=>f0(typeof u==="string"||u instanceof URL?at(u):u,o);const o0=XMLHttpRequest.prototype.open;XMLHttpRequest.prototype.open=function(m,u,...r){return o0.call(this,m,at(u),...r)};
for(const c of [HTMLImageElement,HTMLMediaElement,HTMLSourceElement]){const d=Object.getOwnPropertyDescriptor(c.prototype,"src");Object.defineProperty(c.prototype,"src",{...d,set(v){d.set.call(this,at(v))}})}
const A0=Audio;window.Audio=function(u){return u===undefined?new A0():new A0(at(u))};`;
