import { Head, KV, Loaded, Switch, useDesk } from "../components/ui";
import { get, put } from "../lib/api";
import type { Settings } from "../lib/types";
import { useSettings } from "./Controls";

type Key = keyof Settings["switches"];
export const SWITCHES: { key: Key; name: string; about: string; on: string; off: string }[] = [
  { key: "premium_gate", name: "Lock", about: "Home and Community need a person’s details. Off opens everything without them.",
    on: "People without details see only the free posts. Everyone who gave them has the whole app.", off: "Home and Community open without details." },
  { key: "publishing_paused", name: "Pause posting", about: "No new posts or communities. Reading and subscribing carry on.",
    on: "Nobody can post or make a community until you turn this off.", off: "People can post and make communities again." },
  { key: "picture_check", name: "Check pictures", about: "Google looks for nude or sexual pictures in new posts, covers and profile photos. Free for 1,000 pictures a month, then $1.50 for each 1,000.",
    on: "What it finds waits under Waiting, and is taken down after 12 hours if nobody decides. Google Cloud Vision has to be switched on first, or every new post with a picture waits.", off: "New pictures go up without a check." },
  { key: "usage_paused", name: "Pause usage counts", about: "Counts sent by phones are thrown away. Numbers will show a gap.",
    on: "Nothing is counted until you turn this off. The gap can’t be filled later.", off: "Counting starts again." },
];

/** It acts on every phone within a minute, so it asks first. */
export function SwitchRow({ id }: { id: Key }) {
  const q = useSettings();
  const { ask, say } = useDesk();
  const s = q.data, r = SWITCHES.find((x) => x.key === id)!;
  if (!s) return null;
  const save = async (on: boolean, reason: string) => {
    const now = await get<Settings>("/settings");
    await put("/settings", { switches: { ...now.switches, [id]: on }, reason });
    await q.refetch(); // the switch shows its new side before anyone can tap it again
  };
  const turn = (on: boolean) => ask({
    title: `${on ? "Turn on" : "Turn off"}: ${r.name}?`, body: `${on ? r.on : r.off} It reaches every phone within a minute.`, note: "Reason", noteNeeded: true, yes: on ? "Turn on" : "Turn off",
    run: async ({ note }) => { await save(on, note); say(`Turned ${on ? "on" : "off"}: ${r.name}`, () => save(!on, "Undone right away")); },
  });
  return (
    <div className="row tg" data-key={id}><div><h3>{r.name}</h3><p className="meta">{r.about} Works right away, and asks you first.</p></div>
      <div className="c"><Switch label={r.name} on={s.switches[id]} disabled={!s.editable} onChange={turn} /></div></div>
  );
}

/** How long things are kept. Set when the server is sent to the cloud, so there is nothing to change here. */
export function Kept() {
  const q = useSettings(), s = q.data;
  return (
    <>
      <Head title="What is kept" sub="How long, and what is watched. Set when the server is sent to the cloud, not here." />
      <Loaded q={q}>{s && <div style={{ maxWidth: 640 }}><KV rows={[
        ["Usage counts", `${s.info.usage_retention_days} days, then deleted`], ["Record", `${s.info.audit_retention_days} days`],
        ["Removed posts", `${s.info.removed_hold_days} days, so they can be put back`], ["My Space", "Totals only. No names, topics or text"],
        ["Google Analytics", s.info.ga4_forwarding ? `On for ${s.info.ga4_platforms.map((p) => p[0]!.toUpperCase() + p.slice(1)).join(", ")}` : "Off"],
        ["App check", s.info.appcheck_mode === "enforce" ? "On. Only the real app can reach the server" : s.info.appcheck_mode === "off" ? "Off" : "Watching, not blocking"],
      ]} /></div>}</Loaded>
    </>
  );
}
