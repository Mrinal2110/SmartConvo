// How full Google's free amounts are, what a crowd would cost, and how fast the server answers. Admins only.
import { ChevronRight } from "lucide-react";
import { useState } from "react";
import { Drawer, Head, KV, Loaded, Meter, Seg } from "../components/ui";
import { type CapRow, crowd, type Guess, secs, useCapacity, useSpeed, wait } from "../lib/capacity";
import { useRoom } from "../lib/desk";
import { big, num } from "../lib/format";
import type { Settings } from "../lib/types";
import { useSettings } from "./Controls";
import { app } from "../lib/brand";

const PROJECT = import.meta.env.VITE_PROJECT ?? "PROJECT";
const COMMAND = `gcloud services enable monitoring.googleapis.com --project ${PROJECT} && gcloud projects add-iam-policy-binding ${PROJECT} --member serviceAccount:folenzo-admin@${PROJECT}.iam.gserviceaccount.com --role roles/monitoring.viewer --condition None`;

/** Google's counts need one yes from the project's owner. */
function Connect() {
  return (
    <div className="todo">
      <h3>Google’s counts aren’t connected yet</h3>
      <p className="sub">Until then only files and people can be counted, and nothing here is a guess. To connect: <a className="link" href={`https://shell.cloud.google.com/?project=${PROJECT}&show=terminal`} target="_blank" rel="noopener noreferrer">open Google’s Cloud Shell</a> with the account that owns {app()}, paste this line and press Enter. It only lets the panel read counts.</p>
      <code>{COMMAND}</code>
    </div>
  );
}

export function Caps() {
  const { open } = useRoom();
  const [own, setOwn] = useState(false);
  const q = useCapacity(), s = useSettings();
  const L = q.data?.rows ?? [], known = L.filter((r) => r.full !== null), top = known[0];
  return (
    <>
      <Head title="Caps" sub={own ? `Limits ${app()} puts on itself. People can’t go past them.` : `How full each free amount from Google is. Passing one doesn’t stop ${app()}. Google starts charging for the extra.`}>
        <Seg label="Which caps" value={own ? "own" : "google"} onChange={(v) => setOwn(v === "own")} options={[["google", "Google’s free amounts"], ["own", "Limits you set"]]} />
      </Head>
      {own ? <Loaded q={s}>{s.data && <Own s={s.data} />}</Loaded> : <Loaded q={q}>{q.data && <>
        {!q.data.data.connected && <Connect />}
        {top && <p className="lead">Fullest now: <mark>{top.name}</mark>, {top.full! < 1 ? "under 1" : Math.round(top.full!)}% used. {top.full! >= 100 ? "Google now charges for the extra." : top.full! >= 70 ? "Open it to see what helps." : "Nothing to buy yet."}</p>}
        <ul className="caps">{L.map((c) => (
          <li key={c.key}><button className="cap" onClick={() => open({ kind: "cap", item: c })}>
            <div><h3>{c.name}</h3><em>{c.what}</em></div>
            <div className="use num"><div className="u"><span>{c.used === null ? "Not counted yet" : c.show(c.used)}</span><span className="meta">of {c.show(c.cap)} {c.per}</span></div>{c.full === null ? <Meter full={0} /> : <Meter full={c.full} />}</div>
            <span className="w meta">{c.when}</span><ChevronRight className="i" /></button></li>
        ))}</ul>
        <p className="meta" style={{ marginTop: 12 }}>On the right: when it fills at the pace so far. Free amounts and prices are from Google’s own pages, looked up 23 December 2026, in US dollars. Google counts its days and months in Pacific time.</p>
      </>}</Loaded>}
    </>
  );
}

