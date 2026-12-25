// Runs a code pin out of sight, in the same sealed frame as Preview, and tells what went wrong. It says that a pin starts and
// shows something, not that every button in it is right.
import { ending, type Pin, shown } from "./pin";
import type { Brought } from "./supplies";

export type Trial = { state: "works" | "errors" | "untried"; faults: string[]; note: string; /** It froze, so it isn't run again by itself. */ stuck?: boolean };

const LONGEST = 12_000, SETTLE = 700;
/** Nothing is wrong with the code: a browser wants a tap before sound, or says it was busy. */
const NOISE = /user didn.t interact|user gesture|play\(\) (?:failed|request)|NotAllowedError|ResizeObserver loop/i;
const site = (l: string) => l.replace(/^\w+:\/\//, "").split("/")[0] || l;

/** What didn't come along, from [gather]. Without a script a pin breaks; without a font it only looks different. */
export function short(b: Brought | null): { faults: string[]; note: string } {
  if (!b) return { faults: [], note: "" };
  const code = b.missing.filter((m) => ["js", "mjs"].includes(ending(m.split(/[?#]/)[0]!)) || /esm\.sh|\/npm\//.test(m)), rest = b.missing.length - code.length;
  return {
    faults: code.slice(0, 3).map((m) => `A library couldn’t be fetched: ${m.slice(0, 120)}`),
    note: [b.live.length > 0 && `It asks ${b.live[0]!.startsWith("/") ? "a server of its own" : site(b.live[0]!)} for live data. That part won’t work for readers.`,
      rest > 0 && `${rest === 1 ? "One font or picture" : `${rest} fonts or pictures`} couldn’t be brought along.`].filter(Boolean).join(" "),
  };
}

/** A page out of view draws nothing, so nobody can tell if it works. */
const seen = () => (document.hidden ? new Promise<void>((ok) => { const on = () => { if (!document.hidden) { document.removeEventListener("visibilitychange", on); ok(); } }; document.addEventListener("visibilitychange", on); }) : Promise.resolve());

export async function tryOut(pin: Pin, brought: Brought | null): Promise<Trial> {
  const { faults, note } = short(brought);
  if (pin.kind === "no") return { state: "errors", faults: [pin.why], note };
  if (pin.kind === "py") return { state: "untried", faults, note: "Python runs in the app only, so it can’t be tested here. Open it on your phone after posting." };
  await seen();
  // Sealed frames can share one process, so code that never stops freezes those beside it. What didn't start is run again alone.
  let got = await among(false, () => run(pin));
  if (got.stuck) got = await among(true, () => run(pin));
  faults.push(...got.found);
  return { state: faults.length ? "errors" : "works", faults, note, stuck: got.stuck };
}

let running = 0, alone = false;
async function among<T>(only: boolean, job: () => Promise<T>): Promise<T> {
  while (alone || (only && running)) await new Promise((r) => setTimeout(r, 50));
  running++;
  alone = only;
  try { return await job(); } finally { running--; if (only) alone = false; }
}

async function run(pin: Extract<Pin, { page: string }>): Promise<{ found: string[]; stuck: boolean }> {
  const frame = document.createElement("iframe");
  frame.setAttribute("sandbox", "allow-scripts allow-forms");
  frame.setAttribute("aria-hidden", "true");
  frame.tabIndex = -1;
  frame.className = "trial"; // on the page but not to be seen: a frame outside it is not drawn, and games wait for that
  const found = new Set<string>();
  let stuck = false;
  await new Promise<void>((done) => {
    let timer = window.setTimeout(() => { found.add("It freezes, or takes more than 12 seconds to start."); stuck = true; end(); }, LONGEST);
    const end = () => { clearTimeout(timer); removeEventListener("message", hear); frame.remove(); done(); };
    const hear = (e: MessageEvent) => {
      if (e.source !== frame.contentWindow) return;
      const d = e.data as { pinReady?: boolean; folenzoError?: string; folenzoShows?: boolean } | null;
      if (d?.pinReady) frame.contentWindow!.postMessage({ pin: shown(pin) }, "*");
      if (typeof d?.folenzoError === "string" && !NOISE.test(d.folenzoError) && found.size < 5) found.add(d.folenzoError.replace(/^Uncaught (?:\(in promise\) )?|Failed to execute 'write' on 'Document': /g, "").slice(0, 200));
      if (typeof d?.folenzoShows === "boolean") {
        if (!d.folenzoShows && !found.size && !document.hidden) found.add("It starts, but shows an empty page.");
        clearTimeout(timer);
        timer = window.setTimeout(end, SETTLE); // for an error that comes right after
      }
    };
    addEventListener("message", hear);
    frame.src = import.meta.env.DEV ? "/pin.html" : "/pin";
    document.body.append(frame);
  });
  if (stuck) await new Promise((r) => setTimeout(r, 300)); // for the browser to let go of the frozen frame
  return { found: [...found], stuck };
}

const KINDS: [string, string, RegExp][] = [["web page", "web pages", /^html?$/], ["script", "scripts", /^m?js$/], ["React file", "React files", /^(?:jsx|tsx|ts)$/], ["Python file", "Python files", /^py$/]];
/** How many of these files are code that runs, by kind, and how many only go with it. */
export function executable(paths: string[]): { runs: number; rest: number; kinds: string } {
  const all = [...new Set(paths)], by = KINDS.map(([one, many, r]) => { const n = all.filter((p) => r.test(ending(p))).length; return { n, say: `${n} ${n === 1 ? one : many}` }; }), runs = by.reduce((t, x) => t + x.n, 0);
  return { runs, rest: all.length - runs, kinds: by.filter((x) => x.n).map((x) => x.say).join(", ") };
}
