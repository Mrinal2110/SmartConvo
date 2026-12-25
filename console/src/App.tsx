import { ChartColumn, FileText, Gauge, History, Inbox, type LucideIcon, Menu, Plus, SlidersHorizontal, UserRound, Users } from "lucide-react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import type { User } from "firebase/auth";
import { Component, useCallback, useEffect, useMemo, useState } from "react";
import { Logo, useBrand } from "./components/Logo";
import { DeskProvider, Problem, TabsContext, Wait } from "./components/ui";
import { ApiError, get } from "./lib/api";
import { type Opened, RoomContext } from "./lib/desk";
import { signIn, signOut, watch } from "./lib/firebase";
import { type Look, savedLook, setLook } from "./lib/theme";
import type { Me } from "./lib/types";
import { CapDrawer, Caps, Crowd, Speed } from "./pages/Capacity";
import { type BrandDraft, BrandPage } from "./pages/Brand";
import { Codes } from "./pages/Codes";
import { Communities, CommunityDrawer } from "./pages/Communities";
import { Controls, type Draft, Slip } from "./pages/Controls";
import { Hashtags } from "./pages/Hashtags";
import { Doing, Numbers, Space } from "./pages/Numbers";
import { FindPerson, PersonDrawer } from "./pages/People";
import { Policies, type PolicyDraft } from "./pages/Policies";
import { NOTHING, Post, type Writing } from "./pages/Post";
import { PostDrawer, Posts } from "./pages/Posts";
import { Record } from "./pages/Record";
import { ReportDrawer } from "./pages/Reports";
import { AlarmDrawer, FileDrawer } from "./pages/Safety";
import { Staff } from "./pages/Staff";
import { Switches } from "./pages/Switches";
import { Ticks } from "./pages/Ticks";
import { useWaiting, Waiting } from "./pages/Waiting";
import { app, setBrand } from "./lib/brand";

const DEMO = import.meta.env.DEV && import.meta.env.VITE_DEMO === "1";

type Entry = { id: string; name: string; admin?: true };
type Section = { name: string; icon: LucideIcon; pages: Entry[] };
/** Nine places in the menu. The pages inside each one are tabs. */
const MENU: Section[] = [
  { name: "Post", icon: Plus, pages: [{ id: "post", name: "Post", admin: true }] },
  { name: "Waiting", icon: Inbox, pages: [{ id: "waiting", name: "Waiting" }] },
  { name: "Communities", icon: Users, pages: [{ id: "communities", name: "Communities" }] },
  { name: "People", icon: UserRound, pages: [{ id: "find", name: "Find a person", admin: true }, { id: "codes", name: "QR code", admin: true }] },
  { name: "Content", icon: FileText, pages: [{ id: "posts", name: "Posts" }, { id: "hashtags", name: "Hashtags" }, { id: "ticks", name: "Ticks" }] },
  { name: "Capacity", icon: Gauge, pages: [{ id: "caps", name: "Caps", admin: true }, { id: "crowd", name: "If more people come", admin: true }, { id: "speed", name: "Speed", admin: true }] },
  { name: "Numbers", icon: ChartColumn, pages: [{ id: "numbers", name: "People" }, { id: "doing", name: "What they do" }, { id: "space", name: "My Space" }] },
  { name: "App", icon: SlidersHorizontal, pages: [{ id: "controls", name: "App controls", admin: true }, { id: "switches", name: "Switches", admin: true }, { id: "brand", name: "Name and logo", admin: true }, { id: "policies", name: "Policies", admin: true }] },
  { name: "Records", icon: History, pages: [{ id: "record", name: "Record" }, { id: "staff", name: "Staff", admin: true }] },
];
/** Addresses from before the menu changed. */
const MOVED: globalThis.Record<string, string> = { reports: "waiting", own: "post", people: "find", groups: "find" };

