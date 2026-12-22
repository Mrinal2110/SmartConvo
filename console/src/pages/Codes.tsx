// The two install QR codes: one gives Community, one doesn't. Anyone may pass them on; this page shows how they spread.
import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { renderSVG } from "uqr";
import { DayBars } from "../components/plots";
import { Empty, Head, Loaded, Seg, Switch, useDesk } from "../components/ui";
import { get, post, put } from "../lib/api";
import { useRoom } from "../lib/desk";
import { num } from "../lib/format";
import type { CameBy, Installs } from "../lib/types";

const CODES: { id: CameBy; name: string; about: string; file: string }[] = [
  { id: "community", name: "With Community", about: "Whoever installs with it gets Community.", file: "dore-with-community" },
  { id: "plain", name: "Without Community", about: "Home and My Space. They don’t see Community at all.", file: "dore-without-community" },
];
const PLACES = 8;

export function Codes() {
  const [days, setDays] = useState(30);
  const q = useQuery({ queryKey: ["installs", days], queryFn: () => get<Installs>(`/installs?days=${days}`), placeholderData: keepPreviousData });
  const d = q.data;
  const max = Math.max(1, ...(d?.series ?? []).flatMap((r) => [r.plain, r.community]));
  return (
    <>
      <Head title="QR codes" sub="Two codes to install dore. People can pass them on, and you can see here how far each one goes.">
        <Seg label="Range" value={days} onChange={setDays} options={[[7, "7 days"], [30, "30 days"], [90, "90 days"]]} />
      </Head>
      <Loaded q={q}>{d && <>
        <div className="codes">{CODES.map((c) => <CodeCard key={c.id} c={c} d={d} days={days} />)}</div>
        <section className="two">{CODES.map((c) => (
          <DayBars key={c.id} title={c.name} note={`New people a day, most ${num(Math.max(0, ...d.series.map((r) => r[c.id])))}`} unit="people" max={max} data={d.series.map((r) => ({ day: r.day, value: r[c.id] }))} />
        ))}</section>
        <Places rows={d.places} />
      </>}</Loaded>
    </>
  );
}

function CodeCard({ c, d, days }: { c: (typeof CODES)[number]; d: Installs; days: number }) {
  const { open } = useRoom();
  const { ask, act } = useDesk();
  const x = d.codes[c.id];
  const com = d.codes.community;
  const svg = x.url ? renderSVG(x.url, { ecc: "M", border: 2 }) : null;
  const src = svg ? `data:image/svg+xml;utf8,${encodeURIComponent(svg)}` : "";
  const save = async () => {
    const img = new Image();
    img.src = src;
    await img.decode();
    const canvas = Object.assign(document.createElement("canvas"), { width: 1200, height: 1200 });
    const g = canvas.getContext("2d")!;
    g.imageSmoothingEnabled = false;
    g.drawImage(img, 0, 0, 1200, 1200);
    Object.assign(document.createElement("a"), { href: canvas.toDataURL("image/png"), download: `${c.file}.png` }).click();
  };
  const turn = (on: boolean) => {
    let undo = "";
    const run = async () => { undo = (await put<{ undo: string }>(`/access/groups/${com.group_id}`, { code_on: on })).undo; };
    if (on) return void act(run, "Turned the Community code on", () => post("/access/undo", { undo }));
    ask({ title: "Turn the Community code off?", yes: "Turn off", stop: true,
      body: "New people who install with it don’t get Community. People already in keep it.",
      run: async () => { if (!(await act(run, "Turned the Community code off", () => post("/access/undo", { undo })))) throw new Error("It is still on. Try again."); } });
  };
  return (
    <section className="code">
      {svg ? <img src={src} alt={`QR code: ${c.name}`} width={148} height={148} style={c.id === "community" && !com.on ? { opacity: 0.25 } : undefined} /> : <div className="noqr meta">No install link yet</div>}
      <div>
        <h2>{c.name}</h2>
        <p className="sub">{c.id === "community" && !com.on ? "Off. It still installs dore, without Community." : c.about}</p>
        <p className="count num"><b>{num(x.total)}</b> {x.total === 1 ? "person" : "people"} <span className="meta">{num(x.in_range)} in the last {days} days</span></p>
        <div className="acts2" style={{ alignItems: "center" }}>
          {svg && <button className="b" onClick={save}>Save picture</button>}
          {c.id === "community" && <>
            <button className="b" onClick={() => open({ kind: "group", id: com.group_id })}>See people</button>
            <span className="onoff"><Switch label="Community code" on={com.on} onChange={turn} />{com.on ? "On" : "Off"}</span>
          </>}
        </div>
      </div>
    </section>
  );
}

function Places({ rows }: { rows: Installs["places"] }) {
  const [all, setAll] = useState(false);
  const list = all ? rows : rows.slice(0, PLACES);
  return (
    <section>
      <div className="sh"><h2>Where they are</h2><span className="meta">The city people gave when they signed up</span></div>
      {rows.length ? (
        <table className="num"><thead><tr><th>Place</th><th className="n">With Community</th><th className="n">Without</th></tr></thead>
          <tbody>{list.map((p) => <tr key={p.place}><td>{p.place || <span className="meta">Not known yet</span>}</td><td className="n">{num(p.community)}</td><td className="n">{num(p.plain)}</td></tr>)}</tbody></table>
      ) : <Empty>Nobody has installed with a code yet.</Empty>}
      {rows.length > PLACES && <div className="more"><button className="b" onClick={() => setAll(!all)}>{all ? "Show fewer" : `Show all ${rows.length}`}</button></div>}
    </section>
  );
}
