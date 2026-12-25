import { type ReactNode, useRef } from "react";
import { Mark, Word } from "../components/Logo";
import { Head, Loaded, useDesk } from "../components/ui";
import { get, put } from "../lib/api";
import { goodName, NAME_MAX, pick, readLogo, same, setBrand } from "../lib/brand";
import type { Brand as Look, Settings } from "../lib/types";
import { useSettings } from "./Controls";

export type BrandDraft = Partial<Look>;

/** The name and the logo, in one place. Publishing changes them in the app, on the web pages and in this panel. */
export function BrandPage({ draft, setDraft }: { draft: BrandDraft; setDraft: (d: BrandDraft) => void }) {
  const q = useSettings();
  const s = q.data;
  const { ask, say } = useDesk();
  const save = async (b: Look, reason: string) => {
    await put("/settings", { brand: b, reason });
    setBrand(pick((await get<Settings>("/settings")).brand));
  };
  const change = (from: Look, to: Look, title: string, yes: string) => ask({
    title, yes, note: "Why (optional)",
    body: "Everyone sees it: in the app the next time it opens, and on the web pages within a minute.",
    extra: <div className="swap"><Both t="Now" b={from} /><Both t="New" b={to} /></div>,
    run: async ({ note }) => { await save(to, note); setDraft({}); say(`It is ${to.name} now`, () => save(from, "Undone right away")); },
  });
  const choose = async (f: File, word: boolean) => {
    try {
      if (f.size > 500_000) throw new Error("That file is too big for a small logo. Ask for a simpler one.");
      const d = readLogo(await f.text());
      setDraft({ ...draft, ...(word ? { word_view: d.view, word_path: d.path } : d) });
    } catch (e) { say(e instanceof Error ? e.message : "That file can’t be used."); }
  };
  if (s && !s.brand) return <Head title="Name and logo" sub="The server needs its update before this page works." />;
  return (
    <>
      <Head title="Name and logo" sub="They are kept in one place. A change here changes them in the app, on the web pages and in this panel." />
      <Loaded q={q}>{s && (() => {
        const live = pick(s.brand), old: Look = { name: s.brand.old_name, view: s.brand.old_view, path: s.brand.old_path, word_view: s.brand.old_word_view, word_path: s.brand.old_word_path };
        const typed = draft.name ?? live.name, name = typed.trim();
        // A drawn name belongs to the name it says. Another name starts without one.
        const word = draft.word_path !== undefined ? { word_view: draft.word_view!, word_path: draft.word_path } : name === live.name ? { word_view: live.word_view, word_path: live.word_path } : { word_view: "", word_path: "" };
        const next: Look = { name: typed, view: draft.view ?? live.view, path: draft.path ?? live.path, ...word };
        const good = goodName(name), changed = !same({ ...next, name }, live);
        const olds = [old.name, "dore"].filter((n) => n !== live.name).map((n) => n.replace(/[.&'\- ]/g, "\\$&"));
        const stuck = (["privacy", "terms"] as const).filter((k) => new RegExp(`\\b(${olds.join("|")})\\b`, "i").test(s.legal[k]));
        return (
          <>
            <div className="brandform">
              <label className="lb">Name
                <input className="f" value={next.name} maxLength={NAME_MAX} disabled={!s.editable} aria-invalid={!good} spellCheck={false} onChange={(e) => setDraft({ ...draft, name: e.target.value })} />
              </label>
              <Drawing t="App logo" off={!s.editable} choose={(f) => void choose(f, false)}><Mark b={next} /></Drawing>
              <Drawing t="The name, drawn" off={!s.editable} choose={(f) => void choose(f, true)} drop={next.word_path ? () => setDraft({ ...draft, word_view: "", word_path: "" }) : undefined}><Word b={{ ...next, name: name || live.name }} /></Drawing>
            </div>
            <p className="meta" role="status" style={{ marginTop: 10 }}>{good ? "Drawings are SVG files with one shape in one colour, because they turn black or white with the theme. A new name shows as plain text until you add its drawing." : "Use 2 to 20 English letters or numbers for the name. Spaces, dots, dashes, & and ' are fine inside it."}</p>
            <div className="bulk" style={{ margin: "16px 0 28px" }}>
              <span className="meta" style={{ flex: 1 }}>{changed ? <><mark>Not published</mark> People still see {live.name}.</> : "This is what people see now."}</span>
              {!changed && !same(old, live) && s.editable && <button className="b q" onClick={() => change(live, old, old.name === live.name ? "Go back to the earlier drawing?" : `Go back to ${old.name}?`, "Go back")}>{old.name === live.name ? "Go back to the earlier drawing" : `Go back to ${old.name}`}</button>}
              <button className="b q" disabled={!changed} onClick={() => setDraft({})}>Undo changes</button>
              <button className="b k" disabled={!changed || !good} onClick={() => change(live, { ...next, name }, "Change it for everyone?", "Publish")}>Publish</button>
            </div>
            <section>
              <div className="sh"><h2>How it will look</h2></div>
              <div className="two looks">{(["light", "dark"] as const).map((t) => <Preview key={t} theme={t} b={{ ...next, name: name || live.name }} />)}</div>
            </section>
            {stuck.length > 0 && <section><div className="sh"><h2>Still the old name</h2><a className="link" href="#policies">Open Policies</a></div>
              <p className="sub">The {stuck.map((k) => (k === "privacy" ? "privacy policy" : "terms")).join(" and the ")} on the server has an older name typed into it. Write {"{name}"} there instead, and it will always show the name of the day.</p></section>}
            <section>
              <div className="sh"><h2>What this page can’t change</h2></div>
              <ul className="reg">
                <Fixed t="The name and logo on the phone’s home screen" d="Android builds them into the app, with the small notification icon. After a change here, they need a new app build." />
                <Fixed t="Google’s sign-in window" d="It shows the name set in Google’s own console." />
                <Fixed t="The store page" d="Once there is one, its name and icon are changed in the store’s console." />
                <Fixed t="The web address" d="A domain is connected once, in Google’s and the domain seller’s settings." />
              </ul>
            </section>
          </>
        );
      })()}</Loaded>
    </>
  );
}

const Fixed = ({ t, d }: { t: string; d: string }) => <li><div className="t"><b>{t}</b><span className="meta">{d}</span></div></li>;
function Drawing({ t, off, choose, drop, children }: { t: string; off: boolean; choose: (f: File) => void; drop?: () => void; children: ReactNode }) {
  const file = useRef<HTMLInputElement>(null);
  return (
    <div className="lb" role="group" aria-label={t}><span>{t}</span>
      <span className="mk">{children}</span>
      <div className="acts2">
        <button className="b" disabled={off} onClick={() => file.current?.click()}>Choose an SVG file</button>
        {drop && <button className="b q" disabled={off} onClick={drop}>Use plain text</button>}
        <input ref={file} type="file" accept=".svg,image/svg+xml" hidden onChange={(e) => { const f = e.target.files?.[0]; e.target.value = ""; if (f) choose(f); }} />
      </div>
    </div>
  );
}
const Both = ({ t, b }: { t: string; b: Look }) => <div><span className="meta">{t}</span><span className="lk"><Mark b={b} /><Word b={b} /></span></div>;
const Spot = ({ t, children }: { t: string; children: ReactNode }) => <figure><figcaption className="meta">{t}</figcaption>{children}</figure>;

/** The places people see it, drawn small. */
function Preview({ theme, b }: { theme: "light" | "dark"; b: Look }) {
  return (
    <div className="look" style={{ colorScheme: theme }} role="group" aria-label={theme === "light" ? "Light theme" : "Dark theme"}>
      <Spot t="Home, You and Community, heading"><div className="pv top"><i /><Word b={b} /><i /></div></Spot>
      <Spot t="Sign in"><div className="pv in"><span className="lk bigger"><Word b={b} /></span><span className="go">Continue with Google</span></div></Spot>
      <Spot t="A shared post in a browser"><div className="pv web"><span className="lk"><Word b={b} /></span><span className="still" /><span className="go">Open in {b.name}</span></div></Spot>
      <Spot t="Settings in the app, and the browser tab"><div className="pv top" style={{ justifyContent: "flex-start" }}><span className="tile"><Mark b={b} /></span><span className="meta">{b.name}</span></div></Spot>
      <Spot t="This panel"><div className="pv top" style={{ justifyContent: "flex-start" }}><span className="lk"><Word b={b} /></span><span className="meta">admin</span></div></Spot>
    </div>
  );
}
