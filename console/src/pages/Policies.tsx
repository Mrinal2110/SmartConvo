import { useState } from "react";
import { Head, Loaded, Seg, useDesk } from "../components/ui";
import { get, put } from "../lib/api";
import type { Settings } from "../lib/types";
import { useSettings } from "./Controls";

type Which = keyof Settings["legal"];
export type PolicyDraft = Partial<Settings["legal"]>;
const NAME = { privacy: "Privacy policy", terms: "Terms" } as const;

export function Policies({ draft, setDraft }: { draft: PolicyDraft; setDraft: (d: PolicyDraft) => void }) {
  const q = useSettings();
  const { ask, say } = useDesk();
  const [which, setWhich] = useState<Which>("privacy");
  const live = q.data?.legal[which] ?? "";
  const text = draft[which] ?? live;
  const changed = text !== live;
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
