import { useState } from "react";
import { day, num } from "../lib/format";

/** One bar a day. Point at a bar, or move to it with the keyboard, to read it. */
export function DayBars({ title, note, data, unit, max }: {
  title: string; note?: string; data: { day: string; value: number | null }[]; unit: string; max?: number;
}) {
  const [at, setAt] = useState<number | null>(null);
  const [table, setTable] = useState(false);
  const top = Math.max(max ?? 0, 1, ...data.map((d) => d.value ?? 0));
  const line = (d: { day: string; value: number | null }) => `${day(d.day)}: ${d.value === null ? "not counted yet" : `${num(d.value)} ${unit}`}`;
  return (
    <div>
      <div className="sh"><h2>{title}</h2><span className="meta num">{at !== null && data[at] ? line(data[at]) : note}</span>
        <button className="link" onClick={() => setTable(!table)}>{table ? "Show chart" : "Show table"}</button></div>
      {table ? (
        <div style={{ maxHeight: 260, overflow: "auto" }}><table className="num"><thead><tr><th>Day</th><th className="n">{unit[0]!.toUpperCase() + unit.slice(1)}</th></tr></thead>
          <tbody>{[...data].reverse().map((d) => <tr key={d.day}><td>{day(d.day)}</td><td className="n">{num(d.value)}</td></tr>)}</tbody></table></div>
      ) : (
        <>
          <div className="plot" onPointerLeave={() => setAt(null)}>
            {data.map((d, i) => (
              <button key={d.day} aria-label={line(d)} tabIndex={data.length > 31 ? -1 : 0} onPointerEnter={() => setAt(i)} onFocus={() => setAt(i)} onBlur={() => setAt(null)}>
                <i style={{ height: `${((d.value ?? 0) / top) * 100}%` }} />
              </button>
            ))}
          </div>
          {!!data.length && <div className="ax meta"><span>{day(data[0]!.day)}</span><span>{day(data.at(-1)!.day)}</span></div>}
        </>
      )}
    </div>
  );
}

/** A short ranked list with a bar behind each number. */
export function Bars({ rows, empty = "Nothing in these days." }: { rows: { name: string; value: number; text?: string }[]; empty?: string }) {
  if (!rows.length) return <p className="meta">{empty}</p>;
  const top = Math.max(1, ...rows.map((r) => r.value));
  return (
    <ul className="bars num">
      {rows.map((r) => <li key={r.name}><span>{r.name}</span><i style={{ width: `${(Math.max(0, r.value) / top) * 100}%` }} /><b>{r.text ?? num(r.value)}</b></li>)}
    </ul>
  );
}
