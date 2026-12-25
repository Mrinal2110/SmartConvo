import { useState } from "react";
import { Head, Loaded, Seg, useDesk } from "../components/ui";
import { get, put } from "../lib/api";
import type { Settings } from "../lib/types";
import { useSettings } from "./Controls";

type Which = "privacy" | "terms";
type Blank = Exclude<keyof Settings["legal"], Which>;
export type PolicyDraft = Partial<Settings["legal"]>;
const BLANKS: [Blank, string, string][] = [
  ["company", "Who runs it", "Your company’s name, or your own full name"], ["contact_email", "Contact email", "People write here. Everyone can see it"],
  ["law_state", "Which state’s law", "For example, Texas"], ["effective", "Starts on", "For example, January 15, 2027"],
];
const NAME = { privacy: "Privacy policy", terms: "Terms" } as const;

export function Policies({ draft, setDraft }: { draft: PolicyDraft; setDraft: (d: PolicyDraft) => void }) {
  const q = useSettings();
  const { ask, say } = useDesk();
  const [which, setWhich] = useState<Which>("privacy");
  const live = q.data?.legal[which] ?? "";
  const text = draft[which] ?? live;
  const changed = text !== live;
  const blank = (k: Blank) => draft[k] ?? q.data?.legal[k] ?? "";
  const filled = BLANKS.filter(([k]) => blank(k).trim() !== (q.data?.legal[k] ?? "")), empty = BLANKS.filter(([k]) => q.data && !q.data.legal[k]);
  const fill = () => ask({
    title: "Save these four?", body: "They show in the privacy policy, the terms and the public web pages right away.", yes: "Save",
    run: async () => {
      const now = await get<Settings>("/settings");
      await put("/settings", { legal: { ...now.legal, ...Object.fromEntries(filled.map(([k]) => [k, blank(k).trim()])) }, reason: "Filled in the policies" });
      setDraft({ ...draft, ...Object.fromEntries(BLANKS.map(([k]) => [k, undefined])) }); say("Saved");
    },
  });
  const save = async (value: string, reason: string) => {
    const now = await get<Settings>("/settings");
    return put("/settings", { legal: { ...now.legal, [which]: value }, reason });
  };
  const publish = () => ask({
    title: `Publish the ${NAME[which].toLowerCase()}?`, body: "Everyone reads the new text from now on. The old text is kept in Record.", note: "What changed", noteNeeded: true, yes: "Publish",
    run: async ({ note }) => { await save(text, note); setDraft({ ...draft, [which]: undefined }); say(`Published the ${NAME[which].toLowerCase()}`, () => save(live, "Undone right away")); },
  });
  return (
    <>
      <Head title="Policies" sub="What people read from the sign-in page and from Settings in the app. Start a line with # to make it a heading.">
        <Seg label="Which text" value={which} onChange={setWhich} options={[["privacy", "Privacy policy"], ["terms", "Terms"]]} />
      </Head>
      <Loaded q={q}>
        <section style={{ marginBottom: 24 }}>
          <h2 style={{ marginBottom: 4 }}>What both texts need</h2>
          <p className="meta" style={{ marginBottom: 12 }}>{empty.length ? <><mark>{empty.length} still empty</mark> People see a gap in brackets there.</> : "Both texts use these. Change them once, here."}</p>
          <div style={{ display: "grid", gridTemplateColumns: "repeat(auto-fit, minmax(220px, 1fr))", gap: 12 }}>
            {BLANKS.map(([k, name, hint]) => <label className="lb" key={k} style={{ alignContent: "start" }}>{name}<input className="f" maxLength={120} value={blank(k)} disabled={!q.data?.editable} onChange={(e) => setDraft({ ...draft, [k]: e.target.value })} /><span className="meta">{hint}</span></label>)}
          </div>
          <div className="acts2" style={{ marginTop: 12 }}><button className="b k" disabled={!filled.length} onClick={fill}>Save</button></div>
        </section>
        <label className="lb">{NAME[which]}<textarea className="f" rows={16} maxLength={40000} value={text} disabled={!q.data?.editable} onChange={(e) => setDraft({ ...draft, [which]: e.target.value })} /></label>
        <div className="bulk" style={{ marginTop: 12 }}>
          <span className="meta" style={{ flex: 1 }}>{changed ? <><mark>Not published</mark> People still read the old text.</> : "This is what people read now."}</span>
          <button className="b q" disabled={!changed} onClick={() => setDraft({ ...draft, [which]: undefined })}>Undo changes</button>
          <button className="b k" disabled={!changed || !text.trim()} onClick={publish}>Publish</button>
        </div>
      </Loaded>
    </>
  );
}
