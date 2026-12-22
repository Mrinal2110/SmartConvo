import { Head, KV, Loaded, Switch, useDesk } from "../components/ui";
import { get, put } from "../lib/api";
import type { Settings } from "../lib/types";
import { useSettings } from "./Controls";

type Key = keyof Settings["switches"];
const ROWS: { key: Key; name: string; about: string; on: string; off: string }[] = [
  { key: "premium_gate", name: "Lock", about: "Home needs a person’s details, and Community needs your yes. Off opens everything to everyone.",
    on: "People without details see only the free posts. Community goes away for everyone except admins and the people you gave it to.", off: "Home and Community open for everyone at once." },
  { key: "publishing_paused", name: "Pause posting", about: "No new posts or communities. Reading, following and questions carry on.",
    on: "Nobody can post or make a community until you turn this off.", off: "People can post and make communities again." },
  { key: "usage_paused", name: "Pause usage counts", about: "Counts sent by phones are thrown away. Numbers will show a gap.",
    on: "Nothing is counted until you turn this off. The gap can’t be filled later.", off: "Counting starts again." },
];

export function Switches() {
  const q = useSettings();
  const { ask, say } = useDesk();
  const s = q.data;
  const save = async (key: Key, on: boolean, reason: string) => {
    const now = await get<Settings>("/settings");
    await put("/settings", { switches: { ...now.switches, [key]: on }, reason });
    await q.refetch(); // the switch shows its new side before anyone can tap it again
  };
  const turn = (r: (typeof ROWS)[number], on: boolean) => ask({
    title: `${on ? "Turn on" : "Turn off"}: ${r.name}?`, body: `${on ? r.on : r.off} It reaches every phone within a minute.`, note: "Reason", noteNeeded: true, yes: on ? "Turn on" : "Turn off",
    run: async ({ note }) => { await save(r.key, on, note); say(`Turned ${on ? "on" : "off"}: ${r.name}`, () => save(r.key, !on, "Undone right away")); },
  });
  return (
    <>
      <Head title="Switches" sub="These act on every phone within a minute, so each one asks you first." />
      <Loaded q={q}>{s && <>
        <ul className="reg swr">{ROWS.map((r) => (
          <li key={r.key}><div className="t"><b>{r.name}</b><span className="sub">{r.about}</span></div><Switch label={r.name} on={s.switches[r.key]} disabled={!s.editable} onChange={(on) => turn(r, on)} /></li>
        ))}</ul>
        <section>
          <h2 style={{ marginBottom: 12 }}>What is kept</h2>
          <div style={{ maxWidth: 640 }}><KV rows={[
            ["Usage counts", `${s.info.usage_retention_days} days, then deleted`], ["Record", `${s.info.audit_retention_days} days`],
            ["Removed posts", `${s.info.removed_hold_days} days, so they can be put back`], ["My Space", "Totals only. No names, topics or text"],
            ["Google Analytics", s.info.ga4_forwarding ? `On for ${s.info.ga4_platforms.map((p) => p[0]!.toUpperCase() + p.slice(1)).join(", ")}` : "Off"],
            ["App check", s.info.appcheck_mode === "enforce" ? "On. Only the real app can reach the server" : s.info.appcheck_mode === "off" ? "Off" : "Watching, not blocking"],
          ]} /></div>
          <p className="meta" style={{ marginTop: 12 }}>Set when the server is sent to the cloud, not here.</p>
        </section>
      </>}</Loaded>
    </>
  );
}
