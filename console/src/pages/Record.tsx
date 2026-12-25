import { useInfiniteQuery, useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { Empty, Head, Loaded, Seg } from "../components/ui";
import { get, qs } from "../lib/api";
import { BY_KEY, show as value, type Value } from "../lib/controls";
import { reasonText, useRoom, WHAT } from "../lib/desk";
import { actionLabel, plural, ROLE_NAME, when } from "../lib/format";
import type { AuditEntry, Page, Role, StaffRow, What, Settings } from "../lib/types";
import { app } from "../lib/brand";

type Which = "" | "app" | "content" | "people" | "staff";

export function Record() {
  const { me, admin } = useRoom();
  const [group, setGroup] = useState<Which>("");
  const q = useInfiniteQuery({
    queryKey: ["audit", group], queryFn: ({ pageParam }) => get<Page<AuditEntry>>(`/audit${qs({ group, cursor: pageParam })}`),
    initialPageParam: "", getNextPageParam: (p) => p.next ?? undefined,
  });
  // The server sends only the start of an account's id. Admins may see staff emails, so put those there.
  const staff = useQuery({ queryKey: ["staff"], queryFn: () => get<{ items: StaffRow[] }>("/staff"), enabled: admin });
  const who = (id: string | null) => !id ? app() : me.uid.startsWith(id) ? "You" : staff.data?.items.find((s) => s.uid.startsWith(id))?.email ?? id;
  const items = q.data?.pages.flatMap((p) => p.items) ?? [];
  return (
    <>
      <Head title="Record" sub={admin ? "Everything staff did, with the reason they gave. It can’t be edited." : "What you did. Admins see everyone’s."}>
        <Seg label="Show" value={group} onChange={setGroup} options={[["", "All"], ["app", "App"], ["content", "Content"], ["people", "People"], ["staff", "Team"]]} />
        <button className="b" disabled={!items.length} onClick={() => save(items)}>Save as a sheet</button>
      </Head>
      <Loaded q={q}>
        {items.length ? <ul className="reg">{items.map((e) => <Line key={e.id} e={e} who={e.role === "system" ? "By itself" : who(e.actor)} />)}</ul> : <Empty>Nothing here yet.</Empty>}
        {q.hasNextPage && <div className="more"><button className="b" disabled={q.isFetchingNextPage} onClick={() => q.fetchNextPage()}>Show older</button></div>}
      </Loaded>
    </>
  );
}

function Line({ e, who }: { e: AuditEntry; who: string }) {
  const detail = [why(e), changes(e)].filter(Boolean).join(". ");
  const about = String(e.extra?.label ?? "");
  return (
    <li>
      <div className="t"><b>{actionLabel(e.action, e.target_kind)}{about && `: ${about}`}</b>{detail && <span className="sub">{detail}</span>}</div>
      <span className="meta by">{who}{e.role && e.role !== "system" ? `, ${e.role}` : ""}<b className="dot"> · </b><br /><span style={{ whiteSpace: "nowrap" }} title={new Date(e.at).toLocaleString("en-GB")}>{when(e.at)}</span></span>
    </li>
  );
}

/** Only a removal asks for one of the listed reasons, so elsewhere "other" says nothing. */
const why = (e: AuditEntry) =>
  e.reason === "not_upheld" ? "" : reasonText(e.action === "moderation.remove" ? e.reason : e.reason?.replace(/^other(: *|$)/, ""));

/** What changed, in the words the panel uses: "Headline size 23 sp to 21 sp". */
export function changes(e: Pick<AuditEntry, "action" | "target_id" | "before" | "after"> & { extra?: Record<string, unknown> }): string {
  const obj = (v: unknown): v is Record<string, unknown> => !!v && typeof v === "object" && !Array.isArray(v);
  if (e.action === "access.apply" && obj(e.after)) {
    const a = e.after as { what: What | "ai"; on: boolean; people: number };
    return `${a.on ? "Gave" : "Took"} ${WHAT[a.what]} ${a.on ? "to" : "from"} ${plural(a.people, "person", "people")}`;
  }
  if (e.action === "access.group_delete" && obj(e.before)) return String(e.before.name ?? "");
  if (e.action === "access.group") {
    const n = Array.isArray(e.extra?.removed) ? e.extra.removed.length : 0;
    if (n) return `Took ${plural(n, "person", "people")} out`;
  }
  if (obj(e.before) && obj(e.after)) {
    if (e.target_id === "legal") return Object.entries({ privacy: "Privacy policy", terms: "Terms" }).filter(([k]) => (e.before as Record<string, unknown>)[k] !== (e.after as Record<string, unknown>)[k]).map(([, n]) => `New text: ${n}`).join(", ");
    if (e.target_id === "brand") {
      const a = e.before as Settings["brand"], b = e.after as Settings["brand"];
      return [a.name !== b.name && `Name ${a.name} to ${b.name}`, (a.path !== b.path || a.view !== b.view) && "New symbol", b.word_path && a.word_path !== b.word_path ? "New drawing of the name" : a.word_path && !b.word_path && "The name as plain text"].filter(Boolean).join(", ");
    }
    const out: string[] = [];
    const walk = (a: Record<string, unknown>, b: Record<string, unknown>, at: string) => {
      for (const k of Object.keys(b)) {
        const key = `${at}.${k}`;
        if (obj(a[k]) && obj(b[k])) walk(a[k], b[k], key);
        else if (JSON.stringify(a[k]) !== JSON.stringify(b[k])) out.push(`${SWITCH[k] ?? BY_KEY[key]?.name ?? k} ${say(key, a[k])} to ${say(key, b[k])}`);
      }
    };
    walk(e.before, e.after, e.target_id);
    return out.join(", ");
  }
  if (e.action === "user.access") return e.after ? "Given" : "Taken away";
  if (e.action === "staff.grant") return ROLE_NAME[e.after as Role] ?? "";
  return "";
}
const SWITCH: Record<string, string> = { premium_gate: "Lock", publishing_paused: "Pause posting", picture_check: "Check pictures", usage_paused: "Pause usage counts", community: "Community", ai: "AI button" };
const say = (key: string, v: unknown) => (Array.isArray(v) ? `${v.length} names` : value(key, v as Value).toLowerCase() || "nothing");

function save(rows: AuditEntry[]) {
  const text = (v: unknown) => (v === null || v === undefined ? "" : typeof v === "object" ? JSON.stringify(v) : String(v));
  // Quoted, and text that starts like a formula is kept as text.
  const cell = (v: unknown) => { const t = text(v); return `"${(/^[=+\-@\t\r]/.test(t) ? `'${t}` : t).replaceAll('"', '""')}"`; };
  const cols = ["at", "actor", "role", "action", "target_kind", "target_id", "reason", "before", "after"] as const;
  const url = URL.createObjectURL(new Blob([[cols.join(","), ...rows.map((r) => cols.map((c) => cell(r[c])).join(","))].join("\n")], { type: "text/csv" }));
  Object.assign(document.createElement("a"), { href: url, download: `${app().replace(/[^A-Za-z0-9]+/g, "-")}-record-${new Date().toISOString().slice(0, 10)}.csv` }).click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}
