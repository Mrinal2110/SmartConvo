// Who uses dore: accounts and sign-ups, questions per person (a spread, never per person), countries and
// time in app from Firebase Analytics. The server folds any group under `small` people away.
import { useQuery } from "@tanstack/react-query";
import { Bar, BarChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from "recharts";
import { get, qs } from "../lib/api";
import { day, num, people } from "../lib/format";
import type { Audience as A } from "../lib/types";
import { Ranked } from "./Ranked";
import { Card, ErrorBox, Loading, Stat } from "./ui";

export function Audience({ days }: { days: number }) {
  const q = useQuery({ queryKey: ["audience", days], queryFn: () => get<A>(`/audience${qs({ days })}`) });
  if (q.isLoading) return <Loading label="Counting people" />;
  if (q.error) return <ErrorBox error={q.error} />;
  const a = q.data!;
  const qp = a.questions_per_person;
  const g = a.ga4;
  return (
    <div className="grid gap-3">
      <Card title="People">
        <div className="grid grid-cols-2 lg:grid-cols-4 gap-6">
          <Stat lead label="Accounts" value={num(a.accounts.total)} hint={`${num(a.accounts.disabled)} disabled`} />
          <Stat label={`New in ${a.days} days`} value={num(a.accounts.new_in_range)} />
          <Stat label="Minutes in app per person" value={g.connected && g.minutes_per_person !== null ? String(g.minutes_per_person) : "–"}
            hint={g.connected ? `${num(g.sessions)} sessions, ${g.minutes_per_session ?? "–"} min each` : "From Firebase Analytics"} />
          <Stat label="Questions per person" value={qp.median === null ? "–" : String(qp.median)}
            hint={qp.average === null ? "Needs 5 or more people" : `Median; average ${qp.average}`} />
        </div>
        <figure className="mt-6" aria-label="Sign-ups per day">
          <figcaption className="eyebrow mb-2">Sign-ups per day</figcaption>
          <div className="h-[180px]">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart data={a.accounts.signups.map((r) => ({ ...r, label: day(r.day) }))} margin={{ top: 4, right: 8, bottom: 0, left: -20 }}>
                <XAxis dataKey="label" tickLine={false} axisLine={false} minTickGap={32} tick={{ fontSize: 12, fill: "var(--dore-ink-muted)" }} />
                <YAxis allowDecimals={false} tickLine={false} axisLine={false} width={40} tick={{ fontSize: 12, fill: "var(--dore-ink-muted)" }} />
                <Tooltip cursor={{ fill: "var(--dore-hairline)" }} />
                <Bar dataKey="count" name="Sign-ups" fill="var(--color-accent)" radius={[3, 3, 0, 0]} isAnimationActive={false} />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </figure>
      </Card>
      <div className="grid lg:grid-cols-2 gap-3">
        <Card title="Questions per person">
          <Ranked valueLabel="People" rows={qp.buckets.map((b) => ({
            key: b.label, label: `${b.label} questions`, value: Math.max(0, b.people), display: people(b.people, a.small),
          }))} empty={qp.people === 0 ? "No questions in this range" : "Shown once 5 or more people have asked"} />
          <p className="text-xs muted mt-3">Opt-in people only, counted without names: the app promises anonymous stats.</p>
        </Card>
        <Card title="Countries">
          {g.connected ? (
            <Ranked valueLabel="People" rows={g.countries.map((c) => ({ key: c.country, label: c.country, value: c.people, display: num(c.people) }))}
              empty="No visits in this range" />
          ) : (
            <p className="text-sm muted">
              {g.reason === "no_export"
                ? "Not connected yet. In Firebase: Project settings > Integrations > BigQuery > Link, with Google Analytics turned on. Numbers appear the day after."
                : g.reason === "no_access"
                  ? "BigQuery refused access or has no data yet. Run cloud/deploy/setup-gcp.sh once more, then check back tomorrow."
                  : "Not connected yet."}
            </p>
          )}
          <p className="text-xs muted mt-3">From Firebase Analytics, for people who opted in. Countries under {a.small} people are grouped as Other.</p>
        </Card>
      </div>
    </div>
  );
}
