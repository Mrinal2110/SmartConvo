import { IconExternalLink } from "@tabler/icons-react";
import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { CartesianGrid, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import { Audience } from "../components/Audience";
import { Ranked } from "../components/Ranked";
import { Card, ErrorBox, Loading, PageHeader, Segmented, Stat } from "../components/ui";
import { get, qs } from "../lib/api";
import { SERIES } from "../lib/chart";
import { change, day, eventLabel, num, pct, people, PLATFORM_LABEL } from "../lib/format";
import type { Content, Overview as O, Platform } from "../lib/types";
import { useTheme } from "../lib/theme";

const PLATFORMS: Platform[] = ["android", "ios", "windows"];

export function Overview() {
  const [days, setDays] = useState(30);
  const [platform, setPlatform] = useState<"all" | Platform>("all");
  const q = useQuery({ queryKey: ["overview", days, platform], queryFn: () => get<O>(`/overview${qs({ days, platform })}`) });
  const ga4 = import.meta.env.VITE_GA4_URL;
  return (
    <>
      <PageHeader title="Overview" sub="Opt-in usage from people who turned on “Share usage stats”. Counts only.">
        <Segmented label="Platform" value={platform} onChange={setPlatform}
          options={[{ value: "all", label: "All" }, ...PLATFORMS.map((p) => ({ value: p, label: PLATFORM_LABEL[p] }))]} />
        <Segmented label="Date range" value={days} onChange={setDays}
          options={[{ value: 7, label: "7 days" }, { value: 30, label: "30 days" }, { value: 90, label: "90 days" }]} />
        {ga4 && (
          <a className="btn btn-ghost btn-sm" href={ga4} target="_blank" rel="noopener noreferrer">
            Google Analytics <IconExternalLink size={16} stroke={1.5} />
          </a>
        )}
      </PageHeader>
      <ContentNow />
      {q.isLoading && <Loading />}
      {q.error && <ErrorBox error={q.error} />}
      {q.data && <Body o={q.data} />}
      <h2 className="text-lg font-medium mt-10 mb-4">Audience</h2>
      <Audience days={days} />
    </>
  );
}

function Body({ o }: { o: O }) {
  const h = o.headline;
  const optedIn = Object.values(h.opted_in).reduce((t, n) => t + (n ?? 0), 0);
  return (
    <div className="grid gap-5">
      <Card>
        <div className="grid grid-cols-2 lg:grid-cols-4 gap-6">
          <Stat lead label="People a day" value={h.active_avg === null ? "–" : num(Math.round(h.active_avg))}
            cur={h.active_avg} prev={h.active_avg_prev} hint="Average of days counted so far" />
          <Stat label="Questions asked" value={num(h.questions)} cur={h.questions} prev={h.questions_prev} />
          <Stat label="Answered" value={pct(h.found_rate)} cur={h.found_rate} prev={h.found_rate_prev}
            hint="Found or calculated from the documents" />
          <Stat label="Sharing usage" value={num(optedIn)}
            hint={o.range.platform === "all" ? "Accounts per platform, added up" : "Accounts on this platform"} />
        </div>
        <ActiveChart o={o} />
      </Card>

      <div className="grid lg:grid-cols-2 gap-5">
        <Card title="Question outcomes">
          <Ranked valueLabel="Share" rows={o.outcomes.map((r) => ({
            key: r.name, label: eventLabel(r.name), value: r.count, display: pct(r.share), note: num(r.count),
          }))} empty="No questions in this range" />
        </Card>
        <Card title="Events">
          <Ranked rows={o.events.slice(0, 10).map((r) => {
            const c = change(r.count, r.prev);
            return { key: r.name, label: eventLabel(r.name), value: r.count, display: num(r.count), note: c?.text };
          })} empty="No events in this range" />
        </Card>
        <Card title="Community">
          <Ranked rows={[
            ["community_open", "Communities opened"], ["publication_open", "Publications opened"],
            ["community_follow", "Follows"], ["note_sent", "Questions to publishers"], ["note_replied", "Replies"],
            ["publication_publish", "Published"], ["community_create", "Communities created"],
          ].map(([k, label]) => ({ key: k, label, value: o.community[k] ?? 0, display: num(o.community[k]) }))} />
          <p className="text-xs muted mt-3">
            Publishers replied to {o.community.reply_rate === null ? "–" : pct(o.community.reply_rate)} of questions sent to them.
          </p>
        </Card>
        <Card title="Getting started">
          <Ranked valueLabel="People-days" rows={o.getting_started.map((r) => ({
            key: r.name, label: eventLabel(r.name), value: Math.max(0, r.people_days), display: people(r.people_days, o.small),
          }))} />
          <p className="text-xs muted mt-3">People who did each step, counted once per day and added up over the range.</p>
        </Card>
        <Card title="Platforms">
          <Ranked valueLabel="People a day" rows={o.platforms.map((r) => ({
            key: r.platform, label: <PlatformName p={r.platform} />, value: r.active_avg ?? 0,
            display: r.active_avg === null ? "–" : num(Math.round(r.active_avg)), note: `${num(r.events)} events`,
          }))} />
        </Card>
        <Card title="App versions">
          <Ranked valueLabel="People" rows={o.versions.map((r) => ({
            key: r.version, label: r.version, value: Math.max(0, r.people), display: people(r.people, o.small),
          }))} empty="No version data yet: the nightly count hasn't run for this range" />
          {o.versions_day && <p className="text-xs muted mt-3">People on each version on {day(o.versions_day)}.</p>}
        </Card>
      </div>
      <p className="text-xs muted">
        Numbers of people under {o.small} are shown as “fewer than {o.small}” in breakdowns. Days are UTC.
        Daily people counts come from the nightly count, so today fills in tomorrow.
      </p>
    </div>
  );
}

function PlatformName({ p }: { p: Platform }) {
  const theme = useTheme();
  return (
    <span className="inline-flex items-center gap-2">
      <span className="inline-block size-2 rounded-full" style={{ background: SERIES[theme][p] }} aria-hidden />
      {PLATFORM_LABEL[p]}
    </span>
  );
}

function ActiveChart({ o }: { o: O }) {
  const theme = useTheme();
  const all = o.range.platform === "all";
  const lines: { key: string; name: string; color: string }[] = all
    ? PLATFORMS.map((p) => ({ key: `by_${p}`, name: PLATFORM_LABEL[p], color: SERIES[theme][p] }))
    : [{ key: "active", name: PLATFORM_LABEL[o.range.platform as Platform], color: SERIES[theme][o.range.platform as Platform] }];
  const data = o.series.map((r) => ({ ...r, label: day(r.day) }));
  const hasData = data.some((r) => lines.some((l) => (r as unknown as Record<string, number | null>)[l.key] !== null));
  const last = [...data].reverse().find((r) => lines.some((l) => (r as unknown as Record<string, number | null>)[l.key] !== null));
  return (
    <figure className="mt-6" aria-label="People per day">
      <figcaption className="flex flex-wrap items-center gap-4 mb-2">
        <span className="eyebrow">People per day</span>
        {lines.length > 1 && lines.map((l) => (
          <span key={l.key} className="inline-flex items-center gap-2 text-xs">
            <span className="inline-block w-4 h-[2px] rounded" style={{ background: l.color }} aria-hidden />
            {l.name}{last && <span className="muted tabular-nums">{num((last as unknown as Record<string, number>)[l.key])}</span>}
          </span>
        ))}
      </figcaption>
      {!hasData ? (
        <div className="h-[240px] grid place-items-center muted text-sm border hairline rounded-box">
          No daily counts yet. They appear after the first nightly count.
        </div>
      ) : (
        <div className="h-[260px]">
          <ResponsiveContainer width="100%" height="100%">
            <LineChart data={data} margin={{ top: 8, right: 16, bottom: 0, left: -12 }}>
              <CartesianGrid vertical={false} stroke="var(--dore-hairline)" />
              <XAxis dataKey="label" tickLine={false} axisLine={false} minTickGap={32}
                tick={{ fontSize: 12, fill: "var(--dore-ink-muted)" }} />
              <YAxis allowDecimals={false} tickLine={false} axisLine={false} width={44}
                tick={{ fontSize: 12, fill: "var(--dore-ink-muted)" }} />
              <Tooltip cursor={{ stroke: "var(--dore-ink-muted)", strokeWidth: 1, strokeDasharray: "3 3" }}
                content={({ active, payload, label }) => active && payload?.length ? (
                  <div className="rounded-field bg-base-100 border hairline px-3 py-2 text-xs shadow-sm">
                    <div className="font-medium mb-1">{label}</div>
                    {payload.map((p) => (
                      <div key={String(p.dataKey)} className="flex items-center gap-2 tabular-nums">
                        <span className="inline-block size-2 rounded-full" style={{ background: p.color }} aria-hidden />
                        <span className="muted">{p.name}</span><span className="ml-auto font-medium">{p.value === null ? "–" : num(p.value as number)}</span>
                      </div>
                    ))}
                  </div>
                ) : null} />
              {lines.map((l) => (
                <Line key={l.key} dataKey={l.key} name={l.name} stroke={l.color} strokeWidth={2} dot={false}
                  activeDot={{ r: 4, strokeWidth: 2, stroke: "var(--color-base-100)" }} connectNulls={false}
                  isAnimationActive={false} />
              ))}
            </LineChart>
          </ResponsiveContainer>
        </div>
      )}
      <details className="mt-2 text-xs">
        <summary className="muted cursor-pointer">Show as a table</summary>
        <div className="overflow-x-auto mt-2 max-h-64">
          <table className="table table-xs">
            <thead><tr><th>Day</th>{lines.map((l) => <th key={l.key} className="text-right">{l.name}</th>)}<th className="text-right">Events</th></tr></thead>
            <tbody>{data.map((r) => (
              <tr key={r.day}><td>{r.label}</td>{lines.map((l) => (
                <td key={l.key} className="text-right tabular-nums">{num((r as unknown as Record<string, number | null>)[l.key])}</td>
              ))}<td className="text-right tabular-nums">{num(r.events)}</td></tr>
            ))}</tbody>
          </table>
        </div>
      </details>
    </figure>
  );
}

/** What is in Community right now (not usage): totals, how much is demo data, and the most followed communities. */
function ContentNow() {
  const q = useQuery({ queryKey: ["content"], queryFn: () => get<Content>("/content") });
  if (q.isLoading) return <Loading />;
  if (q.error) return <ErrorBox error={q.error} />;
  const t = q.data!.totals;
  return (
    <div className="grid lg:grid-cols-[2fr_1fr] gap-5 mb-6">
      <Card title="Community now">
        <div className="grid grid-cols-2 sm:grid-cols-5 gap-5">
          <Stat label="Communities" value={num(t.communities)} hint={t.demo_communities ? `${num(t.demo_communities)} demo` : undefined} />
          <Stat label="Posts" value={num(t.publications)} hint={t.demo_publications ? `${num(t.demo_publications)} demo` : undefined} />
          <Stat label="Follows" value={num(t.follows)} />
          <Stat label="Saves" value={num(t.saves)} />
          <Stat label="Reactions" value={num(t.reactions)} />
        </div>
        {!!t.demo_publications && <p className="text-xs muted mt-4">Demo data is loaded. Manage it on the <a className="link" href="#/demo">Demo data</a> page.</p>}
      </Card>
      <Card title="Most followed">
        <ol className="text-sm grid gap-1">
          {q.data!.top.map((c) => (
            <li key={c.id} className="flex justify-between gap-2">
              <span className="truncate">{c.name}{c.demo && <span className="muted"> · demo</span>}</span>
              <span className="tabular-nums muted">{num(c.followers)}</span>
            </li>
          ))}
        </ol>
      </Card>
    </div>
  );
}
