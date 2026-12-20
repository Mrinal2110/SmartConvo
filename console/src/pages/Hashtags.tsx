import { IconPin, IconPinnedOff, IconEye, IconEyeOff } from "@tabler/icons-react";
import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Ranked } from "../components/Ranked";
import { Badge, Card, Empty, ErrorBox, Loading, PageHeader, Segmented } from "../components/ui";
import { get, put, qs } from "../lib/api";
import { num, when } from "../lib/format";

type Kind = "all" | "school" | "books" | "society" | "coaching" | "other";
type Show = "all" | "pinned" | "hidden";
type Tag = { id: string; tag: string; uses: number; kind: Exclude<Kind, "all">; kinds: Record<string, number>; pinned: boolean; hidden: boolean; last_used: string | null };

const KIND_LABEL: Record<Kind, string> = { all: "All", school: "Schools", books: "Books", society: "Societies", coaching: "Coaching", other: "Other" };
/** How the phone writes a hashtag: "central limit theorem" -> #CentralLimitTheorem. */
export const hashtag = (t: string) => "#" + t.split(" ").map((w) => w.charAt(0).toUpperCase() + w.slice(1)).join("");

/**
 * Hashtags: every hashtag dore picked from uploads, with how many live uploads carry it. Pin puts one at the top
 * of the phone's # list; Hide keeps it off phones and out of new uploads' picks. Counts drop when an upload is
 * withdrawn or taken down.
 */
export function Hashtags({ toast }: { toast: (s: string) => void }) {
  const [kind, setKind] = useState<Kind>("all");
  const [show, setShow] = useState<Show>("all");
  const [q, setQ] = useState("");
  const qc = useQueryClient();
  const list = useQuery({
    queryKey: ["hashtags", kind, show, q],
    queryFn: () => get<{ items: Tag[]; total: number; editable: boolean }>(`/hashtags${qs({ kind, show, q })}`),
  });
  const m = useMutation({
    mutationFn: (v: { id: string; pinned?: boolean; hidden?: boolean }) => put<{ ok: boolean }>(`/hashtags/${encodeURIComponent(v.id)}`, { pinned: v.pinned, hidden: v.hidden }),
    onSuccess: (_r, v) => {
      toast(v.pinned !== undefined ? (v.pinned ? "Pinned" : "Unpinned") : v.hidden ? "Hidden from phones" : "Shown again");
      qc.invalidateQueries({ queryKey: ["hashtags"] });
    },
  });
  const items = list.data?.items ?? [];
  const editable = list.data?.editable ?? false;
  return (
    <>
      <PageHeader title="Hashtags" sub="Picked by dore from every upload: more for bigger files. The most used ones fill the phone's # list, grouped by the kind of community that uses them.">
        <input aria-label="Find a hashtag" className="input input-sm w-48" placeholder="Find a hashtag" value={q} onChange={(e) => setQ(e.target.value)} />
      </PageHeader>
      <div className="flex flex-wrap gap-3 mb-4">
        <Segmented label="Kind" value={kind} onChange={setKind} options={(Object.keys(KIND_LABEL) as Kind[]).map((k) => ({ value: k, label: KIND_LABEL[k] }))} />
        <Segmented label="Show" value={show} onChange={setShow} options={[{ value: "all", label: "All" }, { value: "pinned", label: "Pinned" }, { value: "hidden", label: "Hidden" }]} />
      </div>
      {list.isLoading && <Loading />}
      {list.error && <ErrorBox error={list.error} />}
      {m.error && <ErrorBox error={m.error} />}
      {list.data && !items.length && <Card><Empty>No hashtags yet. They appear as soon as something is uploaded.</Empty></Card>}
      {!!items.length && (
        <div className="grid lg:grid-cols-[2fr_1fr] gap-3 mb-3">
          <Card title="Most used">
            <Ranked valueLabel="Uploads" rows={items.filter((t) => !t.hidden).slice(0, 8).map((t) => ({
              key: t.id, label: hashtag(t.tag), value: t.uses, display: num(t.uses), note: KIND_LABEL[t.kind],
            }))} />
          </Card>
          <Card title="Uploads by kind of community">
            <Ranked valueLabel="Uploads" rows={byKind(items).map(([k, n]) => ({ key: k, label: KIND_LABEL[k as Kind] ?? k, value: n, display: num(n) }))} />
            <p className="text-xs muted mt-2">Hashtag uses added up over the {items.length} shown. Admin only, never shown in the app.</p>
          </Card>
        </div>
      )}
      {!!items.length && (
        <Card className="p-0 overflow-x-auto">
          <table className="table">
            <thead><tr><th>Hashtag</th><th>Kind</th><th className="text-right">Uploads</th><th>Last used</th><th></th></tr></thead>
            <tbody>{items.map((t) => (
              <tr key={t.id} className={t.hidden ? "opacity-60" : ""}>
                <td className="font-medium whitespace-nowrap">
                  <span className={t.hidden ? "line-through" : ""}>{hashtag(t.tag)}</span>
                  {t.pinned && <span className="ml-2"><Badge tone="gold">Pinned</Badge></span>}
                  {t.hidden && <span className="ml-2"><Badge tone="danger">Hidden</Badge></span>}
                </td>
                <td className="whitespace-nowrap" title={Object.entries(t.kinds).map(([k, n]) => `${KIND_LABEL[k as Kind] ?? k}: ${n}`).join(", ")}>{KIND_LABEL[t.kind]}</td>
                <td className="text-right tabular-nums">{t.uses}</td>
                <td className="muted whitespace-nowrap">{t.last_used ? when(t.last_used) : "–"}</td>
                <td className="whitespace-nowrap text-right">
                  {editable && <>
                    <button className="btn btn-ghost btn-xs" disabled={m.isPending} onClick={() => m.mutate({ id: t.id, pinned: !t.pinned })}>
                      {t.pinned ? <IconPinnedOff size={14} stroke={1.5} /> : <IconPin size={14} stroke={1.5} />} {t.pinned ? "Unpin" : "Pin"}
                    </button>
                    <button className="btn btn-ghost btn-xs" disabled={m.isPending} onClick={() => m.mutate({ id: t.id, hidden: !t.hidden })}>
                      {t.hidden ? <IconEye size={14} stroke={1.5} /> : <IconEyeOff size={14} stroke={1.5} />} {t.hidden ? "Show" : "Hide"}
                    </button>
                  </>}
                </td>
              </tr>
            ))}</tbody>
          </table>
          {list.data && list.data.total > items.length && <p className="muted text-xs p-3">Showing the {items.length} most used of {list.data.total}. Search to find the rest.</p>}
        </Card>
      )}
    </>
  );
}

/** Uses per kind of community, most first, summed over the hashtags listed. */
function byKind(items: Tag[]): [string, number][] {
  const out: Record<string, number> = {};
  for (const t of items) for (const [k, n] of Object.entries(t.kinds)) out[k] = (out[k] ?? 0) + n;
  return Object.entries(out).sort((a, b) => b[1] - a[1]);
}