/** The page is in the address: #find?q=asha. */
function useAddress() {
  const read = () => {
    const [id, query] = location.hash.replace(/^#\/?/, "").split("?");
    return { id: MOVED[id!] ?? (id || "waiting"), query: new URLSearchParams(query), key: location.hash };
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
        <Shell me={me} admin={admin} writing={writing} setWriting={setWriting} write={write} />
        {opened?.kind === "report" && <ReportDrawer key={opened.item.id} r={opened.item} onClose={close} />}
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

type Pen = { writing: Writing; setWriting: (f: (w: Writing) => Writing) => void; write: (community: string) => void };
function Shell({ me, admin, writing, setWriting, write }: { me: Me; admin: boolean } & Pen) {
  const at = useAddress();
  const { name: called } = useBrand();
  const menuFor = useMemo(() => MENU.map((s) => ({ ...s, pages: s.pages.filter((p) => admin || !p.admin) })).filter((s) => s.pages.length), [admin]);
  const section = menuFor.find((s) => s.pages.some((p) => p.id === at.id)) ?? menuFor.find((s) => s.name === "Waiting")!;
  const page = section.pages.find((p) => p.id === at.id) ?? section.pages[0]!;
  const [menu, setMenu] = useState(false);
  const [look, pickLook] = useState<Look>(savedLook);
  const [draft, setDraft] = useState<Draft>({});
  const [policy, setPolicy] = useState<PolicyDraft>({});
  const [brand, setBrandDraft] = useState<BrandDraft>({});
  const [picked, setPicked] = useState<string[]>([]);
  const things = useWaiting().items, waiting = things.length;
  const changes = Object.keys(draft).length;
  const count: globalThis.Record<string, number> = { waiting, ticks: things.filter((w) => w.kind === "tick").length, controls: changes };
  const unsaved = changes > 0 || !!(writing.text || writing.code || writing.file || writing.given) || Object.values(policy).some((v) => v !== undefined) || Object.keys(brand).length > 0;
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
  useEffect(() => {
    if (!unsaved) return;
    const warn = (e: BeforeUnloadEvent) => e.preventDefault();
    addEventListener("beforeunload", warn);
    return () => removeEventListener("beforeunload", warn);
  }, [unsaved]);
  return (
    <div className={menu ? "menu" : ""}>
      <div id="app">
        <div id="top"><button aria-label="Open menu" aria-expanded={menu} onClick={() => setMenu(true)}><Menu className="i" /></button><Logo className="l" /><span className="sp" />{waiting > 0 && <mark>{waiting} waiting</mark>}{admin && page.id !== "post" && <a className="b k" href="#post"><Plus className="i" aria-hidden />Post</a>}</div>
        <div id="side">
          <div className="logo"><Logo />admin</div>
          <nav aria-label="Pages">{menuFor.map((s) => {
            const n = s.pages.reduce((t, p) => t + (p.id === "ticks" ? 0 : count[p.id] ?? 0), 0); // tick requests are already among the waiting
            return <a key={s.name} href={`#${s.pages[0]!.id}`} className={s.name === "Post" ? "new" : undefined} aria-current={s === section ? "page" : undefined}><s.icon className="i" aria-hidden />{s.name}{n > 0 && <mark>{n}</mark>}</a>;
          })}</nav>
          <div className="who">
            <div><b>{me.name || me.email}</b><br />{admin ? "Admin" : "Moderator"}</div>
            <label>Look<select className="f" value={look} onChange={(e) => { const v = e.target.value as Look; pickLook(v); setLook(v); }}><option value="">Same as computer</option><option value="light">Light</option><option value="dark">Dark</option></select></label>
            <button className="link" onClick={() => signOut()}>Sign out</button>
          </div>
        </div>
        <main id="main" key={at.key}><TabsContext value={section.pages.length > 1 ? <nav className="tabs" aria-label={section.name}>{section.pages.map((p) => (
          <a key={p.id} href={`#${p.id}`} aria-current={p === page ? "page" : undefined}>{p.name}{!!count[p.id] && <mark>{count[p.id]}</mark>}</a>
        ))}</nav> : null}><PageGuard>
          {page.id === "post" && <Post w={writing} setW={setWriting} />}
          {page.id === "waiting" && <Waiting picked={picked} setPicked={setPicked} />}
          {page.id === "find" && <FindPerson find={at.query.get("q") ?? ""} />}
          {page.id === "codes" && <Codes />}
          {page.id === "posts" && <Posts find={at.query.get("q") ?? ""} />}
          {page.id === "communities" && <Communities find={at.query.get("q") ?? ""} draft={draft} setDraft={setDraft} write={write} />}
          {page.id === "hashtags" && <Hashtags />}
          {page.id === "ticks" && <Ticks />}
          {page.id === "caps" && <Caps />}
          {page.id === "crowd" && <Crowd />}
          {page.id === "speed" && <Speed />}
          {page.id === "numbers" && <Numbers />}
          {page.id === "doing" && <Doing />}
          {page.id === "space" && <Space />}
          {page.id === "controls" && <Controls draft={draft} setDraft={setDraft} start={at.query.get("group") ?? ""} />}
          {page.id === "switches" && <Switches />}
          {page.id === "brand" && <BrandPage draft={brand} setDraft={setBrandDraft} />}
          {page.id === "policies" && <Policies draft={policy} setDraft={setPolicy} />}
          {page.id === "record" && <Record />}
          {page.id === "staff" && <Staff />}
        </PageGuard></TabsContext></main>
      </div>
      <div id="veil" onClick={() => setMenu(false)} />
      {admin && !picked.length && <Slip draft={draft} setDraft={setDraft} />}
    </div>
  );
}
