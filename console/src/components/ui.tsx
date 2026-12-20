import { IconAlertTriangle, IconChevronDown, IconX } from "@tabler/icons-react";
import { type ReactNode, useEffect, useRef, useState } from "react";
import { change } from "../lib/format";

export function PageHeader({ title, sub, children }: { title: string; sub?: ReactNode; children?: ReactNode }) {
  return (
    <header className="flex flex-wrap items-end justify-between gap-3 mb-4">
      <div>
        <h1 className="title-serif">{title}</h1>
        {sub && <p className="muted text-sm mt-1">{sub}</p>}
      </div>
      {children && <div className="flex flex-wrap items-center gap-2">{children}</div>}
    </header>
  );
}

export function Card({ title, children, className = "", action }: {
  title?: string; children: ReactNode; className?: string; action?: ReactNode;
}) {
  return (
    <section className={`rounded-box bg-base-100 border hairline p-4 min-w-0 ${className}`}>
      {title && (
        <div className="flex items-center justify-between gap-2 mb-3">
          <h2 className="eyebrow">{title}</h2>
          {action}
        </div>
      )}
      {children}
    </section>
  );
}

export function Stat({ label, value, cur, prev, hint, lead = false, children }: {
  label: string; value: string; cur?: number | null; prev?: number | null; hint?: string; lead?: boolean; children?: ReactNode;
}) {
  const c = cur !== undefined && prev !== undefined ? change(cur, prev) : null;
  return (
    <div className="min-w-0">
      <div className="text-xs muted truncate">{label}</div>
      <div className={`mt-1 ${lead ? "text-[28px] leading-8" : "text-[24px] leading-7"} font-semibold tracking-tight tabular-nums`}>
        {value}
      </div>
      <div className="text-xs muted mt-1 min-h-4 truncate">
        {c ? (
          <span>
            <span className={`font-semibold ${c.dir === "up" ? "text-success" : c.dir === "down" ? "text-error" : ""}`}>
              {c.dir === "up" ? "▲ " : c.dir === "down" ? "▼ " : ""}{c.text.replace(/^[+-]/, "")}
            </span> vs previous period
          </span>
        ) : hint}
      </div>
      {children && <div className="mt-2">{children}</div>}
    </div>
  );
}

/** Rarely needed detail, closed until asked for. */
export function More({ title, sub, children, open = false }: { title: string; sub?: string; children: ReactNode; open?: boolean }) {
  return (
    <details className="more rounded-box bg-base-100 border hairline" open={open}>
      <summary className="flex items-center gap-3 px-4 py-3 cursor-pointer select-none">
        <span className="font-semibold text-[13px]">{title}</span>
        {sub && <span className="muted text-xs truncate">{sub}</span>}
        <IconChevronDown size={16} stroke={1.75} className="chev ml-auto muted transition-transform" />
      </summary>
      <div className="px-3 pb-3">{children}</div>
    </details>
  );
}

export function Loading({ label = "Loading" }: { label?: string }) {
  return (
    <div className="flex items-center gap-3 muted text-sm py-10 justify-center" role="status">
      <span className="loading loading-spinner loading-sm" /> {label}
    </div>
  );
}

export function ErrorBox({ error }: { error: unknown }) {
  const msg = error instanceof Error ? error.message : "Something went wrong";
  return (
    <div role="alert" className="alert bg-base-200 border hairline text-sm">
      <IconAlertTriangle size={18} stroke={1.5} className="text-error" />
      <span>{msg}</span>
    </div>
  );
}

export function Empty({ children }: { children: ReactNode }) {
  return <div className="muted text-sm py-10 text-center">{children}</div>;
}

export function Badge({ children, tone = "plain" }: { children: ReactNode; tone?: "plain" | "danger" | "ok" | "warn" | "gold" }) {
  const cls = {
    plain: "bg-base-200 text-base-content",
    danger: "bg-error/12 text-error",
    ok: "bg-success/50 text-base-content",
    warn: "bg-warning/60 text-base-content",
    gold: "border border-accent text-[var(--dore-gold-text)] bg-transparent",
  }[tone];
  return <span className={`inline-flex items-center gap-1 rounded-full px-2 py-0.5 text-xs font-medium ${cls}`}>{children}</span>;
}

export function statusTone(s: string | null | undefined): "plain" | "danger" | "ok" | "warn" {
  if (s === "removed" || s === "failed") return "danger";
  if (s === "hidden") return "warn";
  if (s === "active" || s === "ready") return "ok";
  return "plain";
}

export function Segmented<T extends string | number>({ value, options, onChange, label }: {
  value: T; options: { value: T; label: string }[]; onChange: (v: T) => void; label: string;
}) {
  return (
    <div role="radiogroup" aria-label={label} className="inline-flex p-[3px] border hairline rounded-full bg-base-100">
      {options.map((o) => (
        <button
          key={String(o.value)}
          role="radio"
          aria-checked={o.value === value}
          onClick={() => onChange(o.value)}
          className={`h-7 px-3 rounded-full text-xs whitespace-nowrap transition-colors ${o.value === value ? "bg-primary text-primary-content font-semibold" : "muted font-medium hover:text-base-content"}`}
        >
          {o.label}
        </button>
      ))}
    </div>
  );
}

