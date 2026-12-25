import { Menu, Plus, Search } from "lucide-react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import type { User } from "firebase/auth";
import { Component, Fragment, useCallback, useEffect, useMemo, useState } from "react";
import { Finder } from "./components/Finder";
import { Logo, useBrand } from "./components/Logo";
import { DeskProvider, Problem, TabsContext, Wait } from "./components/ui";
import { ApiError, get } from "./lib/api";
import { BY_KEY } from "./lib/controls";
import { type Opened, RoomContext } from "./lib/desk";
import { signIn, signOut, watch } from "./lib/firebase";
import { ROLE_NAME } from "./lib/format";
import { menuFor, MOVED } from "./lib/menu";
import { type Look, savedLook, setLook } from "./lib/theme";
import type { Me } from "./lib/types";
import { CapDrawer, Caps, Crowd, Speed } from "./pages/Capacity";
import { type BackDraft, BackgroundsPage } from "./pages/Backgrounds";
import { Overview } from "./pages/Overview";
import { type BrandDraft, BrandPage } from "./pages/Brand";
import { Codes } from "./pages/Codes";
import { Communities, CommunityDrawer } from "./pages/Communities";
import { Controls, type Draft, showSetting, Slip } from "./pages/Controls";
import { Hashtags } from "./pages/Hashtags";
import { Doing, Numbers, Space } from "./pages/Numbers";
import { FindPerson, PersonDrawer } from "./pages/People";
import { Policies, type PolicyDraft } from "./pages/Policies";
import { NOTHING, Post, type Writing } from "./pages/Post";
import { PostDrawer, Posts } from "./pages/Posts";
import { Record } from "./pages/Record";
import { ReportDrawer, RequestDrawer } from "./pages/Reports";
import { AlarmDrawer, FileDrawer } from "./pages/Safety";
import { Staff } from "./pages/Staff";
import { Kept } from "./pages/Switches";
import { Ticks } from "./pages/Ticks";
import { useWaiting, Waiting } from "./pages/Waiting";
import { app, setBrand } from "./lib/brand";

const DEMO = import.meta.env.DEV && import.meta.env.VITE_DEMO === "1";

const MAC = /Mac|iPhone|iPad/.test(navigator.platform);
/** The pages that hold only settings (lib/controls.ts). Without a [sub], the settings say it. */
const SETTINGS: globalThis.Record<string, { title: string; sub?: string }> = {
  "posts-look": { title: "How posts look", sub: "What a post shows, and how." },
  "posts-rules": { title: "Limits on posting" },
  "reports-rules": { title: "Report rules" },
  "hashtags-look": { title: "How hashtags look" },
  "people-rules": { title: "Access", sub: "What people need before they can use the app, and who gets the lower daily limits." },
  "home-look": { title: "Home" }, "myspace-look": { title: "My Space" }, "profile-look": { title: "Profile" },
  counting: { title: "Counting" },
};

/** Pages of charts use the whole width. */
const CHARTS = new Set(["overview", "posts", "hashtags", "communities", "find"]);

/** The page is in the address: #find?q=asha. */
function useAddress() {
  const read = () => {
    const [id, query] = location.hash.replace(/^#\/?/, "").split("?");
    return { id: MOVED[id!] ?? (id || "overview"), query: new URLSearchParams(query), key: location.hash };
  };
  const [at, setAt] = useState(read);
  useEffect(() => {
    const on = () => { setAt(read()); scrollTo(0, 0); };
    addEventListener("hashchange", on);
    return () => removeEventListener("hashchange", on);
  }, []);
  return at;
}

export function App() {
  const [user, setUser] = useState<User | null | undefined>(DEMO ? ({} as User) : undefined);
  useEffect(() => (DEMO ? undefined : watch(setUser)), []);
  if (user === undefined) return <Door><Wait>Starting</Wait></Door>;
  if (user === null) return <SignIn />;
  return <SignedIn />;
}

function Door({ children }: { children: React.ReactNode }) {
  return <main className="door" style={{ maxWidth: "none" }}><div><div className="logo"><Logo />admin</div>{children}</div></main>;
}

function SignIn() {
  const [err, setErr] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);
  const go = async () => {
    setBusy(true);
    setErr(null);
    try { await signIn(); } catch (e) { setErr(e); } finally { setBusy(false); }
  };
  return (
    <Door>
      <p className="sub">For {app()} staff. Use the Google account an admin added.</p>
      {!!err && <Problem error={err} />}
      <button className="b k" disabled={busy} onClick={go}>{busy ? "Waiting for Google" : "Sign in with Google"}</button>
      <p className="meta">Closing this tab signs you out.</p>
    </Door>
  );
}

