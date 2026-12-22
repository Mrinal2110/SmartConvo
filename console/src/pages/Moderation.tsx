import { IconFlag, IconRosetteDiscountCheck } from "@tabler/icons-react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Preview } from "../components/Preview";
import { Ranked } from "../components/Ranked";
import { Badge, Card, Drawer, Empty, ErrorBox, Loading, PageHeader, ReasonDialog, Stat, statusTone } from "../components/ui";
import { get, post } from "../lib/api";
import { when } from "../lib/format";
import type { ReportItem } from "../lib/types";

export const REASONS = [
  { value: "copyright", label: "Copyright" }, { value: "impersonation", label: "Impersonation" },
  { value: "spam", label: "Spam" }, { value: "abuse", label: "Abuse or hate" }, { value: "privacy", label: "Private information" },
  { value: "other", label: "Something else" },
];
const REASON_LABEL: Record<string, string> = Object.fromEntries(REASONS.map((r) => [r.value, r.label]));

export type Action = "remove" | "restore" | "dismiss" | "verify" | "unverify";

export function useModerate(onDone: (msg: string) => void) {
  const qc = useQueryClient();
  return useMutation({
    mutationFn: (v: { target: string; id: string; action: Action; reason_code: string; note: string; strike?: boolean }) =>
      post<{ status: string; reports_closed: number }>("/moderation", v),
    onSuccess: (r, v) => {
      qc.invalidateQueries({ queryKey: ["reports"] });
      qc.invalidateQueries({ queryKey: ["library"] });
      qc.invalidateQueries({ queryKey: ["audit"] });
      const what = { remove: "Removed", restore: "Restored", dismiss: "Reports dismissed", verify: "Verified", unverify: "Badge removed" }[v.action];
      onDone(`${what}. ${r.reports_closed ? `${r.reports_closed} report${r.reports_closed > 1 ? "s" : ""} closed.` : ""}`);
    },
  });
}

export function Moderation({ toast }: { toast: (m: string) => void }) {
  const q = useQuery({ queryKey: ["reports"], queryFn: () => get<{ items: ReportItem[] }>("/reports"), refetchInterval: 60_000 });
  const [open, setOpen] = useState<ReportItem | null>(null);
  const items = q.data?.items ?? [];
  return (
    <>
      <PageHeader title="Moderation" sub="Open reports, oldest first. Reporters are never shown." />
      {q.isLoading && <Loading />}
      {q.error && <ErrorBox error={q.error} />}
      {q.data && !items.length && <Card><Empty>No open reports. Nice.</Empty></Card>}
      {!!items.length && <QueueSummary items={items} />}
      {!!items.length && (
        <Card className="p-0 overflow-hidden">
          <ul className="divide-y divide-hairline">
            {items.map((r) => (
              <li key={r.id}>
                <button className="w-full text-left px-5 py-4 hover:bg-base-200 transition-colors flex gap-4 items-start"
                  style={{ transitionDuration: "var(--dore-hover)" }} onClick={() => setOpen(r)}>
                  <IconFlag size={18} stroke={1.5} className="mt-0.5 muted shrink-0" />
                  <div className="flex-1 min-w-0">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="font-medium truncate">{r.title ?? "(no title)"}</span>
                      {r.verified && <IconRosetteDiscountCheck size={16} stroke={1.5} className="text-accent" aria-label="Verified" />}
                      {r.auto_hidden && <Badge tone="warn">Auto-hidden</Badge>}
                    </div>
                    <div className="text-xs muted mt-1">
                      {r.target === "photo" ? "Profile photo" : r.target === "community" ? "Community" : `Publication in ${r.community ?? "a community"}`} · first reported {when(r.first_at)}
                    </div>
                    <div className="flex flex-wrap gap-1 mt-2">
                      {Object.entries(r.reasons).map(([k, n]) => <Badge key={k}>{REASON_LABEL[k] ?? k} · {n}</Badge>)}
                    </div>
                  </div>
                  <div className="text-right shrink-0">
                    <div className="text-[20px] font-medium tabular-nums">{r.count}</div>
                    <div className="text-xs muted">{r.count === 1 ? "report" : "reports"}</div>
                  </div>
                </button>
              </li>
            ))}
          </ul>
        </Card>
      )}
      {open && <ReportDrawer item={open} onClose={() => setOpen(null)} toast={toast} />}
    </>
  );
}

