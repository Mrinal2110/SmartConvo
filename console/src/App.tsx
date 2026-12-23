import {
  BookOpen, Building, ChartColumn, FileText, Flag, Hash, History, Inbox, KeyRound, type LucideIcon, Menu, Power, QrCode, Shield, SlidersHorizontal, Users,
} from "lucide-react";
import { useQuery, useQueryClient } from "@tanstack/react-query";
import type { User } from "firebase/auth";
import { Component, useCallback, useEffect, useMemo, useState } from "react";
import { Logo } from "./components/Logo";
import { DeskProvider, Problem, Wait } from "./components/ui";
import { ApiError, get } from "./lib/api";
import { type Opened, RoomContext } from "./lib/desk";
import { signIn, signOut, watch } from "./lib/firebase";
import { type Look, savedLook, setLook } from "./lib/theme";
import type { Me } from "./lib/types";
import { Codes } from "./pages/Codes";
import { Communities, CommunityDrawer } from "./pages/Communities";
import { Controls, type Draft, Slip } from "./pages/Controls";
import { FromDore } from "./pages/FromDore";
import { Hashtags } from "./pages/Hashtags";
import { Numbers } from "./pages/Numbers";
import { GroupDrawer, People, PersonDrawer } from "./pages/People";
import { Policies, type PolicyDraft } from "./pages/Policies";
import { PostDrawer, Posts } from "./pages/Posts";
import { Record } from "./pages/Record";
import { ReportDrawer, Reports } from "./pages/Reports";
import { AlarmDrawer, FileDrawer } from "./pages/Safety";
import { Staff } from "./pages/Staff";
import { Switches } from "./pages/Switches";
import { useAlarms, useReports, useTickRequests, useWaitingFiles, Waiting } from "./pages/Waiting";

const DEMO = import.meta.env.DEV && import.meta.env.VITE_DEMO === "1";

type PageId = "waiting" | "reports" | "people" | "codes" | "communities" | "posts" | "hashtags" | "own" | "controls" | "switches" | "policies" | "numbers" | "record" | "staff";
type Entry = { id: PageId; name: string; icon: LucideIcon; admin?: true };
const NAV: { name: string; pages: Entry[] }[] = [
  { name: "", pages: [{ id: "waiting", name: "Waiting", icon: Inbox }, { id: "reports", name: "Reports", icon: Flag },
    { id: "people", name: "People", icon: Users, admin: true }, { id: "codes", name: "QR code", icon: QrCode, admin: true }] },
  { name: "Content", pages: [{ id: "communities", name: "Communities", icon: Building }, { id: "posts", name: "Posts", icon: FileText },
    { id: "hashtags", name: "Hashtags", icon: Hash }, { id: "own", name: "From dore", icon: BookOpen }] },
  { name: "App", pages: [{ id: "controls", name: "App controls", icon: SlidersHorizontal, admin: true }, { id: "switches", name: "Switches", icon: Power, admin: true },
    { id: "policies", name: "Policies", icon: Shield, admin: true }] },
  { name: "Records", pages: [{ id: "numbers", name: "Numbers", icon: ChartColumn }, { id: "record", name: "Record", icon: History }, { id: "staff", name: "Staff", icon: KeyRound, admin: true }] },
];
const PAGES = NAV.flatMap((g) => g.pages);

