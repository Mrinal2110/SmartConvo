// The charts of the panel. Every one shows its total, and every part of it can be clicked to see what is in it.
import { ArrowDown, ArrowUp } from "lucide-react";
import { type ReactNode, useLayoutEffect, useRef, useState } from "react";
import { change, day, num, pct, short } from "../lib/format";

/** A part of a whole. [color] is a slot of the palette in index.css (1 to 7), 0 is the grey of "other". */
export type Part = { key: string; name: string; value: number; color?: number };
const ink = (slot = 1) => (slot ? `var(--c${slot})` : "var(--c0)");
const share = (n: number, of: number) => (of ? (n / of > 0 && n / of < 0.001 ? "<0.1%" : pct(n / of)) : "–");

export function Card({ title, note, children, wide }: { title: string; note?: ReactNode; children: ReactNode; wide?: boolean }) {
  return <section className={`card ${wide ? "wide" : ""}`}><div className="ch"><h2>{title}</h2>{note && <span className="meta num">{note}</span>}</div>{children}</section>;
}

/** One big number. The whole tile is a link when there is something behind it. */
export function Tile({ name, value, sub, to, hot, before, spark, onClick, on }: {
  name: string; value: number | null | undefined; sub?: ReactNode; to?: string; hot?: boolean; before?: number | null; spark?: number[]; onClick?: () => void; on?: boolean;
}) {
  const c = change(value ?? null, before ?? null);
  const inside = <>
    <span className="tn">{name}</span>
    <b title={num(value)}>{hot && value ? <mark>{short(value)}</mark> : short(value)}</b>
    <span className="meta">{c && c.dir !== "flat" && <span className="dl">{c.dir === "up" ? <ArrowUp className="i" aria-label="Up" /> : <ArrowDown className="i" aria-label="Down" />}{c.text.replace(/^[+-]/, "")} </span>}{sub}</span>
    {spark && spark.length > 1 && <Spark data={spark} />}
  </>;
  if (to) return <a className="tl num" href={`#${to}`}>{inside}</a>;
  if (onClick) return <button className="tl num" aria-pressed={!!on} onClick={onClick}>{inside}</button>;
  return <div className="tl num">{inside}</div>;
}
export const Tiles = ({ children }: { children: ReactNode }) => <div className="tls">{children}</div>;

function Spark({ data }: { data: number[] }) {
  const top = Math.max(1, ...data), x = (i: number) => (i / (data.length - 1)) * 100, y = (v: number) => 27 - (v / top) * 24;
  return <svg className="spark" viewBox="0 0 100 28" preserveAspectRatio="none" aria-hidden><path d={`M${data.map((v, i) => `${x(i)},${y(v)}`).join("L")}`} /></svg>;
}

/** Up to eight parts as a ring. The grey one is what is left over, so it opens nothing. The list beside it says the same in words, and is what the keyboard uses. */
export function Donut({ parts, unit, picked, onPick }: { parts: Part[]; unit: string; picked?: string; onPick: (key: string) => void }) {
  const [at, setAt] = useState<string | null>(null);
  const total = parts.reduce((t, p) => t + p.value, 0), shown = parts.find((p) => p.key === (at ?? picked));
  const many = parts.filter((p) => p.value > 0).length > 1;
  let from = 0;
  const arcs = parts.filter((p) => p.value > 0).map((p) => { const a = from; from += p.value / total; return { p, a, b: from }; });
  const dot = (t: number, r: number) => `${50 + r * Math.sin(t * 2 * Math.PI)},${50 - r * Math.cos(t * 2 * Math.PI)}`;
  const ring = (a: number, b: number) => { const e = Math.min(b, a + 0.9999), big = e - a > 0.5 ? 1 : 0; return `M${dot(a, 48)}A48,48 0 ${big} 1 ${dot(e, 48)}L${dot(e, 33)}A33,33 0 ${big} 0 ${dot(a, 33)}Z`; };
  return (
    <div className="donut" onPointerLeave={() => setAt(null)}>
      <div className="ring"><svg viewBox="0 0 100 100" aria-hidden>
        {!total && <circle cx="50" cy="50" r="40.5" fill="none" stroke="var(--rule)" strokeWidth="15" />}
        {arcs.map(({ p, a, b }) => <path key={p.key} d={ring(a, b)} fill={ink(p.color)} className={many ? "gap" : ""} style={{ opacity: (at ?? picked) && (at ?? picked) !== p.key ? 0.3 : 1 }}
          onPointerEnter={() => setAt(p.key)} {...(p.color === 0 ? { cursor: "default" } : { onClick: () => onPick(p.key) })} />)}
      </svg><p className="num"><b title={num(shown?.value ?? total)}>{short(shown?.value ?? total)}</b><span>{shown?.name ?? unit}</span></p></div>
      <ul className="leg num">{parts.map((p) => (
        <li key={p.key}><button aria-pressed={picked === p.key} disabled={p.color === 0 || (!p.value && picked !== p.key)} onPointerEnter={() => setAt(p.key)} onFocus={() => setAt(p.key)} onBlur={() => setAt(null)} onClick={() => onPick(p.key)}>
          <i style={{ background: ink(p.color) }} /><span>{p.name}</span><b title={num(p.value)}>{short(p.value)}</b><em>{share(p.value, total)}</em></button></li>
      ))}</ul>
    </div>
  );
}

