// Things more than one page does: the reasons for a removal, and the steps on posts, communities and people.
import { createContext, useContext } from "react";
import { type Question, useDesk } from "../components/ui";
import { ApiError, post } from "./api";
import type { CapRow } from "./capacity";
import { num, plural } from "./format";
import type { Alarm, Community, Me, Publication, RemovalRequest, ReportItem, TickRow, WaitingFile, What } from "./types";

/** What is open in the side drawer. */
export type Opened =
  | { kind: "report"; item: ReportItem } | { kind: "request"; item: RemovalRequest } | { kind: "community"; item: Community } | { kind: "post"; item: Publication }
  | { kind: "file"; item: WaitingFile } | { kind: "cap"; item: CapRow } | { kind: "alarm"; item: Alarm }
  | { kind: "person"; uid: string } | { kind: "group"; id: string };
type Room = { me: Me; admin: boolean; open: (o: Opened) => void; close: () => void };
export const RoomContext = createContext<Room | null>(null);
export function useRoom(): Room {
  const r = useContext(RoomContext);
  if (!r) throw new Error("useRoom outside the panel");
  return r;
}

/** The start of the id folenzo's own posts and communities carry ("folenzo-official"). It is no person, so there is no account to open. */
export const OURS = "folenzo-";

export const REASONS = [
  ["intimate", "Nude or sexual, without agreement"], ["minor", "Harms a child"], ["underage", "Under 18"],
  ["copyright", "Copyright"], ["impersonation", "Pretending to be someone"], ["spam", "Spam"], ["abuse", "Abuse or hate"],
  ["privacy", "Private information"], ["other", "Something else"],
] as const;
const REASON: Record<string, string> = { ...Object.fromEntries(REASONS), flagged: "Found by the picture check" };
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
/** One step on each of these, a few at a time. The server lets staff make 120 calls a minute, so a "wait" is waited out. */
export async function each<T>(items: T[], run: (x: T) => Promise<unknown>): Promise<void> {
  const left = [...items];
  let failed = 0, why: unknown;
  await Promise.all([0, 1, 2].map(async () => {
    for (let x = left.shift(); x !== undefined; x = left.shift()) for (let go = 0; ; go++) {
      try { await run(x); break; } catch (e) {
        if (e instanceof ApiError && e.status === 429 && go < 8) { await new Promise((r) => setTimeout(r, 1500 * (go + 1))); continue; }
        failed++; why = e;
        break;
      }
    }
  }));
  if (failed) throw new Error(`${items.length - failed} of ${items.length} done. ${why instanceof Error ? why.message : "The rest didn’t work"}`);
}