/** The page is in the address: #people?q=asha. */
function useAddress() {
  const read = () => {
    const [id, query] = location.hash.replace(/^#\/?/, "").split("?");
    return { id: id || "waiting", query: new URLSearchParams(query), key: location.hash };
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
      <p className="sub">For dore staff. Use the Google account an admin added.</p>
      {!!err && <Problem error={err} />}
      <button className="b k" disabled={busy} onClick={go}>{busy ? "Waiting for Google" : "Sign in with Google"}</button>
      <p className="meta">Closing this tab signs you out.</p>
    </Door>
  );
}

function SignedIn() {
  const me = useQuery({ queryKey: ["me"], queryFn: () => get<Me>("/me"), retry: false });
  if (me.isLoading) return <Door><Wait>Checking your role</Wait></Door>;
  if (!me.data) {
    const notStaff = me.error instanceof ApiError && me.error.status === 403;
    return (
      <Door>
        <Problem error={notStaff ? new Error("This Google account isn’t dore staff. Ask an admin to add you, then sign in again.") : me.error} retry={notStaff ? undefined : () => me.refetch()} />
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
  const admin = me.role === "admin";
  const close = useCallback(() => setOpened(null), []);
  const room = useMemo(() => ({ me, admin, open: setOpened, close }), [me, admin, close]);
  return (
    <RoomContext value={room}>
      <DeskProvider refresh={refresh}>
        <Shell me={me} admin={admin} />
        {opened?.kind === "report" && <ReportDrawer key={opened.item.id} r={opened.item} onClose={close} />}
        {opened?.kind === "community" && <CommunityDrawer key={opened.item.id} c={opened.item} onClose={close} />}
        {opened?.kind === "post" && <PostDrawer key={opened.item.id} p={opened.item} onClose={close} />}
        {opened?.kind === "file" && <FileDrawer key={opened.item.id} f={opened.item} onClose={close} />}
        {opened?.kind === "alarm" && <AlarmDrawer key={opened.item.id} a={opened.item} onClose={close} />}
        {opened?.kind === "person" && <PersonDrawer key={opened.uid} uid={opened.uid} onClose={close} />}
        {opened?.kind === "group" && <GroupDrawer key={opened.id} id={opened.id} onClose={close} />}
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

function Shell({ me, admin }: { me: Me; admin: boolean }) {
  const at = useAddress();
  const page = PAGES.find((p) => p.id === at.id && (admin || !p.admin)) ?? PAGES[0]!;
  const [menu, setMenu] = useState(false);
  const [look, pickLook] = useState<Look>(savedLook);
  const [draft, setDraft] = useState<Draft>({});
  const [policy, setPolicy] = useState<PolicyDraft>({});
  const reports = useReports().data?.items.length ?? 0;
  const ticks = useTickRequests().data?.length ?? 0;
  const files = useWaitingFiles().data?.items.length ?? 0;
  const alarms = useAlarms(admin).data?.items.length ?? 0;
  const waiting = reports + ticks + files + alarms;
  const count: Partial<globalThis.Record<PageId, number>> = { waiting, reports, communities: ticks, controls: Object.keys(draft).length };
  const unsaved = Object.keys(draft).length > 0 || Object.values(policy).some((v) => v !== undefined);
  useEffect(() => { document.title = `${page.name} · dore admin panel`; }, [page.name]);
  useEffect(() => { setMenu(false); }, [at.key]);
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
        <div id="top"><button aria-label="Open menu" aria-expanded={menu} onClick={() => setMenu(true)}><Menu className="i" /></button><Logo className="l" />{waiting > 0 && <mark>{waiting} waiting</mark>}</div>
        <div id="side">
          <div className="logo"><Logo />admin</div>
          <nav aria-label="Pages">{NAV.map((g) => {
            const pages = g.pages.filter((p) => admin || !p.admin);
            return !!pages.length && <div key={g.name}>{g.name && <div className="grp">{g.name}</div>}{pages.map((p) => (
              <a key={p.id} href={`#${p.id}`} aria-current={p === page ? "page" : undefined}><p.icon className="i" aria-hidden />{p.name}{!!count[p.id] && <mark>{count[p.id]}</mark>}</a>
            ))}</div>;
          })}</nav>
          <div className="who">
            <div><b>{me.name || me.email}</b><br />{admin ? "Admin" : "Moderator"}</div>
            <label>Look<select className="f" value={look} onChange={(e) => { const v = e.target.value as Look; pickLook(v); setLook(v); }}><option value="">Same as computer</option><option value="light">Light</option><option value="dark">Dark</option></select></label>
            <button className="link" onClick={() => signOut()}>Sign out</button>
          </div>
        </div>
        <main id="main" key={at.key}><PageGuard>
          {page.id === "waiting" && <Waiting />}
          {page.id === "reports" && <Reports />}
          {page.id === "people" && <People find={at.query.get("q") ?? ""} group={at.query.get("group") ?? ""} />}
          {page.id === "codes" && <Codes />}
          {page.id === "communities" && <Communities find={at.query.get("q") ?? ""} />}
          {page.id === "posts" && <Posts find={at.query.get("q") ?? ""} />}
          {page.id === "hashtags" && <Hashtags />}
          {page.id === "own" && <FromDore />}
          {page.id === "controls" && <Controls draft={draft} setDraft={setDraft} />}
          {page.id === "switches" && <Switches />}
          {page.id === "policies" && <Policies draft={policy} setDraft={setPolicy} />}
          {page.id === "numbers" && <Numbers />}
          {page.id === "record" && <Record />}
          {page.id === "staff" && <Staff />}
        </PageGuard></main>
      </div>
      <div id="veil" onClick={() => setMenu(false)} />
      {admin && <Slip draft={draft} setDraft={setDraft} />}
    </div>
  );
}