function Own({ s }: { s: Settings }) {
  const m = s.moderation, both = (k: string) => `New accounts ${num(m.limits_new[k])}, others ${num(m.limits_old[k])}`;
  const rows: [string, string, string | null][] = [
    ["Posts a day", both("publication"), "posts-rules?at=moderation.limits_old.publication"], ["Comments a day", both("comment"), "posts-rules?at=moderation.limits_old.comment"], ["Reports a day", both("report"), "reports-rules?at=moderation.limits_old.report"], ["Questions to makers a day", both("note"), "posts-rules?at=moderation.limits_old.note"],
    ["Communities per person", `${num(m.communities_total)} for one account, in all`, "communities?at=moderation.communities_total"], ["Posts before giving details", `${num(s.access.preview_posts)} posts`, "people-rules?at=access.preview_posts"],
    ["Size of a file", "25 MB, and up to 5 files in a post", null], ["Phones answered at once", "20. Others wait a moment. Raising it is free until it is used", null],
  ];
  return <>
    <ul className="caps">{rows.map(([name, text, change]) => (
      <li key={name}><div className="cap own-cap"><div><h3>{name}</h3><em>{text}</em></div><span className="w">{change ? <a className="link" href={`#${change}`}>Change</a> : <span className="meta">In the server</span>}</span></div></li>
    ))}</ul>
    <p className="meta" style={{ marginTop: 12 }}>How many people reached a limit isn’t counted yet.</p>
  </>;
}

export function CapDrawer({ c, onClose }: { c: CapRow; onClose: () => void }) {
  return (
    <Drawer title={c.name} sub={c.what} onClose={onClose}>
      <div className="cap" style={{ display: "block", border: 0, padding: 0, minHeight: 0 }}><div className="u num"><span>{c.used === null ? "Not counted yet" : `${c.show(c.used)} used`}</span><span>{c.show(c.cap)} free {c.per}</span></div><Meter full={c.full ?? 0} /></div>
      <KV rows={[!!c.when && ["At this pace", c.when === "Full" ? "It is full" : c.when], ["After that", c.then], ["To buy", "Nothing. Google adds the extra to the monthly bill by itself."],
        ["Counted", c.key === "mau" || c.key === "store" ? `By ${app()}` : "By Google"]]} />
      <div><h3 style={{ marginBottom: 8 }}>To make it last longer</h3><ul className="steps" style={{ listStyle: "disc" }}>{c.tips.map((t) => <li key={t}>{t}</li>)}</ul></div>
      <p><a className="link" href={c.url} target="_blank" rel="noopener noreferrer">Google’s price page</a></p>
    </Drawer>
  );
}

const usd = (n: number) => (n === 0 ? "Free" : n < 1 ? "Under $1" : `$${num(Math.round(n))}`);

export function Crowd() {
  const [g, setG] = useState<Guess>({ people: 1000, opens: 8, mb: 4, posts: 12 });
  const { rows, total, over, most } = crowd(g), first = rows[0]!;
  const slide = (key: keyof Guess, name: string, lo: number, hi: number, value: number, text: string, take: (v: number) => number) => (
    <label key={key}><span>{name}<output className="num">{text}</output></span>
      <input type="range" min={lo} max={hi} value={value} aria-valuetext={text} style={{ "--p": `${(value - lo) / (hi - lo) * 100}%` } as React.CSSProperties} onChange={(e) => setG({ ...g, [key]: take(Number(e.target.value)) })} /></label>
  );
  return (
    <>
      <Head title="If more people come" sub="Move the first slider to see which cap fills first and what a month would cost." />
      <div className="crowd">
        <div>
          {slide("people", `People using ${app()} each day`, 100, 500, Math.round(Math.log10(g.people) * 100), num(g.people), (v) => { const n = 10 ** (v / 100), step = 10 ** Math.max(0, Math.floor(v / 100) - 1); return Math.round(n / step) * step; })}
          <div className="pre">{[100, 1000, 10000, 100000].map((n) => <button key={n} onClick={() => setG({ ...g, people: n })}>{n.toLocaleString("en-IN")}</button>)}</div>
          {slide("opens", "Files each one opens", 1, 40, g.opens, num(g.opens), (v) => v)}
          {slide("mb", "Size of a file", 1, 25, g.mb, `${g.mb} MB`, (v) => v)}
          {slide("posts", "New posts for every 100 people", 1, 50, g.posts, num(g.posts), (v) => v)}
        </div>
        <div>
          <div className="out num" aria-live="polite"><div><span className="meta">A month</span><b>{total >= 1 && "About "}{usd(total)}</b></div><div><span className="meta">Free amounts passed</span><b>{over.length} of {rows.length}</b></div></div>
          <p style={{ marginBottom: 10 }}>{!over.length ? `Everything is still free. ${first.name} fills first, at about ${big(first.upTo)} people a day${first.key === "store" ? " for a year" : ""}.`
            : total < 1 ? "A few free amounts are passed, but the extra costs almost nothing." : <>Most of it is <mark>{most.name.toLowerCase()}</mark>. There is no plan to subscribe to. Google charges only for what is used.</>}</p>
          <ul className="caps">{rows.map((c) => (
            <li key={c.key}><div className="cap crowd-cap"><h3>{c.name}</h3><div className="use"><div className="u num" style={{ marginBottom: 3 }}><span className="meta">Free up to {big(c.upTo)} people a day{c.key === "store" ? ", after a year" : ""}</span></div><Meter full={c.extra ? 100 : Math.min(69, c.used / c.cap * 100)} /></div>
              <span className="w num">{c.extra ? usd(c.usd) : <span className="meta">Free</span>}</span></div></li>
          ))}</ul>
        </div>
      </div>
      <p className="meta" style={{ marginTop: 14 }}>An estimate, not a quote. The prices are Google’s, in US dollars. How much one person uses is a guess from how the app loads posts, until real people use it.</p>
    </>
  );
}

