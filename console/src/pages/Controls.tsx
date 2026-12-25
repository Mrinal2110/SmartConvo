import { ChevronRight } from "lucide-react";
import { useQuery } from "@tanstack/react-query";
import { useEffect, useState } from "react";
import { Head, Loaded, Seg, Switch, useDesk } from "../components/ui";
import { get, put } from "../lib/api";
import { BY_KEY, type Control, GROUPS, LIMIT_WHO, LIMITS, range, read, sections, show, type Value } from "../lib/controls";
import { num, plural } from "../lib/format";
import { FIRST_ICONS, POST_ICONS } from "../lib/postIcons";
import type { Settings } from "../lib/types";
import { app } from "../lib/brand";

/** Changes made here but not published yet, by setting key. Kept while staff move between pages. */
export type Draft = Record<string, Value>;
type Props = { draft: Draft; setDraft: (d: Draft) => void };
export const useSettings = () => useQuery({ queryKey: ["settings"], queryFn: () => get<Settings>("/settings") });

/** The changes with this one in. A setting that is back at what phones have is no change. */
function changed(s: Settings, draft: Draft, key: string, v: Value): Draft {
  const next = { ...draft };
  if (v === read(s, key)) delete next[key];
  else next[key] = v;
  return next;
}

/** One app setting on another page. It joins the same changes to publish. */
export function SettingRow({ id, s, draft, setDraft }: Props & { id: string; s: Settings }) {
  return <Row c={BY_KEY[id]!} s={s} draft={draft} set={(k, v) => setDraft(changed(s, draft, k, v))} />;
}

export function Controls({ draft, setDraft, start }: Props & { start: string }) {
  const q = useSettings();
  const s = q.data;
  const [name, setName] = useState((GROUPS.find((g) => g.name === start) ?? GROUPS[0]!).name);
  const [fine, setFine] = useState<Record<string, boolean>>({});
  const group = GROUPS.find((g) => g.name === name)!;
  const set = (key: string, v: Value) => setDraft(changed(s!, draft, key, v));
  // A server that doesn't know a setting yet leaves it out, and so does the page.
  const known = s ? group.controls.filter((c) => read(s, c.key) !== undefined) : [];
  const row = (c: Control) => <Row key={c.key} c={c} s={s!} draft={draft} set={set} />;
  const folded = known.filter((c) => c.fine);
  return (
    <>
      <Head title="App controls" sub={`The same for everyone. Nothing reaches a phone until you publish, and phones pick it up the next time ${app()} opens.`} />
      <Loaded q={q}>{s && (
        <div className="ctl">
          <nav aria-label="Groups">{GROUPS.map((g) => {
            const n = Object.keys(draft).filter((k) => BY_KEY[k]?.group === g.name).length;
            return <button key={g.name} aria-pressed={g.name === name} onClick={() => setName(g.name)}>{g.name}{n > 0 && <mark>{n}</mark>}</button>;
          })}</nav>
          <div>
            <h2>{group.name}</h2>
            <p className="sub" style={{ margin: "4px 0 16px" }}>{group.sub}</p>
            {known.filter((c) => !c.fine).map(row)}
            {name === "Limits" && <Limits s={s} draft={draft} set={set} />}
            {!!folded.length && (
              <details key={name} className="fine" open={!!fine[name]} onToggle={(e) => { const open = e.currentTarget.open; if (open !== !!fine[name]) setFine({ ...fine, [name]: open }); }}>
                <summary><ChevronRight className="i" />Fine settings <span className="meta">{folded.length}</span></summary>{folded.map(row)}
              </details>
            )}
          </div>
        </div>
      )}</Loaded>
    </>
  );
}

function Row({ c, s, draft, set }: { c: Control; s: Settings; draft: Draft; set: (k: string, v: Value) => void }) {
  const live = read(s, c.key)!;
  const changed = c.key in draft;
  const v = changed ? draft[c.key]! : live;
  const off = !s.editable;
  if (c.kind === "icons") return <Icons c={c} v={v as string} live={changed ? show(c.key, live) : null} off={off} set={(x) => set(c.key, x)} />;
  let input;
  if (c.kind === "switch") input = <Switch label={c.name} on={v as boolean} disabled={off} onChange={(on) => set(c.key, on)} />;
  else if (c.kind === "choice") input = <Seg label={c.name} value={String(v)} options={Object.entries(c.options!)} onChange={(x) => !off && set(c.key, x)} />;
  else if (c.kind === "color") input = <input type="color" aria-label={c.name} value={String(v)} disabled={off} style={{ width: 64, height: 40 }} onChange={(e) => set(c.key, e.target.value.toUpperCase())} />;
  else if (c.box) input = <NumberBox label={c.name} value={v as number} range={range(s, c.key)} disabled={off} onChange={(x) => set(c.key, x)} />;
  else {
    const [lo, hi] = range(s, c.key);
    input = <>
      <input type="range" aria-label={c.name} aria-valuetext={show(c.key, v)} min={lo} max={hi} step={c.step} value={v as number} disabled={off}
        style={{ "--p": `${((v as number) - lo) / (hi - lo) * 100}%` } as React.CSSProperties} onChange={(e) => set(c.key, Number(e.target.value))} />
      <output className="num">{changed ? <mark>{show(c.key, v)}</mark> : show(c.key, v)}</output></>;
  }
  return (
    <div className={`row ${c.kind === "switch" ? "tg" : ""}`}>
      <div><h3>{c.name}</h3>{c.help && <p className="meta">{c.help}</p>}
        {changed && <p className="was">Phones have {show(c.key, live)}. <button className="link" onClick={() => set(c.key, live)}>Put back</button></p>}</div>
      <div className="c">{input}</div>
    </div>
  );
}