type Target = ReportItem["target"];
export const canHide = (r: ReportItem) => (r.target === "publication" || r.target === "community") && !r.auto_hidden && r.status !== "hidden";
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
  const removal = (q: { target: Target; id: string; name: string; title: string; body: string; strike: boolean; undo: boolean; yes?: string; done?: string }) => {
    const question: Question = {
      title: q.title, body: q.body, choices: REASONS, note: "Note", yes: q.yes ?? "Remove", stop: true,
      run: async ({ choice, note }) => {
        await moderate(q.target, q.id, "remove", choice, note, q.strike);
        close();
        say(q.done ?? `Removed ${q.name}`, q.undo ? () => moderate(q.target, q.id, "restore", "other", "Undone right away") : undefined);
      },
    };
    ask(question);
  };
  return {
    keep: (L: ReportItem[]) => after(act(() => each(L, (r) => moderate(r.target, r.id, "dismiss", "not_upheld")),
      `Ignored ${plural(L.reduce((t, r) => t + r.count, 0), "report")} on ${L.length > 1 ? `${L.length} things` : L[0]!.title ?? "it"}`)),
    hide: (r: ReportItem) => after(act(() => post("/moderation/hide", { target: r.target, id: r.id }), `Hid ${r.title ?? "it"} until you decide`)),
    removeAll: (L: ReportItem[]) => {
      const photos = L.filter((r) => r.target === "photo").length, persons = L.filter((r) => r.target === "person").length;
      ask({
        title: `Remove ${L.length} reported things?`, choices: REASONS, note: "Note", yes: `Remove ${L.length}`, stop: true,
        body: `They go from every phone now, and each one gives its owner a strike. You can put posts back for 30 days.${photos ? " Photos can’t be brought back." : ""}${persons ? " People who were reported get the strike. Their account stays open." : ""}`,
        run: async ({ choice, note }) => { await each(L, (r) => moderate(r.target, r.id, "remove", choice, note, true)); close(); say(`Removed ${L.length} reported things`); },
      });
    },
    removeReported: (r: ReportItem) => removal({
      target: r.target, id: r.id, name: r.title ?? "it", strike: true, undo: r.target !== "photo" && r.target !== "person",
      ...(r.target === "person" && { yes: "Give a strike", done: `Gave ${r.title ?? "them"} a strike` }),
      title: r.target === "person" ? `Is the report about ${r.title ?? "this person"} right?` : `Remove this ${r.target === "publication" ? "post" : r.target}?`,
      body: r.target === "person" ? "They get a strike and their account stays open. To close it, open the person."
        : r.target === "comment" ? "It goes from every phone now. The answers under it stay. You can put it back. The person who wrote it gets a strike."
        : r.target === "photo" ? "The photo is deleted and can’t be brought back. The owner gets a strike and can add another."
        : r.target === "community" ? "The community and its posts go from every phone now. You can put it back. The owner gets a strike."
        : "It goes from every phone now. You can put it back for 30 days. The owner gets a strike.",
    }),
    removePost: (p: Pick<Publication, "id" | "title">) => removal({
      target: "publication", id: p.id, name: p.title, strike: false, undo: true, title: "Remove this post?",
      body: "It goes from every phone now. You can put it back for 30 days.",
    }),
    removeCommunity: (c: Community) => removal({
      target: "community", id: c.id, name: c.name, strike: false, undo: true, title: `Remove ${c.name}?`,
      body: `The community and its ${num(c.publications)} posts go from every phone now. You can put it back.`,
    }),
    postFiles: (L: WaitingFile[]) => after(act(() => each(L, (f) => post(`/waiting-files/${f.id}`, { decision: "post" })), L.length > 1 ? `Posted ${L.length} files` : `Posted ${L[0]!.title}`)),
    refuseFiles: (L: WaitingFile[]) => ask({
      title: L.length > 1 ? `Refuse ${L.length} files?` : L[0]!.reason === "flagged" ? "Take this down?" : "Refuse this file?", body: L[0]!.reason === "flagged" ? "It never goes live, and the same file is taken down wherever else it was posted. The person is told it wasn’t posted. You can put it back in this list for 30 days." : "It never goes live. The person is told it wasn’t posted. You can put it back in this list for 30 days.",
      note: "Why, for the record", noteNeeded: true, yes: L[0]!.reason === "flagged" ? "Take down" : "Refuse", stop: true,
      run: async ({ note }) => { await each(L, (f) => post(`/waiting-files/${f.id}`, { decision: "refuse", note })); close(); say(L.length > 1 ? `Refused ${L.length} files` : `Refused ${L[0]!.title}`); },
    }),
    falseAlarm: (a: Alarm) => after(act(() => post(`/alarms/${a.id}`, { decision: "false_alarm" }),
      a.hidden || a.paused ? "False alarm. Everything is back as it was" : "False alarm. Closed")),
    attack: (a: Alarm) => ask({
      title: `Close ${a.poster_name || "this person"}’s account?`,
      body: `${a.publication_id ? "This post is removed and they are" : "They are"} signed out everywhere and can’t get back in. Their other posts stay up, so check those too. If it was a mistake, you can enable the account again under People${a.publication_id ? " and put the post back within 30 days" : ""}.`,
      note: "Note", yes: "Close account", stop: true,
      run: async ({ note }) => { await post(`/alarms/${a.id}`, { decision: "attack", note }); close(); say(`Closed ${a.poster_name || "the"}${a.poster_name ? "’s" : ""} account`); },
    }),
    /** What a request on the web page asked for. The answer to its writer is an email that staff send. */
    request: (r: RemovalRequest, take: boolean) => ask({
      title: take ? r.publication_id ? "Take it down?" : "Mark it as taken down?" : "Refuse this request?",
      body: take ? r.publication_id ? "The post goes from every phone now, and its owner gets a strike. Then write to the person who asked."
        : "The link names no post here. Take the thing down yourself first, then write to the person who asked."
        : `Nothing is taken down. Write to ${r.email} and say why.`,
      note: "What you decided and why", noteNeeded: true, yes: take ? r.publication_id ? "Take down" : "Mark as done" : "Refuse", stop: true,
      run: async ({ note }) => { await post(`/removal-requests/${r.id}`, { decision: take ? "removed" : "refused", note }); close(); say(`${take ? "Closed" : "Refused"} ${r.id}. Now write to ${r.email}`); },
    }),
    putBack: (target: "publication" | "community", id: string, name: string) =>
      after(act(() => moderate(target, id, "restore", "other", "Put back"), `Put back ${name}`,
        () => moderate(target, id, "remove", "other", "Undid putting it back"))),
    tick: (c: Community, on: boolean) =>
      after(act(() => moderate("community", c.id, on ? "verify" : "unverify"), on ? `Gave the tick to ${c.name}` : `Took the tick from ${c.name}`,
        () => moderate("community", c.id, on ? "unverify" : "verify"))),
    /** A person's tick. Taking it also takes it from everything they posted. */
    personTick: (p: Pick<TickRow, "uid" | "name">, on: boolean) =>
      after(act(() => post(`/ticks/${p.uid}`, { decision: on ? "give" : "take" }), on ? `Gave the tick to ${p.name}` : `Took the tick from ${p.name}`)),
    personLater: (p: Pick<TickRow, "uid" | "name">) =>
      after(act(() => post(`/ticks/${p.uid}`, { decision: "later" }), `Not now: the tick for ${p.name}. They can ask again in a week`)),
    ticks: (people: TickRow[], groups: Community[], on: boolean) => {
      const n = people.length + groups.length;
      after(act(async () => {
        await each(people, (p) => post(`/ticks/${p.uid}`, { decision: on ? "give" : "later" }));
        await each(groups, (c) => (on ? moderate("community", c.id, "verify") : post(`/library/communities/${c.id}/tick-later`)));
      }, on ? `Gave the tick to ${n}` : `Not now for ${n} requests`));
    },
    tickLater: (c: Community) =>
      after(act(() => post(`/library/communities/${c.id}/tick-later`), `Left ${c.name} without the tick`)),
  };
}
