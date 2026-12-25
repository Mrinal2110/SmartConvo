import { BadgeCheck, X } from "lucide-react";
import {
  createContext, type FormEvent, type ReactNode, use, useCallback, useContext, useEffect, useMemo, useRef, useState,
} from "react";
import { createPortal } from "react-dom";

/** The tabs of the menu place this page is in. They sit under the page's heading. */
export const TabsContext = createContext<ReactNode>(null);

export function Head({ title, sub, children }: { title: ReactNode; sub: ReactNode; children?: ReactNode }) {
  return (
    <>
    <header className="head">
      <div><h1>{title}</h1><p className="sub">{sub}</p></div>
      {children && <div className="tools">{children}</div>}
    </header>
    {use(TabsContext)}
    </>
  );
}

export function Seg<T extends string | number>({ value, options, onChange, label }: {
  value: T; options: readonly (readonly [T, string])[]; onChange: (v: T) => void; label: string;
}) {
  return (
    <div className="seg" role="group" aria-label={label}>
      {options.map(([v, n]) => <button type="button" key={String(v)} aria-pressed={v === value} onClick={() => onChange(v)}>{n}</button>)}
    </div>
  );
}

export function Switch({ on, label, disabled, onChange }: { on: boolean; label: string; disabled?: boolean; onChange: (on: boolean) => void }) {
  return <input type="checkbox" role="switch" className="sw" aria-label={label} checked={on} disabled={disabled} onChange={(e) => onChange(e.target.checked)} />;
}

export function Find({ value, label, onChange }: { value: string; label: string; onChange: (v: string) => void }) {
  return <input className="f" type="search" aria-label={label} placeholder={label} value={value} style={{ width: 220 }} onChange={(e) => onChange(e.target.value)} />;
}

export const Empty = ({ children }: { children: ReactNode }) => <p className="empty">{children}</p>;
export const Wait = ({ children = "Loading" }: { children?: ReactNode }) => <p className="wait" role="status">{children}</p>;

export function Problem({ error, retry }: { error: unknown; retry?: () => void }) {
  return (
    <div className="err" role="alert">
      <span>{error instanceof Error ? error.message : "That didn’t work."}</span>
      {retry && <button className="link" onClick={retry}>Try again</button>}
    </div>
  );
}

/** What a query shows before it has something to list. */
export function Loaded({ q, children }: { q: { isLoading: boolean; error: unknown; refetch: () => unknown }; children: ReactNode }) {
  if (q.isLoading) return <Wait />;
  if (q.error) return <Problem error={q.error} retry={() => q.refetch()} />;
  return <>{children}</>;
}

/** Something that turns pages: "11 to 20 of 34", Previous, Next. */
export function Pager({ page, size, shown, total, more, busy, onPage }: { page: number; size: number; shown: number; total?: number | null; more: boolean; busy?: boolean; onPage: (p: number) => void }) {
  if (!page && !more) return null;
  return (
    <div className="pg"><span className="meta num">{page * size + 1} to {page * size + shown}{total !== null && total !== undefined && ` of ${total.toLocaleString("en-US")}`}</span>
      <button className="b" disabled={!page} onClick={() => onPage(page - 1)}>Previous</button><button className="b" disabled={!more || busy} onClick={() => onPage(page + 1)}>Next</button></div>
  );
}

/** Pages of ten out of a list that comes in bigger pieces. */
export function usePages<T>(list: { hasNextPage: boolean; fetchNextPage: () => Promise<unknown> }, items: T[], size = 10) {
  const [at, setAt] = useState(0);
  const page = Math.min(at, Math.max(0, Math.ceil(items.length / size) - 1));
  const setPage = async (p: number) => {
    if (items.length < (p + 1) * size && list.hasNextPage) await list.fetchNextPage();
    setAt(p);
  };
  return { page, rows: items.slice(page * size, page * size + size), more: items.length > (page + 1) * size || list.hasNextPage, setPage: (p: number) => void setPage(p) };
}

/** How full something is. Yellow once it needs a thought. */
export const Meter = ({ full }: { full: number }) => <span className={`m ${full >= 70 ? "hot" : ""}`}>{full > 0 && <i style={{ width: `${Math.min(100, full)}%` }} />}</span>;

export const Tick = () => <BadgeCheck className="i tick" aria-label="Has the tick" />;

export function KV({ rows }: { rows: (readonly [string, ReactNode] | false | null | undefined)[] }) {
  return <dl className="kv">{rows.filter((r) => !!r).map(([k, v]) => <Pair key={k} k={k} v={v} />)}</dl>;
}
const Pair = ({ k, v }: { k: string; v: ReactNode }) => <><dt>{k}</dt><dd>{v}</dd></>;

/** A value that settles before it is used, so typing doesn't ask the server on every letter. */
export function useSettled<T>(value: T, ms = 250): T {
  const [v, setV] = useState(value);
  useEffect(() => {
    const t = setTimeout(() => setV(value), ms);
    return () => clearTimeout(t);
  }, [value, ms]);
  return v;
}

