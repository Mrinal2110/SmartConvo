import { type ReactNode, useRef } from "react";
import { Mark } from "../components/Logo";
import { Head, Loaded, useDesk } from "../components/ui";
import { get, put } from "../lib/api";
import { goodName, NAME_MAX, readLogo, setBrand } from "../lib/brand";
import type { Brand as Look, Settings } from "../lib/types";
import { useSettings } from "./Controls";

export type BrandDraft = Partial<Look> & { file?: string };
const pick = ({ name, view, path }: Look): Look => ({ name, view, path });
const same = (a: Look, b: Look) => a.name === b.name && a.view === b.view && a.path === b.path;

/** The name and the logo, in one place. Publishing changes them in the app, on the web pages and in this panel. */
export function BrandPage({ draft, setDraft }: { draft: BrandDraft; setDraft: (d: BrandDraft) => void }) {
  const q = useSettings();
  const s = q.data;
  const { ask, say } = useDesk();
  const file = useRef<HTMLInputElement>(null);
  const save = async (b: Look, reason: string) => {
    await put("/settings", { brand: b, reason });
    setBrand(pick((await get<Settings>("/settings")).brand));
  };
  const change = (from: Look, to: Look, title: string, yes: string) => ask({
    title, yes, note: "Why (optional)",
    body: "Everyone sees it: in the app the next time it opens, and on the web pages within a minute.",
    extra: <div className="swap"><Lockup b={from} say="Now" /><Lockup b={to} say="New" /></div>,
    run: async ({ note }) => { await save(to, note); setDraft({}); say(`It is ${to.name} now`, () => save(from, "Undone right away")); },
  });
  const choose = async (f: File | undefined) => {
    if (!f) return;
    try {
      if (f.size > 500_000) throw new Error("That file is too big for a small logo. Ask for a simpler one.");
      setDraft({ ...draft, ...readLogo(await f.text()), file: f.name });
    } catch (e) { say(e instanceof Error ? e.message : "That file can’t be used."); }
  };
  if (s && !s.brand) return <Head title="Name and logo" sub="The server needs its update before this page works." />;
  return (
    <>
      <Head title="Name and logo" sub="They are kept in one place. A change here changes them in the app, on the web pages and in this panel." />
      <Loaded q={q}>{s && (() => {
        const live = pick(s.brand), old: Look = { name: s.brand.old_name, view: s.brand.old_view, path: s.brand.old_path };
        const next: Look = { name: draft.name ?? live.name, view: draft.view ?? live.view, path: draft.path ?? live.path };
        const name = next.name.trim(), good = goodName(name), changed = !same({ ...next, name }, live);
        const olds = [old.name, "dore"].filter((n) => n !== live.name).map((n) => n.replace(/[.&'\- ]/g, "\\$&"));
        const stuck = (["privacy", "terms"] as const).filter((k) => new RegExp(`\\b(${olds.join("|")})\\b`, "i").test(s.legal[k]));
        return (
          <>
            <div className="brandform">
              <label className="lb">Name
                <input className="f" value={next.name} maxLength={NAME_MAX} disabled={!s.editable} aria-invalid={!good} spellCheck={false} onChange={(e) => setDraft({ ...draft, name: e.target.value })} />
              </label>
              <div className="lb"><span>Logo</span>
                <div className="pickbar" style={{ margin: 0, alignItems: "center" }}>
                  <span className="mk"><Mark b={next} /></span>
                  <button className="b" disabled={!s.editable} onClick={() => file.current?.click()}>Choose an SVG file</button>
                  <input ref={file} type="file" accept=".svg,image/svg+xml" hidden onChange={(e) => { void choose(e.target.files?.[0]); e.target.value = ""; }} />
                  {draft.file && <span className="meta">{draft.file}</span>}
                </div>
              </div>
            </div>
            <p className="meta" role="status" style={{ marginTop: 10 }}>{good ? "One shape in one colour, because the logo turns black or white with the theme." : "Use 2 to 20 English letters or numbers for the name. Spaces, dots, dashes, & and ' are fine inside it."}</p>
            <div className="bulk" style={{ margin: "16px 0 28px" }}>
              <span className="meta" style={{ flex: 1 }}>{changed ? <><mark>Not published</mark> People still see {live.name}.</> : "This is what people see now."}</span>
              {!changed && !same(old, live) && s.editable && <button className="b q" onClick={() => change(live, old, old.name === live.name ? "Go back to the earlier logo?" : `Go back to ${old.name}?`, "Go back")}>{old.name === live.name ? "Go back to the earlier logo" : `Go back to ${old.name}`}</button>}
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
                <Fixed t="The name and icon on the phone’s home screen" d="Android builds them into the app, with the small notification icon and the first picture while the app opens. They need a new app build." />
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
const Lockup = ({ b, say }: { b: Look; say: string }) => <div><span className="meta">{say}</span><span className="lk"><Mark b={b} /><b>{b.name}</b></span></div>;
const Spot = ({ t, children }: { t: string; children: ReactNode }) => <figure><figcaption className="meta">{t}</figcaption>{children}</figure>;

/** The places people see it, drawn small. */
function Preview({ theme, b }: { theme: "light" | "dark"; b: Look }) {
  return (
    <div className="look" style={{ colorScheme: theme }} role="group" aria-label={theme === "light" ? "Light theme" : "Dark theme"}>
      <Spot t="Home, top of the page"><div className="pv top"><i /><Mark b={b} /><i /></div></Spot>
      <Spot t="You and Community, heading"><div className="pv top"><i /><span className="hand">{b.name}</span><i /></div></Spot>
      <Spot t="Sign in"><div className="pv in"><span className="lk bigger"><Mark b={b} /><b>{b.name}</b></span><span className="go">Continue with Google</span></div></Spot>
      <Spot t="A shared post in a browser"><div className="pv web"><span className="lk"><Mark b={b} /><b>{b.name}</b></span><span className="still" /><span className="go">Open in {b.name}</span></div></Spot>
      <Spot t="This panel"><div className="pv top" style={{ justifyContent: "flex-start" }}><span className="lk"><Mark b={b} /><b>{b.name}</b></span><span className="meta">admin</span></div></Spot>
    </div>
  );
}
