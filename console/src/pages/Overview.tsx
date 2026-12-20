import { IconExternalLink } from "@tabler/icons-react";
import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { Audience } from "../components/Audience";
import { Donut, Spark, StackedArea } from "../components/charts";
import { Ranked } from "../components/Ranked";
import { Card, ErrorBox, Loading, More, PageHeader, Segmented, Stat } from "../components/ui";
import { get, qs } from "../lib/api";
import { SERIES_FOR, slots } from "../lib/chart";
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
      {q.isLoading && <Loading />}
      {q.error && <ErrorBox error={q.error} />}
      {q.data && <Body o={q.data} days={days} />}
    </>
  );
}

function Body({ o, days }: { o: O; days: number }) {
  const theme = useTheme();
  const h = o.headline;
  const optedIn = Object.values(h.opted_in).reduce((t, n) => t + (n ?? 0), 0);
  const data = o.series.map((r) => ({ ...r, label: day(r.day) })) as unknown as Record<string, string | number | null>[];
  const [s1, s2, s3] = slots(theme);
  const cnt = (k: string) => o.outcomes.find((r) => r.name === k)?.count ?? 0;
  const outcomes = [
    { name: "Answered", value: cnt("question_answered") + cnt("question_calculated"), color: s1! },
    { name: "Asked to clarify", value: cnt("question_clarification"), color: s2! },
    { name: "Not found", value: cnt("question_missing") + cnt("question_unsupported") + cnt("question_conflicting"), color: s3! },
  ];
  return (
    <div className="grid gap-3">
      <div className="grid grid-cols-2 lg:grid-cols-4 gap-3">
        <Card>
          <Stat lead label="People a day" value={h.active_avg === null ? "–" : num(Math.round(h.active_avg))}
            cur={h.active_avg} prev={h.active_avg_prev} hint="Average of days counted so far">
            <Spark data={data} k="active" />
          </Stat>
        </Card>
        <Card>
          <Stat lead label="Events" value={num(h.events)} cur={h.events} prev={h.events_prev}>
            <Spark data={data} k="events" />
          </Stat>
        </Card>
        <Card>
          <Stat lead label="Questions asked" value={num(h.questions)} cur={h.questions} prev={h.questions_prev} />
        </Card>
        <Card>
          <Stat lead label="Answered" value={pct(h.found_rate)} cur={h.found_rate} prev={h.found_rate_prev}
            hint="Found or calculated from the documents" />
          <p className="text-xs muted mt-2">{num(optedIn)} {o.range.platform === "all" ? "accounts share usage (per platform, added up)" : "accounts share usage on this platform"}</p>
        </Card>
      </div>

      <div className="grid lg:grid-cols-[2fr_1fr] gap-3">
        <ActiveChart o={o} data={data} />
        <Card title="How questions ended">
          <Donut parts={outcomes} center={num(h.questions)} sub="questions" />
          <p className="text-xs muted mt-3">Six engine outcomes folded into three. The full list is under More detail.</p>
        </Card>
      </div>

      <div className="grid lg:grid-cols-2 gap-3">
        <Card title="Community activity">
          <Ranked rows={[
            ["publication_open", "Posts opened"], ["community_open", "Communities opened"],
            ["community_follow", "Follows"], ["publication_publish", "Published"], ["note_sent", "Questions to publishers"],
            ["note_replied", "Replies"], ["community_create", "Communities created"],
          ].map(([k, label]) => ({ key: k!, label, value: o.community[k!] ?? 0, display: num(o.community[k!]) }))} />
          <p className="text-xs muted mt-2">
            Publishers replied to {o.community.reply_rate === null ? "–" : pct(o.community.reply_rate)} of questions sent to them.
          </p>
        </Card>
        <ContentNow />
      </div>

      <More title="More detail" sub="Every event, outcomes, getting started, platforms, versions, audience">
        <div className="grid lg:grid-cols-2 gap-3">
          <Card title="Events">
            <Ranked rows={o.events.slice(0, 12).map((r) => {
              const c = change(r.count, r.prev);
              return { key: r.name, label: eventLabel(r.name), value: r.count, display: num(r.count), note: c?.text };
            })} empty="No events in this range" />
          </Card>
          <Card title="Question outcomes">
            <Ranked valueLabel="Share" rows={o.outcomes.map((r) => ({
              key: r.name, label: eventLabel(r.name), value: r.count, display: pct(r.share), note: num(r.count),
            }))} empty="No questions in this range" />
          </Card>
          <Card title="Getting started">
            <Ranked valueLabel="People-days" rows={o.getting_started.map((r) => ({
              key: r.name, label: eventLabel(r.name), value: Math.max(0, r.people_days), display: people(r.people_days, o.small),
            }))} />
            <p className="text-xs muted mt-2">People who did each step, counted once per day and added up over the range.</p>
          </Card>
          <Card title="Platforms">
            <Ranked valueLabel="People a day" rows={o.platforms.map((r) => ({
              key: r.platform, label: <PlatformName p={r.platform} />, value: r.active_avg ?? 0,
              display: r.active_avg === null ? "–" : num(Math.round(r.active_avg)), note: `${num(r.events)} events`,
            }))} />
          </Card>
          <Card title="App versions" className="lg:col-span-2">
            <Ranked valueLabel="People" rows={o.versions.map((r) => ({
              key: r.version, label: r.version, value: Math.max(0, r.people), display: people(r.people, o.small),
            }))} empty="No version data yet: the nightly count hasn't run for this range" />
            {o.versions_day && <p className="text-xs muted mt-2">People on each version on {day(o.versions_day)}.</p>}
          </Card>
        </div>
        <h2 className="eyebrow mt-5 mb-3 px-1">Audience</h2>
        <Audience days={days} />
      </More>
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
      <span className="inline-block size-2 rounded-sm" style={{ background: SERIES_FOR(theme)[p] }} aria-hidden />
      {PLATFORM_LABEL[p]}
    </span>
  );
}

