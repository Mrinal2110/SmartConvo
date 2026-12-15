import { IconDownload } from "@tabler/icons-react";
import { useInfiniteQuery } from "@tanstack/react-query";
import { useState } from "react";
import { Card, Empty, ErrorBox, Loading, PageHeader } from "../components/ui";
import { get, qs } from "../lib/api";
import { ACTIONS, actionLabel, when } from "../lib/format";
import type { AuditEntry, Page, Role } from "../lib/types";

const show = (v: unknown) => (v === null || v === undefined ? "" : typeof v === "object" ? JSON.stringify(v) : String(v));

function csv(rows: AuditEntry[]): string {
  const head = ["at", "actor", "role", "action", "target_kind", "target_id", "reason", "before", "after", "via"];
  const esc = (s: string) => `"${s.replaceAll('"', '""')}"`;
  return [head.join(","), ...rows.map((r) => head.map((k) => esc(show((r as Record<string, unknown>)[k]))).join(","))].join("\n");
}

export function Audit({ role }: { role: Role }) {
  const [action, setAction] = useState("");
  const q = useInfiniteQuery({
    queryKey: ["audit", action],
    queryFn: ({ pageParam }) => get<Page<AuditEntry>>(`/audit${qs({ action, cursor: pageParam })}`),
    initialPageParam: "" as string,
    getNextPageParam: (p) => p.next ?? undefined,
  });
  const items = q.data?.pages.flatMap((p) => p.items) ?? [];
  const download = () => {
    const url = URL.createObjectURL(new Blob([csv(items)], { type: "text/csv" }));
    const a = Object.assign(document.createElement("a"), { href: url, download: `dore-audit-${new Date().toISOString().slice(0, 10)}.csv` });
    a.click();
    URL.revokeObjectURL(url);
  };
  return (
    <>
      <PageHeader title="Audit log" sub={role === "admin" ? "Every staff action, newest first. Kept for a year." : "Your own actions, newest first."}>
        <select aria-label="Action" className="select select-sm w-52" value={action} onChange={(e) => setAction(e.target.value)}>
          <option value="">All actions</option>
          {ACTIONS.map((a) => <option key={a} value={a}>{actionLabel(a)}</option>)}
        </select>
        <button className="btn btn-ghost btn-sm" onClick={download} disabled={!items.length}>
          <IconDownload size={16} stroke={1.5} /> CSV
        </button>
      </PageHeader>
      {q.isLoading && <Loading />}
      {q.error && <ErrorBox error={q.error} />}
      {q.data && !items.length && <Card><Empty>No entries.</Empty></Card>}
      {!!items.length && (
        <Card className="p-0 overflow-x-auto">
          <table className="table">
            <thead><tr><th>When</th><th>Who</th><th>Action</th><th>Item</th><th>Reason</th><th>Change</th></tr></thead>
            <tbody>{items.map((e) => (
              <tr key={e.id}>
                <td className="muted whitespace-nowrap" title={e.at}>{when(e.at)}</td>
                <td className="whitespace-nowrap"><span className="font-mono text-xs">{e.actor}</span> <span className="muted text-xs">{e.role}</span></td>
                <td className="whitespace-nowrap">{actionLabel(e.action)}{e.via !== "console" && <span className="muted text-xs"> · {e.via}</span>}</td>
                <td className="whitespace-nowrap"><span className="muted text-xs">{e.target_kind}</span> <span className="font-mono text-xs">{e.target_id?.slice(0, 12)}</span></td>
                <td className="max-w-[16rem] truncate" title={e.reason}>{e.reason}</td>
                <td className="text-xs muted max-w-[14rem] truncate">{e.before !== null || e.after !== null ? `${show(e.before) || "–"} → ${show(e.after) || "–"}` : ""}</td>
              </tr>
            ))}</tbody>
          </table>
        </Card>
      )}
      {q.hasNextPage && <div className="flex justify-center mt-4"><button className="btn btn-sm" onClick={() => q.fetchNextPage()}>Load more</button></div>}
    </>
  );
}