function SignedIn() {
  const me = useQuery({ queryKey: ["me"], queryFn: () => get<Me>("/me"), retry: false });
  const named = me.data?.brand;
  useEffect(() => { if (named) setBrand(named); }, [named]);
  if (me.isLoading) return <Door><Wait>Checking your role</Wait></Door>;
  if (!me.data) {
    const notStaff = me.error instanceof ApiError && me.error.status === 403;
    return (
      <Door>
        <Problem error={notStaff ? new Error(`This Google account isn’t ${app()} staff. Ask an admin to add you, then sign in again.`) : me.error} retry={notStaff ? undefined : () => me.refetch()} />
        <button className="b" onClick={() => signOut()}>Use another account</button>
      </Door>
    );
  }
  return <Panel me={me.data} />;
}

function Panel({ me }: { me: Me }) {
  const qc = useQueryClient();
  const refresh = useCallback(() => { void qc.invalidateQueries(); }, [qc]);
  const [opened, setOpened] = useState<Opened | null>(null);
  const [writing, setWriting] = useState<Writing>(NOTHING);
  const write = useCallback((id: string) => { setWriting((w) => ({ ...w, as: id })); location.hash = "post"; }, []);
  const admin = me.role === "admin";
  const close = useCallback(() => setOpened(null), []);
  const room = useMemo(() => ({ me, admin, open: setOpened, close }), [me, admin, close]);
  return (
    <RoomContext value={room}>
      <DeskProvider refresh={refresh}>
        {me.role === "writer" ? <WriterShell me={me} writing={writing} setWriting={setWriting} />
          : <Shell me={me} admin={admin} writing={writing} setWriting={setWriting} write={write} />}
        {opened?.kind === "report" && <ReportDrawer key={opened.item.id} r={opened.item} onClose={close} />}
        {opened?.kind === "request" && <RequestDrawer key={opened.item.id} r={opened.item} onClose={close} />}
        {opened?.kind === "community" && <CommunityDrawer key={opened.item.id} c={opened.item} onClose={close} write={write} />}
        {opened?.kind === "post" && <PostDrawer key={opened.item.id} p={opened.item} onClose={close} />}
        {opened?.kind === "file" && <FileDrawer key={opened.item.id} f={opened.item} onClose={close} />}
        {opened?.kind === "alarm" && <AlarmDrawer key={opened.item.id} a={opened.item} onClose={close} />}
        {opened?.kind === "person" && <PersonDrawer key={opened.uid} uid={opened.uid} onClose={close} />}
        {opened?.kind === "cap" && <CapDrawer key={opened.item.key} c={opened.item} onClose={close} />}
      </DeskProvider>
    </RoomContext>
  );
}

/** One page that breaks says so, and the menu and the other pages carry on. */
class PageGuard extends Component<{ children: React.ReactNode }, { error: unknown }> {
  state = { error: null as unknown };
  static getDerivedStateFromError(error: unknown) { return { error }; }
  render() {
    return this.state.error ? <Problem error={new Error("This page hit a problem it couldn’t get past.")} retry={() => this.setState({ error: null })} /> : this.props.children;
  }
}

const started = (w: Writing) => !!(w.text || w.code || w.file || w.given || w.many.items.some((x) => !x.post && x.state !== "out"));
/** Asks before the tab closes on something that isn't published yet. */
function useWarning(unsaved: boolean) {
  useEffect(() => {
    if (!unsaved) return;
    const warn = (e: BeforeUnloadEvent) => e.preventDefault();
    addEventListener("beforeunload", warn);
    return () => removeEventListener("beforeunload", warn);
  }, [unsaved]);
}