export function Drawer({ title, sub, onClose, children }: { title: ReactNode; sub?: ReactNode; onClose: () => void; children: ReactNode }) {
  const ref = useRef<HTMLDialogElement>(null);
  const desk = useContext(DeskContext);
  const setHost = desk?.setHost;
  useEffect(() => {
    const d = ref.current!;
    if (!d.open) d.showModal();
    setHost?.(d); // the toast has to sit inside the dialog, or it can't be tapped
    return () => setHost?.(null);
  }, [setHost]);
  return (
    <dialog id="draw" ref={ref} aria-label="Details" onCancel={(e) => { e.preventDefault(); onClose(); }}
      onClick={(e) => e.target === ref.current && onClose()}>
      <div className="in">
        <div className="hd">
          <div><h2>{title}</h2>{sub && <span className="meta">{sub}</span>}</div>
          <button className="x" aria-label="Close" onClick={onClose}><X className="i" /></button>
        </div>
        {children}
      </div>
    </dialog>
  );
}

// ---------------------------------------------------------------- asking, and saying what happened

export type Answer = { choice: string; note: string; fields: FormData };
export type Question = {
  title: string; body?: ReactNode; yes: string; stop?: boolean;
  choices?: readonly (readonly [string, string])[];
  /** Label of the note field. Leave out for no note. */
  note?: string; noteNeeded?: boolean;
  /** The person must type this exactly. */
  type?: string;
  extra?: ReactNode;
  /** The dialog stays open, with the problem in it, until this finishes. */
  run: (a: Answer) => Promise<unknown>;
};
type Desk = {
  ask: (q: Question) => void;
  /** A line at the bottom, with Undo when the step can be taken back. */
  say: (text: string, undo?: () => Promise<unknown>) => void;
  /** Run one step: say what happened, offer Undo, or say why it failed. */
  act: (run: () => Promise<unknown>, done: string, undo?: () => Promise<unknown>) => Promise<boolean>;
  setHost: (d: HTMLDialogElement | null) => void;
};
const DeskContext = createContext<Desk | null>(null);
export function useDesk(): Desk {
  const d = useContext(DeskContext);
  if (!d) throw new Error("useDesk outside DeskProvider");
  return d;
}
const message = (e: unknown) => (e instanceof Error ? e.message : "That didn’t work.");

export function DeskProvider({ children, refresh }: { children: ReactNode; refresh: () => void }) {
  const [q, setQ] = useState<Question | null>(null);
  const [toast, setToast] = useState<{ text: string; undo?: () => Promise<unknown> } | null>(null);
  const [host, setHost] = useState<HTMLDialogElement | null>(null);
  const say = useCallback<Desk["say"]>((text, undo) => setToast({ text, undo }), []);
  const act = useCallback<Desk["act"]>(async (run, done, undo) => {
    setToast(null); // an older step's Undo must not be there to tap while this one saves
    try {
      await run();
      setToast({ text: done, undo });
      return true;
    } catch (e) {
      setToast({ text: message(e) });
      return false;
    } finally {
      refresh();
    }
  }, [refresh]);
  useEffect(() => {
    if (!toast) return;
    const t = setTimeout(() => setToast(null), toast.undo ? 9000 : 5000);
    return () => clearTimeout(t);
  }, [toast]);
  const desk = useMemo<Desk>(() => ({ ask: setQ, say, act, setHost }), [say, act]);
  const line = (
    <div id="toast" role="status">
      {toast && (
        <div>
          <span>{toast.text}</span>
          {toast.undo ? <button onClick={() => { const u = toast.undo!; setToast(null); void act(u, "Undone"); }}>Undo</button> : <span />}
        </div>
      )}
    </div>
  );
  return (
    <DeskContext value={desk}>
      {children}
      {q && <Ask q={q} close={() => setQ(null)} refresh={refresh} />}
      {createPortal(line, host ?? document.body)}
    </DeskContext>
  );
}

function Ask({ q, close, refresh }: { q: Question; close: () => void; refresh: () => void }) {
  const ref = useRef<HTMLDialogElement>(null);
  const [typed, setTyped] = useState("");
  const [busy, setBusy] = useState(false);
  const [err, setErr] = useState<unknown>(null);
  useEffect(() => { if (!ref.current!.open) ref.current!.showModal(); }, []);
  const submit = async (e: FormEvent<HTMLFormElement>) => {
    e.preventDefault();
    const fields = new FormData(e.currentTarget);
    setBusy(true);
    setErr(null);
    try {
      await q.run({ choice: String(fields.get("choice") ?? ""), note: String(fields.get("note") ?? "").trim(), fields });
      close();
    } catch (x) {
      setErr(x);
    } finally {
      setBusy(false);
      refresh();
    }
  };
  return (
    <dialog id="ask" ref={ref} aria-label={q.title} onCancel={(e) => { e.preventDefault(); if (!busy) close(); }}>
      <form onSubmit={submit}>
        <h2>{q.title}</h2>
        {q.body && <p className="sub">{q.body}</p>}
        {q.choices && (
          <label className="lb">Why
            <select className="f" name="choice">{q.choices.map(([v, n]) => <option key={v} value={v}>{n}</option>)}</select>
          </label>
        )}
        {q.extra}
        {q.type && <label className="lb">Type {q.type} to confirm<input className="f" autoComplete="off" value={typed} onChange={(e) => setTyped(e.target.value)} /></label>}
        {q.note && <label className="lb">{q.note}<input className="f" name="note" maxLength={280} autoComplete="off" required={q.noteNeeded} /></label>}
        {!!err && <Problem error={err} />}
        <div className="acts">
          <button type="button" className="b q" disabled={busy} onClick={close}>Cancel</button>
          <button className={`b ${q.stop ? "kstop" : "k"}`} disabled={busy || (!!q.type && typed.trim() !== q.type)}>{busy ? "Working" : q.yes}</button>
        </div>
      </form>
    </dialog>
  );
}
