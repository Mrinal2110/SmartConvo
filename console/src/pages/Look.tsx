// App look: how the apps' Home deck feels, the same for every user (Bru: design knobs are admin-only).
import { useQuery } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { Card, ErrorBox, Loading, PageHeader } from "../components/ui";
import { get } from "../lib/api";
import type { Deck, Settings as S } from "../lib/types";
import { useSave } from "./Settings";

export function Look({ toast }: { toast: (m: string) => void }) {
  const q = useQuery({ queryKey: ["settings"], queryFn: () => get<S>("/settings") });
  return (
    <>
      <PageHeader title="App look" sub="How Home feels in the apps. Every user gets the same. Phones pick up a change the next time the app opens." />
      {q.isLoading && <Loading />}
      {q.error && <ErrorBox error={q.error} />}
      {q.data && <DeckFeel s={q.data} toast={toast} />}
    </>
  );
}

/** A still of Home halfway through a swipe: the top card leaving, the next ones under it. */
function DeckPreview({ d }: { d: Deck }) {
  const t = 0.5;
  const titles = ["Term 2 exam timetable", "Water cut on Sunday", "Market prices this week"];
  return (
    <div className="mx-auto w-[220px] h-[400px] rounded-[28px] border border-base-300 bg-base-200 overflow-hidden relative p-3 pt-9 pb-8" aria-label="Preview of Home">
      <div className="absolute top-0 left-0 right-0 pt-2 pb-1 bg-base-200 text-center font-semibold text-sm z-10">dore.</div>
      {titles.map((title, i) => {
        const top = i === 0;
        const style = top ? {
          transform: `translateY(${-60 * (1 - d.lag_pct / 100)}px) scale(${1 - (d.shrink_pct / 100) * t})`,
          opacity: 1 - (d.fade_pct / 100) * t,
        } : {};
        return (
          <div key={title} className="bg-base-100 border border-base-300 p-3 mb-2 transition-all duration-300"
            style={{ borderRadius: d.corner_dp, ...style }}>
            <div className="text-[10px] muted">Maplewood Public School</div>
            <div className="text-sm font-semibold leading-tight mt-1">{title}</div>
            <div className="text-[11px] muted mt-1">Dates and times for every class, with what to bring.</div>
            <div className="flex gap-1 mt-2"><span className="badge badge-xs">Ask</span><span className="badge badge-xs">Save</span><span className="badge badge-xs">Loved</span></div>
          </div>
        );
      })}
      <div className="absolute bottom-0 left-0 right-0 py-2 bg-base-200 text-center text-[10px] muted z-10">{d.snap ? "Settles on one card" : "Free scroll"} · {d.page_size} per load</div>
    </div>
  );
}

/** Home deck feel (Bru: design knobs are admin-only; every user gets the same screen). Phones pick it up on their next start. */
export function DeckFeel({ s, toast }: { s: S; toast: (m: string) => void }) {
  const save = useSave(toast);
  const [d, setD] = useState(s.deck);
  useEffect(() => setD(s.deck), [s.deck]);
  const dirty = JSON.stringify(d) !== JSON.stringify(s.deck);
  type K = "shrink_pct" | "fade_pct" | "lag_pct" | "snap_ms" | "page_size" | "corner_dp";
  const slider = (key: K, label: string, help: string, unit = "") => (
    <label className="block">
      <span className="text-sm font-medium flex justify-between">{label}<span className="tabular-nums muted">{d[key]}{unit}</span></span>
      <input type="range" className="range range-xs w-full mt-2 block" min={s.bounds[key]?.[0] ?? 0} max={s.bounds[key]?.[1] ?? 100}
        value={d[key]} disabled={!s.editable} aria-label={label} onChange={(e) => setD({ ...d, [key]: Number(e.target.value) })} />
      <span className="text-xs muted block mt-1">{help}</span>
    </label>
  );
  return (
    <Card title="Home deck feel">
      <div className="grid lg:grid-cols-[1fr_240px] gap-6">
      <div>
      <div className="grid md:grid-cols-2 gap-5">
        {slider("shrink_pct", "Shrink as it leaves", "How much the top card shrinks while it scrolls away.", "%")}
        {slider("fade_pct", "Fade as it leaves", "How much the top card fades while it scrolls away.", "%")}
        {slider("lag_pct", "Lag behind the scroll", "How far the leaving card trails the scroll (the calm, layered feel).", "%")}
        {slider("snap_ms", "Settle time", "0 uses the phone's own fling. Otherwise how long a card takes to settle.", " ms")}
        {slider("page_size", "Posts per load", "How many posts Home loads at a time.")}
        {slider("corner_dp", "Card corners", "Corner radius of each card.", " dp")}
      </div>
      <label className="flex items-center gap-3 mt-5">
        <input type="checkbox" className="toggle toggle-sm" checked={d.snap} disabled={!s.editable} onChange={(e) => setD({ ...d, snap: e.target.checked })} />
        <span className="text-sm"><span className="font-medium">Settle on one card</span> <span className="muted">A fling stops on a card instead of free scrolling.</span></span>
      </label>
      <p className="text-xs muted mt-3">Every user gets these. Phones pick up changes the next time the app starts (build 103 and later).</p>
      </div>
      <DeckPreview d={d} />
      </div>
      {save.error && <div className="mt-3"><ErrorBox error={save.error} /></div>}
      {s.editable && (
        <div className="flex justify-end gap-2 mt-4">
          <button className="btn btn-ghost btn-sm" disabled={!dirty} onClick={() => setD(s.deck)}>Undo changes</button>
          <button className="btn btn-primary btn-sm" disabled={!dirty || save.isPending} onClick={() => save.mutate({ deck: d })}>Save</button>
        </div>
      )}
    </Card>
  );
}