function ReportDrawer({ item, onClose, toast }: { item: ReportItem; onClose: () => void; toast: (m: string) => void }) {
  const [preview, setPreview] = useState(false);
  const [ask, setAsk] = useState<null | "remove" | "dismiss">(null);
  const m = useModerate((msg) => { toast(msg); onClose(); });
  return (
    <Drawer open onClose={onClose} title={item.title ?? "Reported item"} footer={
      <>
        {m.error && <span className="text-error text-sm mr-auto self-center">{(m.error as Error).message}</span>}
        <button className="btn btn-ghost btn-sm" onClick={() => setAsk("dismiss")}>Dismiss reports</button>
        <button className="btn btn-error btn-sm" onClick={() => setAsk("remove")}>Remove</button>
      </>
    }>
      <dl className="grid grid-cols-[8rem_1fr] gap-y-2 text-sm">
        <dt className="muted">Type</dt><dd>{item.target === "photo" ? "Profile photo" : item.target === "community" ? "Community" : "Publication"}</dd>
        {item.target === "publication" && <><dt className="muted">Community</dt><dd>{item.community ?? "–"}</dd></>}
        <dt className="muted">Status</dt><dd><Badge tone={statusTone(item.status)}>{item.status ?? "–"}</Badge></dd>
        <dt className="muted">Reports</dt><dd>{item.count}, first {when(item.first_at)}, latest {when(item.last_at)}</dd>
        <dt className="muted">Owner</dt><dd className="font-mono text-xs self-center">{item.owner ?? "–"} · {item.owner_strikes} strike{item.owner_strikes === 1 ? "" : "s"}</dd>
        {item.target === "publication" && <><dt className="muted">Saving</dt><dd>{item.allow_saving ? "Readers may keep a copy" : "Readers can't keep a copy"}</dd></>}
      </dl>
      <h3 className="eyebrow mt-6 mb-2">What reporters said</h3>
      <div className="flex flex-wrap gap-1 mb-3">
        {Object.entries(item.reasons).map(([k, n]) => <Badge key={k}>{REASON_LABEL[k] ?? k} · {n}</Badge>)}
      </div>
      {item.details.length ? (
        <ul className="space-y-2">{item.details.map((d, i) => <li key={i} className="text-sm bg-base-200 rounded-field px-3 py-2">“{d}”</li>)}</ul>
      ) : <p className="text-sm muted">No notes were added.</p>}
      {item.target === "photo" && (
        <>
          <h3 className="eyebrow mt-6 mb-2">Photo</h3>
          {item.photo_url ? <img src={item.photo_url} alt="The reported profile photo" referrerPolicy="no-referrer" className="max-h-80 rounded-field" />
            : <p className="text-sm muted">There is no photo now.</p>}
        </>
      )}
      {item.target === "publication" && (
        <>
          <h3 className="eyebrow mt-6 mb-2">Content</h3>
          {preview ? <Preview pid={item.id} /> : (
            <button className="btn btn-sm" onClick={() => setPreview(true)}>Preview</button>
          )}
          {!preview && <p className="text-xs muted mt-2">Opening the preview is recorded in the audit log.</p>}
        </>
      )}
      <ReasonDialog open={ask === "remove"} danger title="Remove this item?" confirm="Remove"
        body={item.target === "publication"
          ? "It disappears for everyone now. The file is kept for 30 days so this can be undone, then deleted."
          : item.target === "photo" ? "The photo is deleted now and can't be brought back. Nobody else sees a photo until this person puts up a new one."
          : "The community and its page disappear for everyone now. It can be restored from Library."}
        reasons={REASONS} busy={m.isPending} onCancel={() => setAsk(null)}
        onConfirm={({ reason, note }) => m.mutate({ target: item.target, id: item.id, action: "remove", reason_code: reason, note, strike: true })} />
      <ReasonDialog open={ask === "dismiss"} title="Dismiss these reports?" confirm="Dismiss"
        body={item.auto_hidden ? "The item comes back for everyone and its report count starts again." : "The item stays up and the reports are closed."}
        busy={m.isPending} onCancel={() => setAsk(null)}
        onConfirm={({ note }) => m.mutate({ target: item.target, id: item.id, action: "dismiss", reason_code: "not_upheld", note })} />
    </Drawer>
  );
}

/** What waits in the queue: items, reports, auto-hidden, and the reasons given. */
function QueueSummary({ items }: { items: ReportItem[] }) {
  const reasons: Record<string, number> = {};
  for (const r of items) for (const [k, n] of Object.entries(r.reasons)) reasons[k] = (reasons[k] ?? 0) + n;
  const total = items.reduce((t, r) => t + r.count, 0);
  return (
    <div className="grid lg:grid-cols-[1fr_1fr] gap-3 mb-3">
      <Card>
        <div className="grid grid-cols-3 gap-3">
          <Stat lead label="Items waiting" value={String(items.length)} />
          <Stat lead label="Reports" value={String(total)} />
          <Stat lead label="Auto-hidden" value={String(items.filter((r) => r.auto_hidden).length)} hint="Hidden until you decide" />
        </div>
      </Card>
      <Card title="Reasons given">
        <Ranked valueLabel="Reports" rows={Object.entries(reasons).sort((a, b) => b[1] - a[1]).map(([k, n]) => ({
          key: k, label: REASON_LABEL[k] ?? k, value: n, display: String(n),
        }))} />
      </Card>
    </div>
  );
}