export function Speed() {
  const [days, setDays] = useState(7);
  const q = useSpeed(days), s = q.data, w = s && s.usual !== null ? wait(s) : null;
  const at = (t: string) => new Date(t).toLocaleString("en-GB", days === 1 ? { hour: "numeric", hour12: true } : { day: "numeric", month: "short" });
  return (
    <>
      <Head title="Speed" sub="How long the server takes to answer the app.">
        <Seg label="Range" value={days} onChange={setDays} options={[[1, "Today"], [7, "7 days"], [30, "30 days"]]} />
      </Head>
      <Loaded q={q}>{s && <>
        {!s.connected ? <Connect /> : !w ? <p className="lead">Nobody used the app in these days, so there is nothing to time.</p> : <>
          <p className="lead">{w.good ? "The server is quick." : <><mark>The server is slow.</mark> People feel anything over a second.</>} It usually answers in {w.usual}, and 1 in 20 answers takes {w.slow} or more.</p>
          <section><div className="sh"><h2>Does a crowd slow it down?</h2></div>
            <Plot title="Calls from phones" unit="calls" data={s.steps.map((x) => ({ at: at(x.at), value: x.calls, text: num(x.calls) }))} />
            <Plot title="Usual wait for an answer" unit="" data={s.steps.map((x) => ({ at: at(x.at), value: x.usual ?? 0, text: x.usual === null ? "no calls" : secs(x.usual) }))} />
            {s.steps.length > 0 && <div className="ax meta"><span>{at(s.steps[0]!.at)}</span><span>{at(s.steps.at(-1)!.at)}</span></div>}
          </section></>}
        <section><h2 style={{ marginBottom: 8 }}>What isn’t measured</h2>
          <p className="sub">The whole wait after a tap, for each thing people do: opening Home, opening a file, signing in. That part happens on the phone and needs a small addition to the app, only for people who share usage.</p></section>
      </>}</Loaded>
    </>
  );
}

function Plot({ title, unit, data }: { title: string; unit: string; data: { at: string; value: number; text: string }[] }) {
  const top = data.reduce((a, b) => (b.value > a.value ? b : a), { at: "", value: 0, text: "" });
  const [seen, see] = useState<number | null>(null);
  const say = (d: { at: string; text: string }) => `${d.at}: ${d.text}${unit && ` ${unit}`}`;
  return (
    <div className="pl"><div className="sh"><h3>{title}</h3><span className="meta num">{seen !== null && data[seen] ? say(data[seen]) : top.value ? `Most ${top.text}${unit && ` ${unit}`}, ${top.at}` : ""}</span></div>
      <div className="plot" onPointerLeave={() => see(null)}>{data.map((d, i) => <button key={i} aria-label={say(d)} onPointerEnter={() => see(i)} onFocus={() => see(i)} onBlur={() => see(null)}><i style={{ height: `${top.value ? d.value / top.value * 100 : 0}%` }} /></button>)}</div></div>
  );
}
