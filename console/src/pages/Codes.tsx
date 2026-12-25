// The install QR code: the same app for everyone, without Community. Anyone may pass it on; this page shows how it spreads.
import { useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { renderSVG } from "uqr";
import { Bars } from "../components/plots";
import { Empty, Head, Loaded } from "../components/ui";
import { get } from "../lib/api";
import { num } from "../lib/format";
import type { Installs } from "../lib/types";
import { app } from "../lib/brand";

const PLACES = 5;

export function Codes() {
  const q = useQuery({ queryKey: ["installs"], queryFn: () => get<Installs>("/installs?days=30") });
  const d = q.data;
  return (
    <>
      <Head title="QR code" sub={`One code to install ${app()}. People can pass it on, and you can see here how far it goes.`} />
      <Loaded q={q}>{d && <>
        <CodeCard code={d.code} />
        <Places rows={d.places} />
      </>}</Loaded>
    </>
  );
}

function CodeCard({ code }: { code: Installs["code"] }) {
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
    Object.assign(document.createElement("a"), { href: canvas.toDataURL("image/png"), download: `${app().replace(/[^A-Za-z0-9]+/g, "-")}-qr-code.png` }).click();
  };
  return (
    <section className="code">
      {svg ? <img src={src} alt={`QR code to install ${app()}`} width={148} height={148} /> : <div className="noqr meta">No install link yet</div>}
      <div>
        <p className="count num"><b>{num(code.total)}</b> {code.total === 1 ? "person" : "people"} <span className="meta">{num(code.in_range)} in the last 30 days</span></p>
        <p className="sub">Whoever installs with it gets the whole app: My Space, Home and Community.</p>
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
      <div className="sh"><h2>Where they are</h2><span className="meta">The country people gave when they signed up</span></div>
      {rows.length ? <Bars rows={list.map((p) => ({ name: p.place || "Not known yet", value: p.count }))} /> : <Empty>Nobody has installed with the code yet.</Empty>}
      {rows.length > PLACES && <div className="more"><button className="b" onClick={() => setAll(!all)}>{all ? "Show fewer" : `Show all ${rows.length}`}</button></div>}
    </section>
  );
}
