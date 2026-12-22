import { IconRosetteDiscountCheck } from "@tabler/icons-react";
import { useInfiniteQuery } from "@tanstack/react-query";
import { useState } from "react";
import { Preview } from "../components/Preview";
import { Badge, Card, Drawer, Empty, ErrorBox, Loading, PageHeader, ReasonDialog, Segmented, statusTone } from "../components/ui";
import { get, qs } from "../lib/api";
import { bytes, num, when } from "../lib/format";
import type { Community, Page, Publication } from "../lib/types";
import { REASONS, useModerate } from "./Moderation";

type Tab = "publications" | "communities";

export function Library({ toast }: { toast: (m: string) => void }) {
  const [tab, setTab] = useState<Tab>("publications");
  const [status, setStatus] = useState("");
  const [search, setSearch] = useState("");
  const [origin, setOrigin] = useState<"all" | "real" | "demo">("all");
  const [openPub, setOpenPub] = useState<Publication | null>(null);
  const [openCom, setOpenCom] = useState<Community | null>(null);
  const statuses = tab === "publications"
    ? ["", "ready", "hidden", "removed", "draft", "withdrawn"]
    : ["", "active", "hidden", "removed"];
  const q = useInfiniteQuery({
    queryKey: ["library", tab, status],
    queryFn: ({ pageParam }) => get<Page<Publication | Community>>(`/library/${tab}${qs({ status, cursor: pageParam })}`),
    initialPageParam: "" as string,
    getNextPageParam: (p) => p.next ?? undefined,
  });
  const loaded = q.data?.pages.flatMap((p) => p.items) ?? [];
  // Search and the demo filter work on what is loaded; "Load more" brings in older items.
  const needle = search.trim().toLowerCase();
  const items = loaded.filter((it) => {
    const demo = !!(it as Publication).demo;
    if (origin === "demo" && !demo) return false;
    if (origin === "real" && demo) return false;
    if (!needle) return true;
    const hay = tab === "publications"
      ? [(it as Publication).title, (it as Publication).community_name, (it as Publication).community_handle]
      : [(it as Community).name, (it as Community).handle, (it as Community).description];
    return hay.some((h) => (h ?? "").toLowerCase().includes(needle));
  });
  return (
    <>
      <PageHeader title="Library" sub="Every community and publication, newest first. Metadata only.">
        <Segmented label="Show" value={tab} onChange={(t) => { setTab(t); setStatus(""); }}
          options={[{ value: "publications", label: "Publications" }, { value: "communities", label: "Communities" }]} />
        <input className="input input-sm w-48" type="search" placeholder="Search title, community" aria-label="Search"
          value={search} onChange={(e) => setSearch(e.target.value)} />
        <Segmented label="Origin" value={origin} onChange={setOrigin}
          options={[{ value: "all", label: "All" }, { value: "real", label: "Real" }, { value: "demo", label: "Demo" }]} />
        <button className="btn btn-ghost btn-sm" disabled={!items.length} onClick={() => exportCsv(tab, items)}>Export CSV</button>
        <select aria-label="Status" className="select select-sm w-36" value={status} onChange={(e) => setStatus(e.target.value)}>
          {statuses.map((s) => <option key={s} value={s}>{s ? s[0].toUpperCase() + s.slice(1) : "Any status"}</option>)}
        </select>
      </PageHeader>
      {q.isLoading && <Loading />}
      {q.error && <ErrorBox error={q.error} />}
      {q.data && !items.length && <Card><Empty>{loaded.length ? "Nothing matches. Try Load more or clear the search." : "Nothing here."}</Empty></Card>}
      {!!loaded.length && <p className="text-xs muted mb-2">Showing {items.length} of {loaded.length} loaded.</p>}
      {!!items.length && (
        <Card className="p-0 overflow-x-auto">
          {tab === "publications" ? (
            <table className="table">
              <thead><tr><th>Title</th><th>Community</th><th>Status</th><th className="text-right">Reports</th><th>Saving</th><th>Published</th></tr></thead>
              <tbody>{(items as Publication[]).map((p) => (
                <tr key={p.id} className="hover:bg-base-200 cursor-pointer" onClick={() => setOpenPub(p)} tabIndex={0}
                  onKeyDown={(e) => e.key === "Enter" && setOpenPub(p)}>
                  <td className="max-w-[22rem] truncate font-medium">{p.title}{p.demo && <span className="ml-2"><Badge tone="warn">demo</Badge></span>}</td>
                  <td className="muted">{p.community_name}</td>
                  <td><Badge tone={statusTone(p.status)}>{p.status}</Badge></td>
                  <td className="text-right tabular-nums">{num(p.reports)}</td>
                  <td>{p.allow_saving ? "Allowed" : <span className="muted">Off</span>}</td>
                  <td className="muted whitespace-nowrap">{when(p.published_at ?? p.created_at)}</td>
                </tr>
              ))}</tbody>
            </table>
          ) : (
            <table className="table">
              <thead><tr><th>Name</th><th>Handle</th><th>Status</th><th className="text-right">Followers</th><th className="text-right">Publications</th><th className="text-right">Reports</th><th>Created</th></tr></thead>
              <tbody>{(items as Community[]).map((c) => (
                <tr key={c.id} className="hover:bg-base-200 cursor-pointer" onClick={() => setOpenCom(c)} tabIndex={0}
                  onKeyDown={(e) => e.key === "Enter" && setOpenCom(c)}>
                  <td className="font-medium"><span className="inline-flex items-center gap-1">{c.name}{c.verified && <IconRosetteDiscountCheck size={16} stroke={1.5} className="text-accent" aria-label="Verified" />}{c.demo && <Badge tone="warn">demo</Badge>}</span></td>
                  <td className="muted">@{c.handle}</td>
                  <td><Badge tone={statusTone(c.status)}>{c.status}</Badge></td>
                  <td className="text-right tabular-nums">{num(c.followers)}</td>
                  <td className="text-right tabular-nums">{num(c.publications)}</td>
                  <td className="text-right tabular-nums">{num(c.reports)}</td>
                  <td className="muted whitespace-nowrap">{when(c.created_at)}</td>
                </tr>
              ))}</tbody>
            </table>
          )}
        </Card>
      )}
      {q.hasNextPage && (
        <div className="flex justify-center mt-4">
          <button className="btn btn-sm" onClick={() => q.fetchNextPage()} disabled={q.isFetchingNextPage}>Load more</button>
        </div>
      )}
      {openPub && <PublicationDrawer p={openPub} onClose={() => setOpenPub(null)} toast={toast} />}
      {openCom && <CommunityDrawer c={openCom} onClose={() => setOpenCom(null)} toast={toast} />}
    </>
  );
}

