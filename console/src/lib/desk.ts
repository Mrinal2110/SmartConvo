// Things more than one page does: the reasons for a removal, and the steps on posts, communities and people.
import { createContext, useContext } from "react";
import { type Question, useDesk } from "../components/ui";
import { post } from "./api";
import { num, plural } from "./format";
import type { Alarm, Community, Me, Publication, ReportItem, WaitingFile, What } from "./types";

/** What is open in the side drawer. */
export type Opened =
  | { kind: "report"; item: ReportItem } | { kind: "community"; item: Community } | { kind: "post"; item: Publication }
  | { kind: "file"; item: WaitingFile } | { kind: "alarm"; item: Alarm }
  | { kind: "person"; uid: string } | { kind: "group"; id: string };
type Room = { me: Me; admin: boolean; open: (o: Opened) => void; close: () => void };
export const RoomContext = createContext<Room | null>(null);
export function useRoom(): Room {
  const r = useContext(RoomContext);
  if (!r) throw new Error("useRoom outside the panel");
  return r;
}

/** The start of the id dore's own posts and communities carry ("dore-official"). It is no person, so there is no account to open. */
export const DORE = "dore-off";

export const REASONS = [
  ["copyright", "Copyright"], ["impersonation", "Pretending to be someone"], ["spam", "Spam"], ["abuse", "Abuse or hate"],
  ["privacy", "Private information"], ["other", "Something else"],
] as const;
const REASON = Object.fromEntries(REASONS) as Record<string, string>;
export const reasonLabel = (code: string) => REASON[code] ?? code;
/** The server keeps a removal's reason as "copyright: note". */
export function reasonText(text: string | null | undefined): string {
  if (!text) return "";
  const [code, ...rest] = text.split(":");
  return REASON[code!] ? [REASON[code!], rest.join(":").trim()].filter(Boolean).join(". ") : text;
}
export const reasonsLine = (r: Record<string, number>) =>
  Object.entries(r).map(([k, n], i) => `${i ? reasonLabel(k).toLowerCase() : reasonLabel(k)} ${n}`).join(", ");

/** Record still shows old steps about the AI button, which is gone. */
export const WHAT: Record<What | "ai", string> = { community: "Community", ai: "the AI button" };
type Target = "community" | "publication" | "photo";
const moderate = (target: Target, id: string, action: string, reason_code = "other", note = "", strike = false) =>
  post("/moderation", { target, id, action, reason_code, note, strike });

/** Give or take away for these people, with an exact undo from the server. */
export function useAccess() {
  const { act } = useDesk();
  return async (what: What, on: boolean, uids: string[], who: string, group?: { group?: string; new_group?: string }) => {
    let undo = "";
    return act(
      async () => { undo = (await post<{ undo: string }>("/access/apply", { what, on, uids, ...group })).undo; },
      `${on ? "Gave" : "Took"} ${WHAT[what]} ${on ? "to" : "from"} ${who}`,
      () => post("/access/undo", { undo }),
    );
  };
}

export function useModeration() {
  const { act, ask, say } = useDesk();
  const { close } = useRoom();
  const after = (p: Promise<boolean>) => void p.then((ok) => ok && close());
  const removal = (q: { target: Target; id: string; name: string; title: string; body: string; strike: boolean; undo: boolean }) => {
    const question: Question = {
      title: q.title, body: q.body, choices: REASONS, note: "Note", yes: "Remove", stop: true,
      run: async ({ choice, note }) => {
        await moderate(q.target, q.id, "remove", choice, note, q.strike);
        close();
        say(`Removed ${q.name}`, q.undo ? () => moderate(q.target, q.id, "restore", "other", "Undone right away") : undefined);
      },
    };
    ask(question);
  };
  return {
    keep: (r: ReportItem) => after(act(() => moderate(r.target, r.id, "dismiss", "not_upheld"), `Kept ${r.title ?? "it"}. ${plural(r.count, "report")} closed`)),
    removeReported: (r: ReportItem) => removal({
      target: r.target, id: r.id, name: r.title ?? "it", strike: true, undo: r.target !== "photo",
      title: `Remove this ${r.target === "publication" ? "post" : r.target}?`,
      body: r.target === "photo" ? "The photo is deleted and can’t be brought back. The owner gets a strike and can add another."
        : r.target === "community" ? "The community and its posts go from every phone now. You can put it back. The owner gets a strike."
        : "It goes from every phone now. You can put it back for 30 days. The owner gets a strike.",
    }),
    removePost: (p: Publication) => removal({
      target: "publication", id: p.id, name: p.title, strike: false, undo: true, title: "Remove this post?",
      body: "It goes from every phone now. You can put it back for 30 days.",
    }),
    removeCommunity: (c: Community) => removal({
      target: "community", id: c.id, name: c.name, strike: false, undo: true, title: `Remove ${c.name}?`,
      body: `The community and its ${num(c.publications)} posts go from every phone now. You can put it back.`,
    }),
    postFile: (f: WaitingFile) => after(act(() => post(`/waiting-files/${f.id}`, { decision: "post" }), `Posted ${f.title}`)),
    refuseFile: (f: WaitingFile) => ask({
      title: "Refuse this file?", body: "It never goes live. The person is told it wasn’t posted. You can put it back in this list for 30 days.",
      note: "Why, for the record", noteNeeded: true, yes: "Refuse", stop: true,
      run: async ({ note }) => { await post(`/waiting-files/${f.id}`, { decision: "refuse", note }); close(); say(`Refused ${f.title}`); },
    }),
    falseAlarm: (a: Alarm) => after(act(() => post(`/alarms/${a.id}`, { decision: "false_alarm" }),
      a.hidden || a.paused ? "False alarm. Everything is back as it was" : "False alarm. Closed")),
    attack: (a: Alarm) => ask({
      title: `Close ${a.poster_name || "this person"}’s account?`,
      body: `${a.publication_id ? "This post is removed and they are" : "They are"} signed out everywhere and can’t get back in. Their other posts stay up, so check those too. If it was a mistake, you can enable the account again under People${a.publication_id ? " and put the post back within 30 days" : ""}.`,
      note: "Note", yes: "Close account", stop: true,
      run: async ({ note }) => { await post(`/alarms/${a.id}`, { decision: "attack", note }); close(); say(`Closed ${a.poster_name || "the"}${a.poster_name ? "’s" : ""} account`); },
    }),
    putBack: (target: "publication" | "community", id: string, name: string) =>
      after(act(() => moderate(target, id, "restore", "other", "Put back"), `Put back ${name}`,
        () => moderate(target, id, "remove", "other", "Undid putting it back"))),
    tick: (c: Community, on: boolean) =>
      after(act(() => moderate("community", c.id, on ? "verify" : "unverify"), on ? `Verified ${c.name}` : `Took the tick from ${c.name}`,
        () => moderate("community", c.id, on ? "unverify" : "verify"))),
    tickLater: (c: Community) =>
      after(act(() => post(`/library/communities/${c.id}/tick-later`), `Left ${c.name} without the tick`)),
  };
}
