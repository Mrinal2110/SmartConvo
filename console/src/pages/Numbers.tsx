import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { Bars, DayBars } from "../components/plots";
import { Head, Loaded, Seg } from "../components/ui";
import { get } from "../lib/api";
import { change, day, eventLabel, num, pct, people, PLATFORM_LABEL } from "../lib/format";
import type { Audience, Content, Overview, Platform } from "../lib/types";

export function Numbers() {
  const [days, setDays] = useState(30);
  const [platform, setPlatform] = useState<"all" | Platform>("all");
  const q = useQuery({ queryKey: ["overview", days, platform], queryFn: () => get<Overview>(`/overview?days=${days}&platform=${platform}`), placeholderData: keepPreviousData });
  const a = useQuery({ queryKey: ["audience", days], queryFn: () => get<Audience>(`/audience?days=${days}`), placeholderData: keepPreviousData });
  return (
    <>
      <Head title="Numbers" sub="Counted only from people who share usage. Never who, only how many.">
        <Seg label="Kind of phone or computer" value={platform} onChange={setPlatform} options={[["all", "All"], ["android", "Android"], ["ios", "iOS"], ["windows", "Windows"]]} />
        <Seg label="Range" value={days} onChange={setDays} options={[[7, "7 days"], [30, "30 days"], [90, "90 days"]]} />
      </Head>
      <Loaded q={q}>{q.data && <Body o={q.data} a={a.data} />}</Loaded>
    </>
  );
}

function versus(cur: number | null, prev: number | null) {
  const c = change(cur, prev);
  return !c ? "Nothing before to compare" : c.dir === "flat" ? "Same as before" : `${c.dir === "up" ? "Up" : "Down"} ${c.text.replace(/^[+-]/, "")} on before`;
}

function Body({ o, a }: { o: Overview; a?: Audience }) {
  const h = o.headline;
  const n = (k: string) => o.outcomes.find((r) => r.name === k)?.count ?? 0;
  const ends = [
    { name: "Answered", value: n("question_answered") + n("question_calculated") }, { name: "Asked back", value: n("question_clarification") },
    { name: "Not found", value: n("question_missing") + n("question_unsupported") + n("question_conflicting") },
  ].sort((x, y) => y.value - x.value);
  const all = ends.reduce((t, e) => t + e.value, 0);
  const c = o.community;
  const active = o.series.map((r) => ({ day: r.day, value: r.active }));
  const top = Math.max(0, ...active.map((r) => r.value ?? 0));
  const shares = Object.values(h.opted_in).reduce((t, x) => t + (x ?? 0), 0);
  return (
    <>
      <dl className="big num">
        <div><dt>People a day</dt><dd>{h.active_avg === null ? "–" : num(Math.round(h.active_avg))}</dd><span>{versus(h.active_avg, h.active_avg_prev)}</span></div>
        <div><dt>Questions</dt><dd>{num(h.questions)}</dd><span>{versus(h.questions, h.questions_prev)}</span></div>
        <div><dt>Answered</dt><dd>{h.found_rate === null ? "–" : pct(Math.round(h.found_rate * 100) / 100)}</dd><span>{h.found_rate_prev === null ? "Nothing before to compare" : `${pct(Math.round(h.found_rate_prev * 100) / 100)} before`}</span></div>
        <div><dt>New accounts</dt><dd>{num(a?.accounts.new_in_range)}</dd><span>{a ? `${num(a.accounts.total)} in all` : "Counting"}</span></div>
      </dl>
      <section><DayBars title="People a day" note={top ? `Highest ${num(top)}` : "The first count comes tonight"} unit="people" data={active} /></section>
      <section className="two">
        <div><h2 style={{ marginBottom: 8 }}>How questions ended</h2><Bars rows={all ? ends.map((e) => ({ ...e, text: pct(Math.round(e.value / all * 100) / 100) })) : []} empty="No questions in these days." /></div>
        <div><h2 style={{ marginBottom: 8 }}>In Community</h2><Bars rows={[["publication_open", "Posts opened"], ["community_follow", "Follows"], ["note_sent", "Questions"], ["note_replied", "Answers"], ["publication_publish", "New posts"], ["community_create", "New communities"]].map(([k, name]) => ({ name: name!, value: c[k!] ?? 0 }))} /></div>
        <MySpace />
        <div><h2 style={{ marginBottom: 8 }}>App version</h2><Bars rows={o.versions.map((v) => ({ name: v.version.replace(/^(\w+)/, (p) => PLATFORM_LABEL[p as Platform] ?? p), value: v.people, text: v.people < 0 ? `under ${o.small}` : num(v.people) }))} empty="No versions counted yet." />
          {o.versions_day && <p className="meta" style={{ marginTop: 8 }}>People on {day(o.versions_day)}.</p>}</div>
        {a && <Who a={a} />}
      </section>
      <details className="fine" style={{ marginTop: 44 }}><summary>Everything counted <span className="meta">{o.events.length}</span></summary>
        <table className="num" style={{ marginBottom: 16 }}><thead><tr><th>What happened</th><th className="n">These days</th><th className="n">Before</th></tr></thead>
          <tbody>{o.events.map((e) => <tr key={e.name}><td>{eventLabel(e.name)}</td><td className="n">{num(e.count)}</td><td className="n">{num(e.prev)}</td></tr>)}</tbody></table></details>
      <p className="meta" style={{ marginTop: 16 }}>{num(shares)} accounts share usage. Groups under {o.small} people are never shown as a number. Days are in UTC, and today fills in tomorrow.
        {import.meta.env.VITE_GA4_URL && <> <a className="link" href={import.meta.env.VITE_GA4_URL} target="_blank" rel="noopener noreferrer">Open Google Analytics</a></>}</p>
    </>
  );
}

function MySpace() {
  const q = useQuery({ queryKey: ["content"], queryFn: () => get<Content>("/content") });
  const s = q.data?.totals.space;
  if (!s) return null;
  const short = new Intl.NumberFormat("en", { notation: "compact", maximumFractionDigits: 1 });
  return (
    <div><h2 style={{ marginBottom: 8 }}>In My Space</h2>
      <ul className="state num">{(["files", "pages", "words", "pictures", "tables", "topics"] as const).map((k) => <li key={k}><span>{k[0]!.toUpperCase() + k.slice(1)}</span><b title={num(s[k])}>{s[k] < 100_000 ? num(s[k]) : short.format(s[k])}</b></li>)}</ul>
      <p className="meta" style={{ marginTop: 8 }}>All time. Totals only, never names or text.</p></div>
  );
}

function Who({ a }: { a: Audience }) {
  const q = a.questions_per_person, g = a.ga4;
  return (
    <>
      <div><h2 style={{ marginBottom: 8 }}>Questions each person asked</h2>
        <Bars rows={q.buckets.map((b) => ({ name: b.label, value: b.people, text: people(b.people, a.small) }))} empty={`Shown once ${a.small} people have asked something.`} /></div>
      <div><h2 style={{ marginBottom: 8 }}>Countries</h2>
        {g.connected ? <><Bars rows={g.countries.map((c) => ({ name: c.country, value: c.people }))} />
          {g.minutes_per_person !== null && <p className="meta" style={{ marginTop: 8 }}>{g.minutes_per_person} minutes a person.</p>}</> : <p className="meta">Google Analytics isn’t connected yet. Cities are on the QR codes page.</p>}</div>
    </>
  );
}