function RemoveRestore({ target, id, status, onDone, toast, purged }: {
  target: "publication" | "community"; id: string; status: string; onDone: () => void; toast: (m: string) => void; purged?: boolean;
}) {
  const [ask, setAsk] = useState<null | "remove" | "restore">(null);
  const m = useModerate((msg) => { toast(msg); onDone(); });
  return (
    <>
      {m.error && <span className="text-error text-sm mr-auto self-center">{(m.error as Error).message}</span>}
      {status === "removed"
        ? <button className="btn btn-sm" disabled={purged} onClick={() => setAsk("restore")}>Restore</button>
        : <button className="btn btn-error btn-sm" onClick={() => setAsk("remove")}>Remove</button>}
      <ReasonDialog open={ask === "remove"} danger title="Remove this?" confirm="Remove" reasons={REASONS} busy={m.isPending}
        body="It disappears for everyone now and can be restored for 30 days." onCancel={() => setAsk(null)}
        onConfirm={({ reason, note }) => m.mutate({ target, id, action: "remove", reason_code: reason, note })} />
      <ReasonDialog open={ask === "restore"} title="Restore this?" confirm="Restore" needNote busy={m.isPending}
        body="It comes back for everyone, with its report count reset." onCancel={() => setAsk(null)}
        onConfirm={({ note }) => m.mutate({ target, id, action: "restore", reason_code: "other", note })} />
    </>
  );
}

