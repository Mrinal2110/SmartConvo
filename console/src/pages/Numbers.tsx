// Three short pages of counts: people, what they do, and My Space. Only from people who share usage.
import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { Bars, DayBars } from "../components/plots";
import { Head, Loaded, Seg } from "../components/ui";
import { get } from "../lib/api";
import { change, day, num, PLATFORM_LABEL } from "../lib/format";
import type { Audience, Content, Overview, Platform } from "../lib/types";

const RANGES = [[7, "7 days"], [30, "30 days"], [90, "90 days"]] as const;
const useOverview = (days: number) => useQuery({ queryKey: ["overview", days], queryFn: () => get<Overview>(`/overview?days=${days}&platform=all`), placeholderData: keepPreviousData });
const useContent = () => useQuery({ queryKey: ["content"], queryFn: () => get<Content>("/content") });

function versus(cur: number | null, prev: number | null) {
  const c = change(cur, prev);
  return !c ? "Nothing before to compare" : c.dir === "flat" ? "Same as before" : `${c.dir === "up" ? "Up" : "Down"} ${c.text.replace(/^[+-]/, "")} on before`;
}

export function Numbers() {
  const [days, setDays] = useState(30);
  const q = useOverview(days), content = useContent().data;
  const a = useQuery({ queryKey: ["audience", days], queryFn: () => get<Audience>(`/audience?days=${days}`), placeholderData: keepPreviousData }).data;
  const o = q.data, h = o?.headline, active = o?.series.map((r) => ({ day: r.day, value: r.active })) ?? [], top = Math.max(0, ...active.map((r) => r.value ?? 0));
  const count = (name: string) => o?.events.find((e) => e.name === name);
  const shares = Object.values(h?.opted_in ?? {}).reduce((t, x) => t + (x ?? 0), 0);
  return (
    <>
      <Head title="Numbers" sub="Counted only from people who share usage. Never who, only how many."><Seg label="Range" value={days} onChange={setDays} options={RANGES} /></Head>
      <Loaded q={q}>{h && <>
        <dl className="big num" style={{ marginBottom: 24 }}>
          <div><dt>People a day</dt><dd>{h.active_avg === null ? "–" : num(Math.round(h.active_avg))}</dd><span>{versus(h.active_avg, h.active_avg_prev)}</span></div>
          <div><dt>Accounts</dt><dd>{num(a?.accounts.total)}</dd><span>{a ? `${num(a.accounts.new_in_range)} new in these days` : "Counting"}</span></div>
          <div><dt>Posts opened</dt><dd>{num(count("publication_open")?.count ?? 0)}</dd><span>{versus(count("publication_open")?.count ?? 0, count("publication_open")?.prev ?? 0)}</span></div>
          <div><dt>New posts</dt><dd>{num(count("publication_publish")?.count ?? 0)}</dd><span>{content ? `${num(content.totals.publications)} in all` : "Counting"}</span></div>
        </dl>
        <section><DayBars title="People a day" note={top ? `Highest ${num(top)}` : "The first count comes tonight"} unit="people" data={active} /></section>
        <p className="meta" style={{ marginTop: 16 }}>{num(shares)} {shares === 1 ? "account shares" : "accounts share"} usage. Fewer than {o!.small} people is never shown as a number. Days are in UTC, and today fills in tomorrow.</p>
      </>}</Loaded>
    </>
  );
}

const DID = [["publication_open", "Posts opened"], ["community_open", "Communities opened"], ["community_follow", "New subscriptions"], ["publication_publish", "New posts"],
  ["community_create", "New communities"], ["note_sent", "Questions to makers"], ["note_replied", "Answers from makers"]] as const;

export function Doing() {
  const [days, setDays] = useState(30);
  const q = useOverview(days), o = q.data;
  return (
    <>
      <Head title="What they do" sub="How often each thing happened in these days."><Seg label="Range" value={days} onChange={setDays} options={RANGES} /></Head>
      <Loaded q={q}>{o && <section className="two">
        <div><h2 style={{ marginBottom: 8 }}>On Home and in Community</h2><Bars rows={DID.map(([k, name]) => ({ name, value: o.events.find((e) => e.name === k)?.count ?? 0 }))} /></div>
        <div><h2 style={{ marginBottom: 8 }}>App version</h2><Bars rows={o.versions.map((v) => ({ name: v.version.replace(/^(\w+)/, (p) => PLATFORM_LABEL[p as Platform] ?? p), value: v.people, text: v.people < 0 ? `under ${o.small}` : num(v.people) }))} empty="No versions counted yet." />
          <p className="meta" style={{ marginTop: 8 }}>{o.versions_day && `People on ${day(o.versions_day)}. `}Fewer than {o.small} people is never shown as a number.</p></div>
      </section>}</Loaded>
    </>
  );
}

export function Space() {
  const q = useContent(), s = q.data?.totals.space, short = new Intl.NumberFormat("en", { notation: "compact", maximumFractionDigits: 1, compactDisplay: "long" });
  return (
    <>
      <Head title="My Space" sub="These files stay on people’s phones, so they use none of your caps. Totals only, never names or text." />
      <Loaded q={q}>{s ? <ul className="state num" style={{ maxWidth: 420 }}>{(["files", "pages", "words", "pictures", "tables", "topics"] as const).map((k) => <li key={k}><span>{k[0]!.toUpperCase() + k.slice(1)}</span><b title={num(s[k])}>{s[k] < 1e6 ? num(s[k]) : short.format(s[k])}</b></li>)}</ul>
        : <p className="meta">Nothing counted yet.</p>}</Loaded>
    </>
  );
}
