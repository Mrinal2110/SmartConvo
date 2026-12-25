import { Search } from "lucide-react";
import { useEffect, useRef, useState } from "react";
import { type Found, lookups, search } from "../lib/menu";

/** Type a word, get the page or setting. Arrows move, Enter opens, Escape closes. */
export function Finder({ admin, onGo, onClose }: { admin: boolean; onGo: (to: string) => void; onClose: () => void }) {
  const ref = useRef<HTMLDialogElement>(null);
  const [text, setText] = useState("");
  const [on, setOn] = useState(0);
  const hits = search(text, admin), more = lookups(text, admin), all = [...hits, ...more];
  useEffect(() => {
    const d = ref.current!;
    if (!d.open) d.showModal();
    return () => d.close(); // gives the focus back to where it was
  }, []);
  useEffect(() => { document.getElementById(`hit${on}`)?.scrollIntoView({ block: "nearest" }); }, [on]);
  const key = (e: React.KeyboardEvent) => {
    if (e.key === "Escape") { e.preventDefault(); return onClose(); } // or a search box only empties itself
    const step = e.key === "ArrowDown" ? 1 : e.key === "ArrowUp" ? -1 : 0;
    if (step && all.length) { e.preventDefault(); setOn((on + step + all.length) % all.length); }
    if (e.key === "Enter" && !e.nativeEvent.isComposing && all[on]) { e.preventDefault(); onGo(all[on].to); }
  };
  const line = (f: Found, i: number) => (
    <li key={f.to + f.name} id={`hit${i}`} role="option" aria-selected={i === on} onPointerMove={() => i !== on && setOn(i)} onClick={() => onGo(f.to)}><b>{f.name}</b><span className="meta">{f.where}</span></li>
  );
  return (
    <dialog id="finder" ref={ref} aria-label="Find anything" onCancel={(e) => { e.preventDefault(); onClose(); }} onClick={(e) => e.target === ref.current && onClose()}>
      <div className="in">
        <label className="fbox"><Search className="i" aria-hidden /><input autoFocus type="search" role="combobox" aria-expanded aria-controls="hits" aria-activedescendant={all.length ? `hit${on}` : undefined}
          aria-label="Find a page or a setting" placeholder={admin ? "Page, setting, person, post" : "Page, post, community"} autoComplete="off" value={text} onChange={(e) => { setText(e.target.value); setOn(0); }} onKeyDown={key} />
          <button type="button" className="link" onClick={onClose}>Close</button></label>
        {!!text.trim() && !hits.length && <p className="meta none" role="status">No page or setting has that name.</p>}
        <ul id="hits" role="listbox" aria-label="Results">{hits.map(line)}{more.map((f, i) => line(f, hits.length + i))}</ul>
      </div>
    </dialog>
  );
}