/** A side panel for one item. Esc or the close button shuts it. */
export function Drawer({ open, onClose, title, children, footer }: {
  open: boolean; onClose: () => void; title: string; children: ReactNode; footer?: ReactNode;
}) {
  const ref = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (!open) return;
    const k = (e: KeyboardEvent) => e.key === "Escape" && onClose();
    window.addEventListener("keydown", k);
    ref.current?.focus();
    return () => window.removeEventListener("keydown", k);
  }, [open, onClose]);
  if (!open) return null;
  return (
    <div className="fixed inset-0 z-40 flex justify-end">
      <div className="absolute inset-0 bg-neutral/30" onClick={onClose} aria-hidden />
      <aside
        ref={ref}
        tabIndex={-1}
        role="dialog"
        aria-modal="true"
        aria-label={title}
        className="relative h-full w-full max-w-[560px] bg-base-100 border-l hairline flex flex-col outline-none"
        style={{ animation: "drawer-in var(--dore-panel) var(--dore-ease-enter)" }}
      >
        <div className="flex items-start justify-between gap-4 p-6 border-b hairline">
          <h2 className="title-serif text-[24px] leading-7">{title}</h2>
          <button className="btn btn-ghost btn-sm btn-square" onClick={onClose} aria-label="Close">
            <IconX size={18} stroke={1.5} />
          </button>
        </div>
        <div className="flex-1 overflow-y-auto p-6">{children}</div>
        {footer && <div className="border-t hairline p-4 flex flex-wrap gap-2 justify-end">{footer}</div>}
      </aside>
    </div>
  );
}

/** Confirmation that asks for a reason (and optionally a typed confirmation) before a change. */
export function ReasonDialog({ open, title, body, confirm, danger, reasons, needNote, typeToConfirm, onCancel, onConfirm, busy }: {
  open: boolean; title: string; body?: ReactNode; confirm: string; danger?: boolean;
  reasons?: { value: string; label: string }[]; needNote?: boolean; typeToConfirm?: string;
  onCancel: () => void; onConfirm: (v: { reason: string; note: string }) => void; busy?: boolean;
}) {
  const [reason, setReason] = useState(reasons?.[0]?.value ?? "");
  const [note, setNote] = useState("");
  const [typed, setTyped] = useState("");
  useEffect(() => {
    if (open) { setReason(reasons?.[0]?.value ?? ""); setNote(""); setTyped(""); }
  }, [open]); // eslint-disable-line react-hooks/exhaustive-deps
  if (!open) return null;
  const ok = (!needNote || note.trim().length > 0) && (!typeToConfirm || typed === typeToConfirm);
  return (
    <dialog open className="modal modal-open" aria-label={title}>
      <div className="modal-box bg-base-100 border hairline rounded-box">
        <h3 className="title-serif text-[24px] leading-7">{title}</h3>
        {body && <div className="text-sm mt-3">{body}</div>}
        {reasons && (
          <label className="block mt-4">
            <span className="eyebrow">Reason</span>
            <select className="select select-sm w-full mt-1" value={reason} onChange={(e) => setReason(e.target.value)}>
              {reasons.map((r) => <option key={r.value} value={r.value}>{r.label}</option>)}
            </select>
          </label>
        )}
        <label className="block mt-4">
          <span className="eyebrow">{needNote ? "Note (needed)" : "Note (optional)"}</span>
          <textarea className="textarea textarea-sm w-full mt-1" rows={2} maxLength={280} value={note}
            onChange={(e) => setNote(e.target.value)} />
        </label>
        {typeToConfirm && (
          <label className="block mt-4">
            <span className="eyebrow">Type <code className="normal-case">{typeToConfirm}</code> to confirm</span>
            <input className="input input-sm w-full mt-1 font-mono" value={typed} onChange={(e) => setTyped(e.target.value)} />
          </label>
        )}
        <div className="modal-action">
          <button className="btn btn-ghost btn-sm" onClick={onCancel}>Cancel</button>
          <button className={`btn btn-sm ${danger ? "btn-error" : "btn-primary"}`} disabled={!ok || busy}
            onClick={() => onConfirm({ reason, note })}>
            {busy && <span className="loading loading-spinner loading-xs" />}{confirm}
          </button>
        </div>
      </div>
      <div className="modal-backdrop bg-neutral/30" onClick={onCancel} />
    </dialog>
  );
}

export function Toast({ text, onDone }: { text: string | null; onDone: () => void }) {
  useEffect(() => {
    if (!text) return;
    const t = setTimeout(onDone, 3500);
    return () => clearTimeout(t);
  }, [text, onDone]);
  if (!text) return null;
  return (
    <div className="toast toast-end z-50" role="status">
      <div className="alert bg-neutral text-neutral-content text-sm">{text}</div>
    </div>
  );
}
