import {
  IconBooks, IconChartLine, IconChevronDown, IconDots, IconHash, IconDatabase, IconLayoutCards, IconRosetteDiscountCheck, IconFlag, IconHistory, IconLogout, IconSettings, IconUsers,
} from "@tabler/icons-react";
import { useQuery } from "@tanstack/react-query";
import type { User } from "firebase/auth";
import { type ComponentType, useCallback, useEffect, useState } from "react";
import { Wordmark } from "./components/Wordmark";
import { ErrorBox, Loading, Segmented, Toast } from "./components/ui";
import { ApiError, get } from "./lib/api";
import { signIn, signOut, watch } from "./lib/firebase";
import { MODES, setTheme, useTheme } from "./lib/theme";
import type { Me, ReportItem, Role } from "./lib/types";
import { Audit } from "./pages/Audit";
import { Demo } from "./pages/Demo";
import { Hashtags } from "./pages/Hashtags";
import { Look } from "./pages/Look";
import { Library } from "./pages/Library";
import { Moderation } from "./pages/Moderation";
import { Official } from "./pages/Official";
import { Overview } from "./pages/Overview";
import { Settings } from "./pages/Settings";
import { Users } from "./pages/Users";

const DEMO = import.meta.env.DEV && import.meta.env.VITE_DEMO === "1";

type Route = "overview" | "moderation" | "library" | "official" | "hashtags" | "look" | "demo" | "users" | "audit" | "settings";
// Pages used every day sit in the dock; the rest (rare: true) wait behind More.
const NAV: { route: Route; label: string; icon: ComponentType<{ size?: number; stroke?: number }>; roles: Role[]; rare?: boolean }[] = [
  { route: "overview", label: "Overview", icon: IconChartLine, roles: ["admin", "moderator"] },
  { route: "moderation", label: "Moderation", icon: IconFlag, roles: ["admin", "moderator"] },
  { route: "library", label: "Library", icon: IconBooks, roles: ["admin", "moderator"] },
  { route: "hashtags", label: "Hashtags", icon: IconHash, roles: ["admin", "moderator"] },
  { route: "users", label: "Users", icon: IconUsers, roles: ["admin"] },
  { route: "look", label: "App look", icon: IconLayoutCards, roles: ["admin"] },
  { route: "settings", label: "Settings", icon: IconSettings, roles: ["admin"] },
  { route: "official", label: "Official content", icon: IconRosetteDiscountCheck, roles: ["admin", "moderator"], rare: true },
  { route: "demo", label: "Demo data", icon: IconDatabase, roles: ["admin", "moderator"], rare: true },
  { route: "audit", label: "Audit log", icon: IconHistory, roles: ["admin", "moderator"], rare: true },
];