function Who({ me }: { me: Me }) {
  const [look, pickLook] = useState<Look>(savedLook);
  return (
    <div className="who">
      <div><b>{me.name || me.email}</b><br />{ROLE_NAME[me.role]}</div>
      <label>Look<select className="f" value={look} onChange={(e) => { const v = e.target.value as Look; pickLook(v); setLook(v); }}><option value="">Same as computer</option><option value="light">Light</option><option value="dark">Dark</option></select></label>
      <button className="link" onClick={() => signOut()}>Sign out</button>
    </div>
  );
}

/** A writer has one page: write, and what they posted. The server refuses them everything else. */
function WriterShell({ me, writing, setWriting }: { me: Me } & Omit<Pen, "write">) {
  useBrand();
  useWarning(started(writing));
  useEffect(() => { document.title = `Post · ${app()}`; });
  return (
    <div className="solo">
      <header><div className="logo"><Logo /></div><Who me={me} /></header>
      <main id="main"><PageGuard><Post w={writing} setW={setWriting} /></PageGuard></main>
    </div>
  );
}

type Pen = { writing: Writing; setWriting: (f: (w: Writing) => Writing) => void; write: (community: string) => void };
function Shell({ me, admin, writing, setWriting, write }: { me: Me; admin: boolean } & Pen) {
  const at = useAddress();
  const { name: called } = useBrand();
  const sections = useMemo(() => menuFor(admin), [admin]);
  const section = sections.find((s) => s.pages.some((p) => p.id === at.id)) ?? sections.find((s) => s.name === "Overview")!;
  const page = section.pages.find((p) => p.id === at.id) ?? section.pages[0]!;
  const mark = at.query.get("at") ?? "";
  const [menu, setMenu] = useState(false);
  const [finding, setFinding] = useState(false);
  const [draft, setDraft] = useState<Draft>({});
  const [policy, setPolicy] = useState<PolicyDraft>({});
  const [brand, setBrandDraft] = useState<BrandDraft>({});
  const [backs, setBacks] = useState<BackDraft>({});
  const [picked, setPicked] = useState<string[]>([]);
  const things = useWaiting().items, waiting = things.length;
  const changes = Object.keys(draft).length;
  const count: globalThis.Record<string, number> = { waiting, ticks: things.filter((w) => w.kind === "tick").length };
  for (const k of Object.keys(draft)) if (BY_KEY[k]) count[BY_KEY[k].page] = (count[BY_KEY[k].page] ?? 0) + 1;
  const unsaved = changes > 0 || started(writing) || Object.values(policy).some((v) => v !== undefined) || Object.keys(brand).length > 0 || Object.keys(backs).length > 0;
  useEffect(() => { document.title = `${page.name} · ${app()} admin panel`; }, [page.name, called]);
  useEffect(() => {
    setMenu(false);
    setPicked([]);
    document.querySelector(".tabs [aria-current]")?.scrollIntoView({ block: "nearest", inline: "center" }); // on a phone the tabs scroll sideways
  }, [at.key]);
  useEffect(() => {
    if (!menu) return;
    const key = (e: KeyboardEvent) => e.key === "Escape" && setMenu(false);
    addEventListener("keydown", key);
    return () => removeEventListener("keydown", key);
  }, [menu]);
  useWarning(unsaved);
  useEffect(() => {
    const key = (e: KeyboardEvent) => {
      if (e.key.toLowerCase() !== "k" || !(e.ctrlKey || e.metaKey) || e.altKey || e.shiftKey) return;
      e.preventDefault();
      if (!document.querySelector("dialog[open]")) setFinding(true);
    };
    addEventListener("keydown", key);
    return () => removeEventListener("keydown", key);
  }, []);
  const go = (to: string) => {
    setFinding(false);
    setMenu(false);
    if (location.hash === `#${to}`) showSetting(at.query.get("at") ?? ""); // already there, perhaps scrolled away
    else location.hash = to;
  };
  return (
    <div className={menu ? "menu" : ""}>
      <div id="app">
        <div id="top"><button aria-label="Open menu" aria-expanded={menu} onClick={() => setMenu(true)}><Menu className="i" /></button><Logo className="l" /><span className="sp" /><button aria-label="Find anything" onClick={() => setFinding(true)}><Search className="i" /></button>{waiting > 0 && <mark>{waiting}<span className="wide"> waiting</span></mark>}{admin && page.id !== "post" && <a className="b k" href="#post"><Plus className="i" aria-hidden />Post</a>}</div>
        <div id="side">
          <div className="logo"><Logo />admin</div>
          <button className="find" onClick={() => setFinding(true)}><Search className="i" aria-hidden />Find anything<kbd>{MAC ? "⌘K" : "Ctrl K"}</kbd></button>
          <nav aria-label="Pages">{sections.map((s, i) => {
            const n = s.pages.reduce((t, p) => t + (p.id === "ticks" ? 0 : count[p.id] ?? 0), 0); // tick requests are already among the waiting
            return <Fragment key={s.name}>{!!s.group && s.group !== sections[i - 1]?.group && <p className="grp">{s.group}</p>}<a href={`#${s.pages[0]!.id}`} className={s.name === "Post" ? "new" : undefined} aria-current={s === section ? "page" : undefined}><s.icon className="i" aria-hidden />{s.name}{n > 0 && <mark>{n}</mark>}</a></Fragment>;
          })}</nav>
          <Who me={me} />
        </div>
        <main id="main" key={at.key} className={CHARTS.has(page.id) ? "dash" : undefined}><TabsContext value={section.pages.length > 1 ? <nav className="tabs" aria-label={section.name}>{section.pages.map((p) => (
          <a key={p.id} href={`#${p.id}`} aria-current={p === page ? "page" : undefined}>{p.name}{!!count[p.id] && <mark>{count[p.id]}</mark>}</a>
        ))}</nav> : null}><PageGuard>
          {page.id === "post" && <Post w={writing} setW={setWriting} />}
          {page.id === "overview" && <Overview />}
          {page.id === "waiting" && <Waiting start={at.query.get("kind") ?? ""} picked={picked} setPicked={setPicked} />}
          {page.id === "find" && <FindPerson find={at.query.get("q") ?? ""} />}
          {page.id === "codes" && <Codes />}
          {page.id === "posts" && <Posts query={at.query} />}
          {page.id === "communities" && <Communities find={at.query.get("q") ?? ""} start={at.query.get("kind") ?? ""} at={mark} draft={draft} setDraft={setDraft} write={write} />}
          {page.id === "hashtags" && <Hashtags query={at.query} />}
          {page.id === "ticks" && <Ticks />}
          {page.id === "caps" && <Caps />}
          {page.id === "crowd" && <Crowd />}
          {page.id === "speed" && <Speed />}
          {page.id === "numbers" && <Numbers />}
          {page.id === "doing" && <Doing />}
          {page.id === "space" && <Space />}
          {SETTINGS[page.id] && <Controls page={page.id} {...SETTINGS[page.id]!} draft={draft} setDraft={setDraft} at={mark} />}
          {page.id === "kept" && <Kept />}
          {page.id === "brand" && <BrandPage draft={brand} setDraft={setBrandDraft} />}
          {page.id === "backgrounds" && <BackgroundsPage draft={backs} setDraft={setBacks} />}
          {page.id === "policies" && <Policies draft={policy} setDraft={setPolicy} />}
          {page.id === "record" && <Record />}
          {page.id === "team" && <Staff />}
        </PageGuard></TabsContext></main>
      </div>
      {finding && <Finder admin={admin} onGo={go} onClose={() => setFinding(false)} />}
      <div id="veil" onClick={() => setMenu(false)} />
      {admin && !picked.length && <Slip draft={draft} setDraft={setDraft} />}
    </div>
  );
}