/** Which icons may show: all 36, each one on or off. Kept in the server's order. */
function Icons({ c, v, live, off, set }: { c: Control; v: string; live: string | null; off: boolean; set: (v: string) => void }) {
  const on = new Set(v ? v.split(",") : []);
  const pick = (keys: string[]) => set(POST_ICONS.map((x) => x[0]).filter((k) => keys.includes(k)).join(","));
  return (
    <div className="pick">
      <div className="ph4"><h3>{c.name}</h3><span className="meta" aria-live="polite">{on.size === 0 ? "None. Descriptions show as plain text." : `${on.size} of ${POST_ICONS.length}${on.size === 1 ? ". One icon stays still." : ""}`}</span>
        <button className="link" disabled={off} onClick={() => pick(POST_ICONS.map((x) => x[0]))}>All</button>
        <button className="link" disabled={off} onClick={() => set(FIRST_ICONS)}>First 24</button>
        <button className="link" disabled={off} onClick={() => set("")}>None</button></div>
      {live !== null && <p className="was">Phones have {live}.</p>}
      <div className="pool" role="group" aria-label={c.name}>{POST_ICONS.map(([k, name, svg]) => (
        <button key={k} title={name} aria-label={name} aria-pressed={on.has(k)} disabled={off} onClick={() => pick(on.has(k) ? [...on].filter((x) => x !== k) : [...on, k])}>
          <svg viewBox="0 0 24 24" dangerouslySetInnerHTML={{ __html: svg }} /></button>))}</div>
    </div>
  );
}

function Limits({ s, draft, set }: { s: Settings; draft: Draft; set: (k: string, v: Value) => void }) {
  return (
    <>
      <h3 style={{ margin: "28px 0 4px" }}>Daily limits</h3>
      <table className="lim"><thead><tr><th>Each day</th>{LIMIT_WHO.map(([w, n]) => <th className="n" key={w}>{n}</th>)}</tr></thead>
        <tbody>{LIMITS.map(([k, name]) => <tr key={k}><td>{name}</td>{LIMIT_WHO.map(([w]) => {
          const key = `moderation.${w}.${k}`;
          return <td className="n" key={w}><NumberBox label={BY_KEY[key]!.name} value={(draft[key] ?? read(s, key) ?? 0) as number} range={range(s, key)} disabled={!s.editable} onChange={(v) => set(key, v)} /></td>;
        })}</tr>)}</tbody></table>
    </>
  );
}

/** Takes the number when the person leaves the box or presses Enter, kept inside the allowed range. */
function NumberBox({ label, value, range: [lo, hi], disabled, onChange }: { label: string; value: number; range: [number, number]; disabled: boolean; onChange: (v: number) => void }) {
  const [text, setText] = useState(String(value));
  useEffect(() => setText(String(value)), [value]);
  const take = () => {
    const v = text.trim() === "" || Number.isNaN(Number(text)) ? value : Math.min(hi, Math.max(lo, Math.round(Number(text))));
    setText(String(v));
    if (v !== value) onChange(v);
  };
  return <input className="f num" type="text" inputMode="numeric" aria-label={label} title={`${num(lo)} to ${num(hi)}`} value={text} disabled={disabled}
    onChange={(e) => setText(e.target.value)} onBlur={take} onKeyDown={(e) => e.key === "Enter" && take()} />;
}

/** The change slip: what is about to reach every phone, old and new, before anything is published. */
export function Slip({ draft, setDraft }: Props) {
  const s = useSettings().data;
  const { act } = useDesk();
  const [open, setOpen] = useState(false);
  const [busy, setBusy] = useState(false);
  const keys = Object.keys(draft);
  if (!keys.length || !s) return null;
  const put_ = async (changes: Draft) => put("/settings", sections(await get<Settings>("/settings"), changes));
  const publish = async () => {
    setBusy(true);
    const before = Object.fromEntries(keys.map((k) => [k, read(s, k)!]));
    const ok = await act(() => put_(draft), `Published ${plural(keys.length, "app change")}`, () => put_(before));
    setBusy(false);
    if (ok) { setDraft({}); setOpen(false); }
  };
  const back = (k: string) => { const next = { ...draft }; delete next[k]; setDraft(next); };
  return (
    <div id="slip"><div role="region" aria-label="Changes to publish">
      {open && <ul>{keys.map((k) => (
        <li key={k}><span>{BY_KEY[k]!.name} <span className="meta">{BY_KEY[k]!.group}</span></span>
          <span className="num"><s className="meta">{show(k, read(s, k))}</s> <mark>{show(k, draft[k])}</mark></span><button className="link" onClick={() => back(k)}>Put back</button></li>
      ))}</ul>}
      <div className="bar">
        <div className="t"><b style={{ fontWeight: 650 }}>{plural(keys.length, "change")} not on phones yet</b></div>
        <button className="b q" onClick={() => setOpen(!open)}>{open ? "Close" : "See changes"}</button>
        <button className="b q" onClick={() => setDraft({})}>Undo all</button>
        <button className="b k" disabled={busy} onClick={publish}>{busy ? "Publishing" : "Publish"}</button>
      </div>
    </div></div>
  );
}
