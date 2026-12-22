import { useInfiniteQuery } from "@tanstack/react-query";
import { useState } from "react";
import { Empty, Head, Loaded, Seg } from "../components/ui";
import { get, qs } from "../lib/api";
import { BY_KEY, show as value, type Value } from "../lib/controls";
import { reasonLabel, REASONS, useRoom } from "../lib/desk";
import { actionLabel, when } from "../lib/format";
import type { AuditEntry, Page } from "../lib/types";

type Which = "" | "app" | "content" | "people" | "staff";

export function Record() {
  const { admin } = useRoom();
  const [group, setGroup] = useState<Which>("");
  const q = useInfiniteQuery({
    queryKey: ["audit", group], queryFn: ({ pageParam }) => get<Page<AuditEntry>>(`/audit${qs({ group, cursor: pageParam })}`),
    initialPageParam: "", getNextPageParam: (p) => p.next ?? undefined,
  });
  const items = q.data?.pages.flatMap((p) => p.items) ?? [];
  return (
    <>
      <Head title="Record" sub={admin ? "Everything staff did, with the reason they gave. It can’t be edited." : "What you did. Admins see everyone’s."}>
        <Seg label="Show" value={group} onChange={setGroup} options={[["", "All"], ["app", "App"], ["content", "Content"], ["people", "People"], ["staff", "Staff"]]} />
        <button className="b" disabled={!items.length} onClick={() => save(items)}>Save as a sheet</button>
      </Head>
      <Loaded q={q}>
        {items.length ? <ul className="reg">{items.map((e) => <Line key={e.id} e={e} />)}</ul> : <Empty>Nothing here yet.</Empty>}
        {q.hasNextPage && <div className="more"><button className="b" disabled={q.isFetchingNextPage} onClick={() => q.fetchNextPage()}>Show older</button></div>}
      </Loaded>
    </>
  );
}

function Line({ e }: { e: AuditEntry }) {
  const detail = [reason(e.reason), changes(e)].filter(Boolean).join(". ");
  const about = String(e.extra?.label ?? "");
  return (
    <li>
      <div className="t"><b>{actionLabel(e.action, e.target_kind)}{about && `: ${about}`}</b>{detail && <span className="sub">{detail}</span>}</div>
      <span className="meta by">{e.actor ?? "dore"}{e.role && e.role !== "system" ? `, ${e.role}` : ""}<b className="dot"> · </b><br /><span style={{ whiteSpace: "nowrap" }} title={new Date(e.at).toLocaleString("en-GB")}>{when(e.at)}</span></span>
    </li>
  );
}

/** The server keeps a removal's reason as "copyright: note". */
export function reason(text: string | null | undefined): string {
  if (!text) return "";
  const [code, ...rest] = text.split(":");
  if (!REASONS.some(([k]) => k === code)) return text === "not_upheld" ? "" : text;
  return [reasonLabel(code!), rest.join(":").trim()].filter(Boolean).join(". ");
}

/** What changed, in the words the panel uses: "Headline size 23 sp to 21 sp". */
export function changes(e: Pick<AuditEntry, "action" | "target_id" | "before" | "after">): string {
  const obj = (v: unknown): v is Record<string, unknown> => !!v && typeof v === "object" && !Array.isArray(v);
  if (obj(e.before) && obj(e.after)) {
    if (e.target_id === "legal") return Object.entries({ privacy: "Privacy policy", terms: "Terms" }).filter(([k]) => (e.before as Record<string, unknown>)[k] !== (e.after as Record<string, unknown>)[k]).map(([, n]) => `New text: ${n}`).join(", ");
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
  if (e.action === "staff.grant") return e.after === "admin" ? "Admin" : "Moderator";
  return "";
}
const SWITCH: Record<string, string> = { premium_gate: "Lock", publishing_paused: "Pause posting", usage_paused: "Pause usage counts" };
const say = (key: string, v: unknown) => (Array.isArray(v) ? `${v.length} names` : value(key, v as Value).toLowerCase() || "nothing");

function save(rows: AuditEntry[]) {
  const text = (v: unknown) => (v === null || v === undefined ? "" : typeof v === "object" ? JSON.stringify(v) : String(v));
  // Quoted, and text that starts like a formula is kept as text.
  const cell = (v: unknown) => { const t = text(v); return `"${(/^[=+\-@\t\r]/.test(t) ? `'${t}` : t).replaceAll('"', '""')}"`; };
  const cols = ["at", "actor", "role", "action", "target_kind", "target_id", "reason", "before", "after"] as const;
  const url = URL.createObjectURL(new Blob([[cols.join(","), ...rows.map((r) => cols.map((c) => cell(r[c])).join(","))].join("\n")], { type: "text/csv" }));
  Object.assign(document.createElement("a"), { href: url, download: `dore-record-${new Date().toISOString().slice(0, 10)}.csv` }).click();
  setTimeout(() => URL.revokeObjectURL(url), 1000);
}