/** Ranked rows with a bar under each name. */
export function Rows({ parts, picked, onPick, empty = "Nothing yet.", extra }: { parts: Part[]; picked?: string; onPick?: (key: string) => void; empty?: string; extra?: (key: string) => ReactNode }) {
  if (!parts.length) return <p className="meta">{empty}</p>;
  const top = Math.max(1, ...parts.map((p) => p.value));
  return (
    <ul className="rows num">{parts.map((p) => {
      const inside = <><span>{p.name}</span><b title={num(p.value)}>{short(p.value)}</b><i><u style={{ width: `${(p.value / top) * 100}%`, background: ink(p.color) }} /></i></>;
      return <li key={p.key}>{onPick ? <button aria-pressed={picked === p.key} onClick={() => onPick(p.key)}>{inside}</button> : <div>{inside}</div>}{extra?.(p.key)}</li>;
    })}</ul>
  );
}

function useWidth() {
  const ref = useRef<HTMLDivElement>(null), [w, setW] = useState(0);
  useLayoutEffect(() => {
    const e = ref.current!, look = () => setW(e.clientWidth), watch = new ResizeObserver(look);
    look();
    watch.observe(e);
    return () => watch.disconnect();
  }, []);
  return [ref, w] as const;
}

export type Step = { first: string; last: string; count: number };
export const span = (s: { first: string; last: string }) => (s.first === s.last ? day(s.first) : `${day(s.first)} to ${day(s.last)}`);
/** A round number at or above the highest, so the lines behind the chart stand at numbers people read. */
export function ceiling(n: number) {
  if (n <= 4) return 4;
  const p = 10 ** Math.floor(Math.log10(n));
  return [1, 2, 4, 6, 8, 10].map((x) => x * p).find((x) => x >= n)!;
}

