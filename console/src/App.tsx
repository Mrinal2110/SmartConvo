import {
  IconBooks, IconChartLine, IconHash, IconDatabase, IconLayoutCards, IconRosetteDiscountCheck, IconFlag, IconHistory, IconLogout, IconMoon, IconSettings, IconSun, IconUsers,
} from "@tabler/icons-react";
import { useQuery } from "@tanstack/react-query";
import type { User } from "firebase/auth";
import { type ComponentType, useCallback, useEffect, useState } from "react";
import { Wordmark } from "./components/Wordmark";
import { ErrorBox, Loading, Toast } from "./components/ui";
import { ApiError, get } from "./lib/api";
import { signIn, signOut, watch } from "./lib/firebase";
import { setTheme, useTheme } from "./lib/theme";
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
const NAV: { route: Route; label: string; icon: ComponentType<{ size?: number; stroke?: number }>; roles: Role[] }[] = [
  { route: "overview", label: "Overview", icon: IconChartLine, roles: ["admin", "moderator"] },
  { route: "moderation", label: "Moderation", icon: IconFlag, roles: ["admin", "moderator"] },
  { route: "library", label: "Library", icon: IconBooks, roles: ["admin", "moderator"] },
  { route: "official", label: "Official content", icon: IconRosetteDiscountCheck, roles: ["admin", "moderator"] },
  { route: "hashtags", label: "Hashtags", icon: IconHash, roles: ["admin", "moderator"] },
  { route: "look", label: "App look", icon: IconLayoutCards, roles: ["admin"] },
  { route: "demo", label: "Demo data", icon: IconDatabase, roles: ["admin", "moderator"] },
  { route: "users", label: "Users", icon: IconUsers, roles: ["admin"] },
  { route: "audit", label: "Audit log", icon: IconHistory, roles: ["admin", "moderator"] },
  { route: "settings", label: "Settings", icon: IconSettings, roles: ["admin"] },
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
  return (
    <div className="min-h-screen lg:grid lg:grid-cols-[232px_1fr]">
      <aside className="lg:sticky lg:top-0 lg:h-screen bg-base-200 border-b lg:border-b-0 lg:border-r hairline flex lg:flex-col">
        <div className="px-5 py-4 lg:py-6 flex items-center"><Wordmark size={34} label="console" /></div>
        <nav aria-label="Pages" className="flex lg:flex-col gap-1 px-2 lg:px-3 overflow-x-auto flex-1 items-center lg:items-stretch">
          {nav.map((n) => {
            const active = n.route === current;
            const Icon = n.icon;
            return (
              <a key={n.route} href={`#/${n.route}`} aria-current={active ? "page" : undefined}
                className={`relative flex items-center gap-3 rounded-field px-3 py-2 text-sm whitespace-nowrap transition-colors ${active ? "bg-base-100 font-medium" : "muted hover:bg-base-300 hover:text-base-content"}`}
                style={{ transitionDuration: "var(--dore-hover)" }}>
                {active && <span className="hidden lg:block absolute left-0 top-2 bottom-2 w-[3px] rounded-full bg-accent" aria-hidden />}
                <Icon size={18} stroke={1.5} />
                <span>{n.label}</span>
                {n.route === "moderation" && open > 0 && (
                  <span className="ml-auto text-xs tabular-nums bg-neutral text-neutral-content rounded-full px-1.5">{open}</span>
                )}
              </a>
            );
          })}
        </nav>
        <div className="hidden lg:block p-4 border-t hairline text-xs">
          <div className="truncate font-medium">{me.name || me.email}</div>
          <div className="muted capitalize">{me.role}</div>
          <div className="flex gap-1 mt-3">
            <button className="btn btn-ghost btn-xs" onClick={() => setTheme(theme === "dark" ? "light" : "dark")}
              aria-label={theme === "dark" ? "Light theme" : "Dark theme"}>
              {theme === "dark" ? <IconSun size={16} stroke={1.5} /> : <IconMoon size={16} stroke={1.5} />}
            </button>
            <button className="btn btn-ghost btn-xs" onClick={() => signOut()}><IconLogout size={16} stroke={1.5} /> Sign out</button>
          </div>
        </div>
      </aside>
      <main className="p-5 lg:p-10 max-w-[1240px] w-full">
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
        <button className="lg:hidden btn btn-ghost btn-sm mt-10" onClick={() => signOut()}><IconLogout size={16} stroke={1.5} /> Sign out</button>
      </main>
      <Toast text={toast} onDone={clear} />
    </div>
  );
}
