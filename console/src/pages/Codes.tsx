// The install QR code: the same app for everyone, without Community. Anyone may pass it on; this page shows how it spreads.
import { keepPreviousData, useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { renderSVG } from "uqr";
import { DayBars } from "../components/plots";
import { Empty, Head, Loaded, Seg } from "../components/ui";
import { get } from "../lib/api";
import { num } from "../lib/format";
import type { Installs } from "../lib/types";

const PLACES = 8;

export function Codes() {
  const [days, setDays] = useState(30);
  const q = useQuery({ queryKey: ["installs", days], queryFn: () => get<Installs>(`/installs?days=${days}`), placeholderData: keepPreviousData });
  const d = q.data;
  const most = Math.max(0, ...(d?.series ?? []).map((r) => r.count));
  return (
    <>
      <Head title="QR code" sub="One code to install dore. People can pass it on, and you can see here how far it goes.">
        <Seg label="Range" value={days} onChange={setDays} options={[[7, "7 days"], [30, "30 days"], [90, "90 days"]]} />
      </Head>
      <Loaded q={q}>{d && <>
        <CodeCard code={d.code} days={days} />
        <section><DayBars title="How it grows" note={`New people a day, most ${num(most)}`} unit="people" max={Math.max(1, most)} data={d.series.map((r) => ({ day: r.day, value: r.count }))} /></section>
        <Places rows={d.places} />
      </>}</Loaded>
    </>
  );
}

function CodeCard({ code, days }: { code: Installs["code"]; days: number }) {
  const svg = code.url ? renderSVG(code.url, { ecc: "M", border: 2 }) : null;
  const src = svg ? `data:image/svg+xml;utf8,${encodeURIComponent(svg)}` : "";
  const save = async () => {
    const img = new Image();
    img.src = src;
    await img.decode();
    const canvas = Object.assign(document.createElement("canvas"), { width: 1200, height: 1200 });
    const g = canvas.getContext("2d")!;
    g.imageSmoothingEnabled = false;
    g.drawImage(img, 0, 0, 1200, 1200);
    Object.assign(document.createElement("a"), { href: canvas.toDataURL("image/png"), download: "dore-qr-code.png" }).click();
  };
  return (
    <section className="code">
      {svg ? <img src={src} alt="QR code to install dore" width={148} height={148} /> : <div className="noqr meta">No install link yet</div>}
      <div>
        <p className="count num"><b>{num(code.total)}</b> {code.total === 1 ? "person" : "people"} <span className="meta">{num(code.in_range)} in the last {days} days</span></p>
        <p className="sub">Whoever installs with it gets Home and My Space. They see Community only after you give it to them in <a className="link" href="#people">People</a>.</p>
        {svg && <div className="acts2"><button className="b" onClick={save}>Save picture</button></div>}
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
        <table className="num"><thead><tr><th>Place</th><th className="n">People</th></tr></thead>
          <tbody>{list.map((p) => <tr key={p.place}><td>{p.place || <span className="meta">Not known yet</span>}</td><td className="n">{num(p.count)}</td></tr>)}</tbody></table>
      ) : <Empty>Nobody has installed with the code yet.</Empty>}
      {rows.length > PLACES && <div className="more"><button className="b" onClick={() => setAll(!all)}>{all ? "Show fewer" : `Show all ${rows.length}`}</button></div>}
    </section>
  );
}
