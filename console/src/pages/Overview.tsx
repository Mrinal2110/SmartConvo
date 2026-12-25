// The first page: how much there is of everything, on one screen. Everything on it opens what it counts.
import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { Card, Days, Donut, type Part, Rows, Tile, Tiles, Tree } from "../components/charts";
import { Head, Loaded, Seg } from "../components/ui";
import { get } from "../lib/api";
import { useRoom } from "../lib/desk";
import { num, plural, when } from "../lib/format";
import { ALL, postsAt, RANGES, typeParts, useCommunityStats, usePostStats, useTagStats } from "../lib/stats";
import { type Audience, COMMUNITY_KINDS } from "../lib/types";
import { KINDS, ORDER, reasonName, useWaiting } from "./Waiting";

const go = (to: string) => { location.hash = to; };

export function Overview() {
  const { admin } = useRoom();
  const [days, setDays] = useState<number>(30);
  const posts = usePostStats({ ...ALL, days }), tags = useTagStats().data, groups = useCommunityStats().data, waiting = useWaiting();
  const people = useQuery({ queryKey: ["audience", 30], queryFn: () => get<Audience>("/audience?days=30") }).data?.accounts;
  const p = posts.data, made = p?.days.reduce((t, d) => t + d.count, 0) ?? 0, late = waiting.items.filter((w) => w.due).length;
  const reasons = new Map<string, number>();
  for (const w of waiting.items) if (w.kind === "report") reasons.set(w.reason, (reasons.get(w.reason) ?? 0) + 1);
  const flagged: Part[] = [...ORDER.filter((k) => k !== "report").map((k) => ({ key: k, name: KINDS[k][0], value: waiting.items.filter((w) => w.kind === k).length })),
    ...[...reasons].map(([r, n]) => ({ key: "report", name: `Reported: ${reasonName(r).toLowerCase()}`, value: n }))].filter((x) => x.value).sort((a, b) => b.value - a.value);
  return (
    <>
      <Head title="Overview" sub={p ? `Click any number or chart to see what is behind it. Counted ${when(p.at)}.` : "Counting"}>
        <Seg label="Range" value={days} onChange={setDays} options={RANGES} /></Head>
      <Tiles>
        <Tile name="Waiting for you" value={waiting.ready ? waiting.items.length : null} hot sub={late ? `${late} with a time limit` : waiting.items.length ? "Reports, files, requests" : "You are up to date"} to="waiting" />
        <Tile name="Posts" value={p?.total} before={null} sub={p && `${num(made)} new`} to="posts" spark={p?.days.map((d) => d.count)} />
        <Tile name="People" value={people?.total} sub={people && `${num(people.new_in_range)} new in 30 days`} to={admin ? "find" : "numbers"} spark={people?.signups.map((d) => d.count)} />
        <Tile name="Communities" value={groups?.total} sub={groups && plural(groups.follows, "subscription")} to="communities" />
        <Tile name="Hashtags in use" value={tags?.used} sub={tags && `in ${plural(tags.groups.length, "group")}`} to="hashtags" />
      </Tiles>
      <Loaded q={posts}>{p && <div className="cards">
        <Card title="New posts" note={`${num(made)} in ${RANGES.find(([n]) => n === days)![1]}, ${num(p.before)} before`} wide>
          <Days steps={p.days} unit="posts" onPick={(s) => go(postsAt({ first: s.first, last: s.last, days }))} /></Card>
        <Card title="Kinds of post"><Donut parts={typeParts(p)} unit="posts" onPick={(k) => go(postsAt({ type: k as "pdf" }))} /></Card>
        <Card title="Hashtags by group" note="A bigger box has more posts" wide>
          <Tree parts={tags?.groups.map((g) => ({ key: g.name, name: g.name, value: g.uses })) ?? []} unit="posts" high={250} onPick={(k) => go(`hashtags?group=${encodeURIComponent(k)}`)} /></Card>
        <Card title="Waiting, by reason"><Rows parts={flagged.slice(0, 7).map((x, i) => ({ ...x, key: `${x.key}:${i}` }))} onPick={(k) => go(`waiting?kind=${k.split(":")[0]}`)} empty="Nothing is waiting." /></Card>
        <Card title="Posts by state" note="All posts ever made"><Rows parts={STATES.map(([key, name]) => ({ key, name, value: p.states[key] }))} onPick={(k) => go(postsAt({ status: k as "hidden" }))} /></Card>
        <Card title="Communities by kind"><Rows parts={(groups?.kinds ?? []).filter((k) => k.count).sort((a, b) => b.count - a.count).slice(0, 6).map((k) => ({ key: k.kind, name: COMMUNITY_KINDS[k.kind], value: k.count }))} onPick={(k) => go(`communities?kind=${k}`)} /></Card>
        <Card title="Top hashtags"><Rows parts={p.hashtags.slice(0, 6).map((t) => ({ key: t.tag, name: `#${t.tag}`, value: t.count }))} onPick={(k) => go(postsAt({ hashtag: k }))} /></Card>
      </div>}</Loaded>
    </>
  );
}
export const STATES = [["ready", "Up"], ["waiting", "Waiting"], ["hidden", "Hidden"], ["removed", "Removed"]] as const;