function ActiveChart({ o, data }: { o: O; data: Record<string, string | number | null>[] }) {
  const theme = useTheme();
  const colors = SERIES_FOR(theme);
  const all = o.range.platform === "all";
  const series = all
    ? PLATFORMS.map((p) => ({ key: `by_${p}`, name: PLATFORM_LABEL[p], color: colors[p] }))
    : [{ key: "active", name: PLATFORM_LABEL[o.range.platform as Platform], color: colors[o.range.platform as Platform] }];
  const hasData = data.some((r) => series.some((l) => r[l.key] !== null));
  const last = [...data].reverse().find((r) => series.some((l) => r[l.key] !== null));
  const [table, setTable] = useState(false);
  return (
    <Card title={all ? "People a day, by platform" : "People a day"}
      action={<button className="btn btn-ghost btn-xs" onClick={() => setTable(!table)}>{table ? "Show chart" : "Show table"}</button>}>
      <div className="flex flex-wrap items-center gap-4 mb-2 text-xs">
        {series.map((l) => (
          <span key={l.key} className="inline-flex items-center gap-2">
            <span className="inline-block size-2.5 rounded-sm" style={{ background: l.color }} aria-hidden />
            {l.name}{last && <span className="muted tabular-nums">{num(last[l.key] as number | null)}</span>}
          </span>
        ))}
        {all && <span className="muted">Stacked: the top edge is everyone</span>}
      </div>
      {table ? (
        <div className="overflow-x-auto max-h-64">
          <table className="table table-xs">
            <thead><tr><th>Day</th>{series.map((l) => <th key={l.key} className="text-right">{l.name}</th>)}<th className="text-right">Events</th></tr></thead>
            <tbody>{data.map((r) => (
              <tr key={String(r.day)}><td>{r.label}</td>{series.map((l) => (
                <td key={l.key} className="text-right tabular-nums">{num(r[l.key] as number | null)}</td>
              ))}<td className="text-right tabular-nums">{num(r.events as number)}</td></tr>
            ))}</tbody>
          </table>
        </div>
      ) : !hasData ? (
        <div className="h-[240px] grid place-items-center muted text-sm border hairline rounded-box">
          No daily counts yet. They appear after the first nightly count.
        </div>
      ) : (
        <StackedArea data={data} series={series} />
      )}
    </Card>
  );
}

/** What is in Community right now (not usage): totals, how much is demo data, and the most followed communities. */
function ContentNow() {
  const q = useQuery({ queryKey: ["content"], queryFn: () => get<Content>("/content") });
  if (q.isLoading) return <Card title="Community now"><Loading /></Card>;
  if (q.error) return <ErrorBox error={q.error} />;
  const t = q.data!.totals;
  return (
    <Card title="Community now">
      <div className="grid grid-cols-3 sm:grid-cols-5 gap-3">
        <Stat label="Communities" value={num(t.communities)} hint={t.demo_communities ? `${num(t.demo_communities)} demo` : undefined} />
        <Stat label="Posts" value={num(t.publications)} hint={t.demo_publications ? `${num(t.demo_publications)} demo` : undefined} />
        <Stat label="Follows" value={num(t.follows)} />
        <Stat label="Saves" value={num(t.saves)} />
        <Stat label="Reactions" value={num(t.reactions)} />
      </div>
      <h3 className="text-xs muted mt-4 mb-1">Most followed</h3>
      <Ranked valueLabel="Followers" rows={q.data!.top.slice(0, 5).map((c) => ({
        key: c.id, label: <>{c.name}{c.demo && <span className="muted"> · demo</span>}</>, value: c.followers, display: num(c.followers),
      }))} empty="No communities yet" />
      {!!t.demo_publications && <p className="text-xs muted mt-2">Demo data is loaded. Manage it on the <a className="link" href="#/demo">Demo data</a> page.</p>}
    </Card>
  );
}
