import { type ReactNode } from "react";

/** Ranked list as thin bars: label and value on one line, a bar under it showing the share of the top row. */
export function Ranked({ rows, valueLabel = "Count", empty = "Nothing yet" }: {
  rows: { key: string; label: ReactNode; value: number; display?: string; note?: ReactNode }[];
  valueLabel?: string; empty?: string;
}) {
  if (!rows.length) return <div className="muted text-sm py-6">{empty}</div>;
  const max = Math.max(1, ...rows.map((r) => Math.max(0, r.value)));
  return (
    <table className="w-full text-[13px]">
      <thead className="sr-only"><tr><th>Item</th><th>{valueLabel}</th></tr></thead>
      <tbody>
        {rows.map((r) => (
          <tr key={r.key} className="group" title={`${valueLabel}: ${r.display ?? r.value}`}>
            <td className="pt-1.5 pr-3 pb-1">
              <div className="truncate">{r.label}</div>
              <div className="mt-1 h-1.5 rounded-full bg-base-300 overflow-hidden" aria-hidden>
                <div className="h-full rounded-full bg-[var(--dore-accent)] group-hover:opacity-80"
                  style={{ width: `${Math.max(r.value > 0 ? 2 : 0, (Math.max(0, r.value) / max) * 100)}%` }} />
              </div>
            </td>
            <td className="pt-1.5 pb-1 text-right tabular-nums whitespace-nowrap align-top">
              <span className="font-semibold">{r.display ?? r.value}</span>
              {r.note && <span className="muted text-xs ml-2">{r.note}</span>}
            </td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}
