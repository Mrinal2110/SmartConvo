// Small chart pieces shared by the pages: a sparkline, a stacked area with a crosshair, and a donut.
// Recharts draws them; colours come from lib/chart.ts so they follow the theme.
import { Area, AreaChart, CartesianGrid, Cell, Pie, PieChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import { num, pct } from "../lib/format";

type Row = Record<string, string | number | null>;

/** A tiny trend line under a number. No axes; the card's number and its tooltip carry the values. */
export function Spark({ data, k, color = "var(--dore-accent)", height = 36 }: { data: Row[]; k: string; color?: string; height?: number }) {
  if (data.filter((r) => r[k] !== null && r[k] !== undefined).length < 2) return <div style={{ height }} />;
  const id = `sp-${k}`;
  return (
    <div style={{ height }} aria-hidden>
      <ResponsiveContainer width="100%" height="100%">
        <AreaChart data={data} margin={{ top: 3, right: 0, bottom: 2, left: 0 }}>
          <defs>
            <linearGradient id={id} x1="0" y1="0" x2="0" y2="1">
              <stop offset="0" stopColor={color} stopOpacity={0.18} />
              <stop offset="1" stopColor={color} stopOpacity={0} />
            </linearGradient>
          </defs>
          <Area dataKey={k} stroke={color} strokeWidth={2} fill={`url(#${id})`} dot={false} isAnimationActive={false} connectNulls />
        </AreaChart>
      </ResponsiveContainer>
    </div>
  );
}

export function ChartTip({ active, payload, label, total }: {
  active?: boolean; payload?: readonly { dataKey?: unknown; name?: unknown; value?: unknown; color?: string }[]; label?: unknown; total?: boolean;
}) {
  if (!active || !payload?.length) return null;
  const sum = payload.reduce((t, p) => t + (typeof p.value === "number" ? p.value : 0), 0);
  return (
    <div className="rounded-xl bg-base-100 border hairline px-3 py-2 text-xs shadow-lg min-w-32">
      <div className="muted mb-1">{String(label ?? "")}</div>
      {[...payload].reverse().map((p) => (
        <div key={String(p.dataKey)} className="flex items-center gap-2 tabular-nums">
          <span className="inline-block size-2 rounded-sm" style={{ background: p.color }} aria-hidden />
          <span className="muted">{String(p.name)}</span>
          <span className="ml-auto font-medium">{p.value === null || p.value === undefined ? "–" : num(p.value as number)}</span>
        </div>
      ))}
      {total && payload.length > 1 && (
        <div className="flex gap-2 tabular-nums border-t hairline mt-1 pt-1"><span className="muted">Total</span><span className="ml-auto font-medium">{num(sum)}</span></div>
      )}
    </div>
  );
}

/** Stacked areas: the top edge is the total. Thin surface-coloured lines separate the bands. */
export function StackedArea({ data, series, height = 240 }: {
  data: Row[]; series: { key: string; name: string; color: string }[]; height?: number;
}) {
  return (
    <div style={{ height }}>
      <ResponsiveContainer width="100%" height="100%">
        <AreaChart data={data} margin={{ top: 8, right: 8, bottom: 0, left: -14 }}>
          <CartesianGrid vertical={false} stroke="var(--dore-hairline)" />
          <XAxis dataKey="label" tickLine={false} axisLine={false} minTickGap={32} tick={{ fontSize: 11, fill: "var(--dore-ink-muted)" }} />
          <YAxis allowDecimals={false} tickLine={false} axisLine={false} width={44} tick={{ fontSize: 11, fill: "var(--dore-ink-muted)" }} />
          <Tooltip cursor={{ stroke: "var(--dore-ink-muted)", strokeWidth: 1, strokeDasharray: "3 3" }}
            content={(p) => <ChartTip {...p} total />} />
          {series.map((s) => (
            <Area key={s.key} dataKey={s.key} name={s.name} stackId="a" stroke="var(--color-base-100)" strokeWidth={1.5}
              fill={s.color} fillOpacity={1} isAnimationActive={false} connectNulls={false}
              activeDot={{ r: 4, strokeWidth: 2, stroke: "var(--color-base-100)", fill: s.color }} />
          ))}
        </AreaChart>
      </ResponsiveContainer>
    </div>
  );
}

/** A donut with its parts named beside it (name, share, count), so colour is never the only label. */
export function Donut({ parts, center, sub }: { parts: { name: string; value: number; color: string }[]; center: string; sub: string }) {
  const total = parts.reduce((t, p) => t + p.value, 0);
  return (
    <div className="flex items-center gap-4">
      <div className="relative size-[132px] shrink-0">
        {total > 0 ? (
          <ResponsiveContainer width="100%" height="100%">
            <PieChart>
              <Pie data={parts} dataKey="value" nameKey="name" innerRadius={44} outerRadius={64} paddingAngle={2}
                stroke="var(--color-base-100)" strokeWidth={2} startAngle={90} endAngle={-270} isAnimationActive={false}>
                {parts.map((p) => <Cell key={p.name} fill={p.color} />)}
              </Pie>
              <Tooltip content={({ active, payload }) => active && payload?.length ? (
                <div className="rounded-xl bg-base-100 border hairline px-3 py-2 text-xs shadow-lg">
                  <div className="font-medium">{String(payload[0]!.name)}</div>
                  <div className="muted tabular-nums">{num(payload[0]!.value as number)} · {pct((payload[0]!.value as number) / total)}</div>
                </div>
              ) : null} />
            </PieChart>
          </ResponsiveContainer>
        ) : <div className="size-full rounded-full border-[18px] border-base-300" />}
        <div className="absolute inset-0 grid place-content-center text-center pointer-events-none">
          <div className="text-lg font-semibold tabular-nums leading-tight">{center}</div>
          <div className="text-[11px] muted">{sub}</div>
        </div>
      </div>
      <ul className="grid gap-2 text-[13px] flex-1 min-w-0">
        {parts.map((p) => (
          <li key={p.name} className="flex items-center gap-2 min-w-0">
            <span className="inline-block size-2.5 rounded-sm shrink-0" style={{ background: p.color }} aria-hidden />
            <span className="truncate">{p.name}</span>
            <span className="ml-auto font-semibold tabular-nums">{total ? pct(p.value / total) : "–"}</span>
            <span className="muted text-xs tabular-nums w-12 text-right">{num(p.value)}</span>
          </li>
        ))}
      </ul>
    </div>
  );
}