/** How many in each day or week. Point at one to read it, click to see only those days. */
export function Days({ steps, picked, onPick, unit, high = 190 }: { steps: Step[]; picked?: string; onPick?: (s: Step) => void; unit: string; high?: number }) {
  const [ref, w] = useWidth(), [at, setAt] = useState<number | null>(null);
  const top = ceiling(Math.max(0, ...steps.map((s) => s.count))), L = 44, B = 22, T = 8, H = high - B - T;
  const each = (w - L) / Math.max(1, steps.length), x = (i: number) => L + each * (i + 0.5), y = (v: number) => T + H - (v / top) * H;
  const chosen = steps.findIndex((s) => s.first === picked), i = at ?? (chosen >= 0 ? chosen : null), s = i === null ? null : steps[i];
  const line = steps.map((p, k) => `${x(k)},${y(p.count)}`).join("L"), every = Math.max(1, Math.ceil(64 / Math.max(1, each)));
  return (
    <div className="days num" ref={ref} onPointerLeave={() => setAt(null)}>
      {w > 0 && <svg width={w} height={high} role="group" aria-label={`${unit} by day`}>
        {[0, 0.5, 1].map((f) => <g key={f}><line x1={L} x2={w} y1={y(top * f)} y2={y(top * f)} className="gl0" /><text x={L - 8} y={y(top * f) + 4} textAnchor="end">{short(top * f)}</text></g>)}
        {!!steps.length && <><path className="wash" d={`M${x(0)},${T + H}L${line}L${x(steps.length - 1)},${T + H}Z`} /><path className="ln" d={`M${line}`} /></>}
        {steps.map((p, k) => (steps.length - 1 - k) % every === 0 && x(k) - 24 > L - 10 && <text key={p.first} x={Math.min(x(k), w - 22)} y={high - 4} textAnchor="middle">{day(p.first)}</text>)}
        {s && i !== null && <><line x1={x(i)} x2={x(i)} y1={T} y2={T + H} className="cr" /><circle cx={x(i)} cy={y(s.count)} r="5" className="pt" /></>}
        {steps.map((p, k) => <rect key={p.first} x={L + each * k} y={0} width={each} height={high} fill="transparent" onPointerEnter={() => setAt(k)}
          {...(onPick ? { role: "button", tabIndex: 0, "aria-pressed": k === chosen, "aria-label": `${span(p)}: ${num(p.count)} ${unit}`, style: { cursor: "pointer" }, onFocus: () => setAt(k), onBlur: () => setAt(null), onClick: () => onPick(p),
            onKeyDown: (e: React.KeyboardEvent) => { if (e.key === "Enter" || e.key === " ") { e.preventDefault(); onPick(p); } } } : {})} />)}
      </svg>}
      {s && i !== null && <p className="tip" style={{ left: Math.min(Math.max(x(i), L + 60), w - 70) }}><b>{num(s.count)}</b> {unit}<br /><span>{span(s)}</span></p>}
    </div>
  );
}

export type Box = { x: number; y: number; w: number; h: number };
/** Boxes as big as their numbers, as square as they can be, largest first. */
export function boxes(values: number[], w: number, h: number): Box[] {
  const all = values.reduce((t, v) => t + v, 0), out: Box[] = [];
  if (!all || w <= 0 || h <= 0) return values.map(() => ({ x: 0, y: 0, w: 0, h: 0 }));
  const area = values.map((v) => (v / all) * w * h);
  let x = 0, y = 0, i = 0;
  while (i < area.length) {
    const short = Math.max(0.001, Math.min(w - x, h - y)), worst = (n: number) => {
      const row = area.slice(i, i + n), sum = row.reduce((t, v) => t + v, 0), thick = sum / short;
      return Math.max(...row.map((v) => Math.max(thick / (v / thick), v / thick / thick)));
    };
    let n = 1;
    while (i + n < area.length && worst(n + 1) <= worst(n)) n++;
    const row = area.slice(i, i + n), thick = row.reduce((t, v) => t + v, 0) / short, tall = w - x >= h - y;
    let along = 0;
    for (const v of row) {
      const long = v / thick;
      out.push(tall ? { x, y: y + along, w: thick, h: long } : { x: x + along, y, w: long, h: thick });
      along += long;
    }
    if (tall) x += thick; else y += thick;
    i += n;
  }
  return out;
}

/** Many groups at a glance: the bigger the box, the more posts. */
export function Tree({ parts, picked, onPick, high = 300, unit }: { parts: Part[]; picked?: string; onPick: (key: string) => void; high?: number; unit: string }) {
  const [ref, w] = useWidth();
  const L = parts.filter((p) => p.value > 0).sort((a, b) => b.value - a.value), at = boxes(L.map((p) => p.value), w, high), top = L[0]?.value ?? 1;
  return (
    <div className="tree num" ref={ref} style={{ height: L.length ? high : "auto" }}>
      {!L.length && <p className="meta">No hashtags in use yet.</p>}
      {L.map((p, i) => { const b = at[i]!; return (
        <button key={p.key} title={`${p.name}: ${num(p.value)} ${unit}`} aria-label={`${p.name}: ${num(p.value)} ${unit}`} aria-pressed={picked === p.key} onClick={() => onPick(p.key)}
          style={{ left: b.x, top: b.y, width: Math.max(0, b.w - 2), height: Math.max(0, b.h - 2), background: `color-mix(in oklab, var(--c1) ${Math.round(16 + 44 * Math.sqrt(p.value / top))}%, var(--card))` }}>
          {b.w > 74 && b.h > (b.w > 150 ? 46 : 66) && <><span>{p.name}</span><b>{short(p.value)}</b></>}
        </button>); })}
    </div>
  );
}