function PublicationDrawer({ p, onClose, toast }: { p: Publication; onClose: () => void; toast: (m: string) => void }) {
  const [preview, setPreview] = useState(false);
  return (
    <Drawer open onClose={onClose} title={p.title}
      footer={<RemoveRestore target="publication" id={p.id} status={p.status} purged={!!p.purged_at} onDone={onClose} toast={toast} />}>
      <dl className="grid grid-cols-[8rem_1fr] gap-y-2 text-sm">
        <dt className="muted">Community</dt><dd>{p.community_name} <span className="muted">@{p.community_handle}</span></dd>
        <dt className="muted">Status</dt><dd><Badge tone={statusTone(p.status)}>{p.status}</Badge></dd>
        <dt className="muted">Type</dt><dd>{p.kind === "text" ? "Text update" : `${p.mime} · ${bytes(p.size)}`}</dd>
        <dt className="muted">Saving</dt><dd>{p.allow_saving ? "Readers may keep a copy" : "Readers can't keep a copy"}</dd>
        <dt className="muted">Reports</dt><dd>{num(p.reports)}</dd>
        <dt className="muted">Published</dt><dd>{when(p.published_at)}</dd>
        <dt className="muted">Author</dt><dd className="font-mono text-xs self-center">{p.author ?? "–"}</dd>
        {p.removed_at && <><dt className="muted">Removed</dt><dd>{when(p.removed_at)} · {p.removed_reason}</dd></>}
        {p.purge_after && <><dt className="muted">File deleted</dt><dd>{when(p.purge_after)} unless restored</dd></>}
        {p.purged_at && <><dt className="muted">File deleted</dt><dd>{when(p.purged_at)}</dd></>}
      </dl>
      {!p.purged_at && p.status !== "draft" && (
        <div className="mt-6">
          <h3 className="eyebrow mb-2">Content</h3>
          {preview ? <Preview pid={p.id} /> : <button className="btn btn-sm" onClick={() => setPreview(true)}>Preview</button>}
          {!preview && <p className="text-xs muted mt-2">Opening the preview is recorded in the audit log.</p>}
        </div>
      )}
    </Drawer>
  );
}

function CommunityDrawer({ c, onClose, toast }: { c: Community; onClose: () => void; toast: (m: string) => void }) {
  const m = useModerate((msg) => { toast(msg); onClose(); });
  return (
    <Drawer open onClose={onClose} title={c.name} footer={
      <>
        <button className="btn btn-ghost btn-sm" disabled={m.isPending}
          onClick={() => m.mutate({ target: "community", id: c.id, action: c.verified ? "unverify" : "verify", reason_code: "other", note: "" })}>
          {c.verified ? "Remove verified badge" : "Verify"}
        </button>
        <RemoveRestore target="community" id={c.id} status={c.status} onDone={onClose} toast={toast} />
      </>
    }>
      <dl className="grid grid-cols-[8rem_1fr] gap-y-2 text-sm">
        <dt className="muted">Handle</dt><dd>@{c.handle}</dd>
        <dt className="muted">Status</dt><dd><Badge tone={statusTone(c.status)}>{c.status}</Badge>{c.verified && <span className="ml-2"><Badge tone="gold">Verified</Badge></span>}</dd>
        <dt className="muted">Followers</dt><dd>{num(c.followers)}</dd>
        <dt className="muted">Publications</dt><dd>{num(c.publications)}</dd>
        <dt className="muted">Reports</dt><dd>{num(c.reports)}</dd>
        <dt className="muted">Owner</dt><dd className="font-mono text-xs self-center">{c.owner ?? "–"} · {c.admins} admin{c.admins === 1 ? "" : "s"}</dd>
        <dt className="muted">Created</dt><dd>{when(c.created_at)}</dd>
        {c.removed_at && <><dt className="muted">Removed</dt><dd>{when(c.removed_at)} · {c.removed_reason}</dd></>}
        {c.check && <>
          <dt className="muted">Their role</dt><dd>{c.check.role || "Not given"}</dd>
          <dt className="muted">Official link</dt><dd className="break-all">{c.check.proof || "Not given"}</dd>
        </>}
      </dl>
      {c.check && !c.verified && <p className="text-xs muted mt-3">Given by the person who made this community. Check the link yourself before you verify.</p>}
      {c.description && <p className="text-sm mt-6 whitespace-pre-wrap">{c.description}</p>}
    </Drawer>
  );
}

/** The rows on screen as a CSV file (opens in Excel or Sheets). */
function exportCsv(tab: Tab, rows: (Publication | Community)[]) {
  const cols = tab === "publications"
    ? ["id", "title", "community_name", "status", "reports", "allow_saving", "published_at", "demo"]
    : ["id", "name", "handle", "status", "followers", "publications", "reports", "created_at", "demo"];
  const cell = (v: unknown) => {
    const t = v === null || v === undefined ? "" : String(v);
    // Quote everything, and stop spreadsheet formulas from text that starts with = + - @.
    return `"${(/^[=+\-@]/.test(t) ? "'" + t : t).replace(/"/g, '""')}"`;
  };
  const csv = [cols.join(","), ...rows.map((r) => cols.map((c) => cell((r as Record<string, unknown>)[c])).join(","))].join("\n");
  const a = document.createElement("a");
  a.href = URL.createObjectURL(new Blob([csv], { type: "text/csv" }));
  a.download = `dore-${tab}-${new Date().toISOString().slice(0, 10)}.csv`;
  a.click();
  URL.revokeObjectURL(a.href);
}