function useRoute(): [Route] {
  const read = () => (location.hash.replace(/^#\/?/, "") || "overview") as Route;
  const [r, setR] = useState<Route>(read);
  useEffect(() => {
    const on = () => setR(read());
    window.addEventListener("hashchange", on);
    return () => window.removeEventListener("hashchange", on);
  }, []);
  return [r];
}

export function App() {
  const [user, setUser] = useState<User | null | undefined>(DEMO ? ({} as User) : undefined);
  useEffect(() => (DEMO ? undefined : watch(setUser)), []);
  if (user === undefined) return <Loading label="Starting" />;
  if (user === null) return <SignIn />;
  return <Signed />;
}

function SignIn({ problem }: { problem?: string }) {
  const [err, setErr] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);
  return (
    <main className="min-h-screen grid place-items-center p-6">
      <div className="w-full max-w-sm text-center">
        <Wordmark size={72} />
        <p className="eyebrow mt-2">console</p>
        <p className="text-sm muted mt-6">For DoRe staff. Sign in with the Google account your admin added.</p>
        {problem && <div className="mt-4"><ErrorBox error={new Error(problem)} /></div>}
        {!!err && <div className="mt-4"><ErrorBox error={err} /></div>}
        <button className="btn btn-primary w-full mt-6" disabled={busy}
          onClick={async () => { setBusy(true); setErr(null); try { await signIn(); } catch (e) { setErr(e); } finally { setBusy(false); } }}>
          {busy && <span className="loading loading-spinner loading-xs" />} Continue with Google
        </button>
        <p className="text-xs muted mt-6">Closing this tab signs you out.</p>
      </div>
    </main>
  );
}

function Signed() {
  const me = useQuery({ queryKey: ["me"], queryFn: () => get<Me>("/me"), retry: false });
  if (me.isLoading) return <Loading label="Checking your role" />;
  if (me.error) {
    const e = me.error;
    const msg = e instanceof ApiError && e.status === 403
      ? "This Google account isn't DoRe staff. Ask an admin to add you, then sign in again."
      : e instanceof Error ? e.message : "Couldn't check your role.";
    return <Denied message={msg} />;
  }
  return <Shell me={me.data!} />;
}

function Denied({ message }: { message: string }) {
  return (
    <main className="min-h-screen grid place-items-center p-6">
      <div className="w-full max-w-sm text-center">
        <Wordmark size={72} />
        <div className="mt-6"><ErrorBox error={new Error(message)} /></div>
        <button className="btn btn-ghost btn-sm mt-6" onClick={() => signOut()}>Use another account</button>
      </div>
    </main>
  );
}

function Shell({ me }: { me: Me }) {
  const [route] = useRoute();
  const theme = useTheme();
  const [toast, setToast] = useState<string | null>(null);
  const clear = useCallback(() => setToast(null), []);
  const nav = NAV.filter((n) => n.roles.includes(me.role));
  const current = nav.find((n) => n.route === route) ? route : "overview";
  const reports = useQuery({ queryKey: ["reports"], queryFn: () => get<{ items: ReportItem[] }>("/reports"), refetchInterval: 60_000 });
  const open = reports.data?.items.length ?? 0;
  useEffect(() => {
    document.title = `${nav.find((n) => n.route === current)?.label ?? "Console"} · dore console`;
  }, [current]); // eslint-disable-line react-hooks/exhaustive-deps
  const daily = nav.filter((n) => !n.rare);
  const rare = nav.filter((n) => n.rare);
  const rareOn = rare.find((n) => n.route === current);
  return (
    <div className="min-h-screen">
      <header className="sticky top-0 z-30 bg-base-200 border-b hairline">
        <div className="max-w-[1280px] mx-auto px-4 lg:px-6 py-2.5 flex flex-wrap items-center gap-3">
          <a href="#/overview" className="shrink-0"><Wordmark size={26} label="console" /></a>
          {/* The More menu sits outside the scrolling strip: a scroll box would clip its drop-down. */}
          <nav aria-label="Pages" className="order-3 md:order-none w-full md:w-auto md:mx-auto flex items-center gap-0.5 p-1 rounded-full bg-base-100 border hairline">
            <div className="flex items-center gap-0.5 overflow-x-auto min-w-0 flex-1">
            {daily.map((n) => {
              const active = n.route === current;
              const Icon = n.icon;
              return (
                <a key={n.route} href={`#/${n.route}`} aria-current={active ? "page" : undefined} title={n.label}
                  className={`flex items-center gap-2 h-8 px-3 rounded-full text-[13px] whitespace-nowrap transition-colors ${active ? "bg-primary text-primary-content font-semibold" : "muted hover:text-base-content"}`}
                  style={{ transitionDuration: "var(--dore-hover)" }}>
                  <Icon size={16} stroke={1.75} />
                  <span className="hidden lg:inline">{n.label}</span>
                  {n.route === "moderation" && open > 0 && (
                    <span className="text-[10px] font-semibold tabular-nums bg-error text-error-content rounded-full px-1.5 leading-4">{open}</span>
                  )}
                </a>
              );
            })}
            </div>
            {rare.length > 0 && (
              <div className="dropdown dropdown-end">
                <div tabIndex={0} role="button" title="More pages"
                  className={`flex items-center gap-2 h-8 px-3 rounded-full text-[13px] whitespace-nowrap cursor-pointer ${rareOn ? "bg-primary text-primary-content font-semibold" : "muted hover:text-base-content"}`}>
                  {rareOn ? <rareOn.icon size={16} stroke={1.75} /> : <IconDots size={16} stroke={1.75} />}
                  <span className="hidden lg:inline">{rareOn ? rareOn.label : "More"}</span>
                  <IconChevronDown size={14} stroke={1.75} />
                </div>
                <ul tabIndex={0} className="dropdown-content menu z-40 mt-2 w-52 p-1.5 rounded-box bg-base-100 border hairline shadow-lg">
                  {rare.map((n) => (
                    <li key={n.route}><a href={`#/${n.route}`} className={n.route === current ? "font-semibold" : ""}
                      onClick={() => (document.activeElement as HTMLElement | null)?.blur()}>
                      <n.icon size={16} stroke={1.75} /> {n.label}</a></li>
                  ))}
                </ul>
              </div>
            )}
          </nav>
          <div className="ml-auto md:ml-0 flex items-center gap-2">
            <Segmented label="Theme" value={theme} onChange={setTheme} options={MODES} />
            <div className="dropdown dropdown-end">
              <div tabIndex={0} role="button" title={me.email}
                className="size-8 rounded-full bg-base-300 grid place-items-center text-xs font-semibold cursor-pointer">
                {initials(me.name || me.email)}
              </div>
              <div tabIndex={0} className="dropdown-content z-40 mt-2 w-56 p-3 rounded-box bg-base-100 border hairline shadow-lg text-xs">
                <div className="truncate font-medium text-sm">{me.name || me.email}</div>
                <div className="muted capitalize">{me.role}</div>
                <button className="btn btn-ghost btn-sm w-full justify-start mt-2" onClick={() => signOut()}>
                  <IconLogout size={16} stroke={1.5} /> Sign out
                </button>
              </div>
            </div>
          </div>
        </div>
      </header>
      <main className="px-4 lg:px-6 py-5 lg:py-6 max-w-[1280px] mx-auto w-full">
        {current === "overview" && <Overview />}
        {current === "moderation" && <Moderation toast={setToast} />}
        {current === "library" && <Library toast={setToast} />}
        {current === "official" && <Official role={me.role} toast={setToast} />}
        {current === "hashtags" && <Hashtags toast={setToast} />}
        {current === "look" && <Look toast={setToast} />}
        {current === "demo" && <Demo role={me.role} toast={setToast} />}
        {current === "users" && <Users toast={setToast} me={me.uid} />}
        {current === "audit" && <Audit role={me.role} />}
        {current === "settings" && <Settings toast={setToast} me={me.uid} />}
      </main>
      <Toast text={toast} onDone={clear} />
    </div>
  );
}

/** Up to three initials, like the app's avatars. */
function initials(s: string): string {
  return s.split(/[\s@._-]+/).filter(Boolean).slice(0, 3).map((w) => w[0]!.toUpperCase()).join("") || "?";
}
