import { type ReactNode } from "react";

/** Plausible-style ranked list: a pale bar behind each row shows its share of the top row. */
export function Ranked({ rows, valueLabel = "Count", empty = "Nothing yet" }: {
  rows: { key: string; label: ReactNode; value: number; display?: string; note?: ReactNode }[];
  valueLabel?: string; empty?: string;
}) {
  if (!rows.length) return <div className="muted text-sm py-6">{empty}</div>;
  const max = Math.max(1, ...rows.map((r) => Math.max(0, r.value)));
  return (
    <table className="w-full text-sm">
      <thead className="sr-only"><tr><th>Item</th><th>{valueLabel}</th></tr></thead>
      <tbody>
        {rows.map((r) => (
          <tr key={r.key} className="group">
            <td className="py-1 pr-3 relative">
              <div className="absolute inset-y-1 left-0 rounded-[4px] bg-base-200 group-hover:bg-base-300 transition-colors"
                style={{ width: `${(Math.max(0, r.value) / max) * 100}%`, transitionDuration: "var(--dore-hover)" }} aria-hidden />
              <div className="relative px-2 py-1 truncate">{r.label}</div>
            </td>
            <td className="py-1 text-right tabular-nums whitespace-nowrap align-middle">
              <span className="font-medium">{r.display ?? r.value}</span>
              {r.note && <span className="muted text-xs ml-2">{r.note}</span>}
            </td>
          </tr>
        ))}
      </tbody>
    </table>
  );
}
