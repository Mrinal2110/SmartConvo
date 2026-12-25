// The batch on the Post page: reads what was dropped, gets everything ready, and posts it one by one. It goes on while staff
// look at other pages, and every step can be sent again without posting twice.
import { ApiError, del, post, putBytes } from "./api";
import { type Found, type Item, open, type Picture, ready, requestId, sha256, sort, toSend, turned } from "./batch";
import { nameOf, posted } from "./pin";
import type { How } from "./pins";
import { gather, pack } from "./supplies";
import { same } from "./tags";
import { type Trial, tryOut } from "./trial";
import type { OfficialPost } from "./types";
import type { Packed } from "./unzip";

export type Many = {
  id: string; items: Item[]; spare: string[]; other: string[];
  /** What is being read, as words. */
  busy: string; sending: boolean; problem: string; tell: boolean;
  /** What was dropped, to sort it the other way. */
  given: { path: string; file: File }[]; pins: boolean; split: boolean;
};
export const NONE: Many = { id: "", items: [], spare: [], other: [], busy: "", sending: false, problem: "", tell: false, given: [], pins: false, split: false };
export type Change = (f: (m: Many) => Many) => void;

export const FIRST = 3, MOST_TAGS = 7;
const PIN_MOST = 25 * 1024 * 1024, COVER_MOST = 1_400_000, PICTURE_MOST = 40 * 1024 * 1024;

const wait = (ms: number) => new Promise((r) => setTimeout(r, ms));
/** Again when the server is busy or the connection is gone for a moment. */
async function sure<T>(run: () => Promise<T>): Promise<T> {
  for (let go = 0; ; go++) try { return await run(); } catch (e) {
    const passing = e instanceof ApiError ? [429, 500, 502, 503, 504].includes(e.status) : e instanceof TypeError;
    if (!passing || go > 6) throw e instanceof TypeError ? new Error("No connection. Try again when you are online.") : e;
    await wait(Math.min(1500 * (go + 1), 8000));
  }
}
/** A few at a time. */
async function some<T>(items: T[], at: number, run: (x: T) => Promise<void>) {
  const left = [...items];
  await Promise.all(Array.from({ length: at }, async () => { for (let x = left.shift(); x !== undefined; x = left.shift()) await run(x); }));
}

/** Whether these files are more than one post. */
export async function manyIn(files: { path: string; file: File }[]): Promise<boolean> {
  if (files.length < 2 && !/\.zip$/i.test(files[0]?.path ?? "")) return false;
  try { return (await sort(await open(files), true)).found.length > 1; } catch { return false; }
}

/** Any picture as one the app takes: upright, at most 1600 wide or high, as a JPEG under 1.5 MB. */
export async function shrink(name: string, data: Blob): Promise<Picture> {
  const image = await createImageBitmap(data);
  try {
    for (let side = 1600; ; side = Math.round(side * 0.75)) {
      const by = Math.min(1, side / Math.max(image.width, image.height)), c = document.createElement("canvas");
      c.width = Math.max(1, Math.round(image.width * by)); c.height = Math.max(1, Math.round(image.height * by));
      const g = c.getContext("2d")!;
      g.fillStyle = "#fff"; // a see-through picture would turn black
      g.fillRect(0, 0, c.width, c.height);
      g.drawImage(image, 0, 0, c.width, c.height);
      const blob = await new Promise<Blob | null>((ok) => c.toBlob(ok, "image/jpeg", 0.85));
      if (!blob) throw new Error("That picture can’t be used.");
      if (blob.size <= COVER_MOST || side < 300) return { name, blob, url: URL.createObjectURL(blob) };
    }
  } finally { image.close(); }
}
const picture = async (p: Packed) => {
  if (p.size > PICTURE_MOST) return null;
  try { return await shrink(nameOf(p.path), new Blob([await p.read()])); } catch { return null; } // damaged, or no picture at all
};

async function hashtags(x: Pick<Item, "kind" | "title" | "text" | "pin" | "tags">): Promise<string[]> {
  const code = x.kind === "pin" ? x.pin : null;
  if (code?.kind === "no") return x.tags;
  const mime = code ? (code.kind === "py" ? "text/x-python" : "text/html") : "text/plain", data = code ? posted(code) : new TextEncoder().encode(x.text);
  if (!data.length || data.length > PIN_MOST) return x.tags;
  const about = new URLSearchParams({ mime, article: String(!code), title: x.title.trim().slice(0, 140) });
  const { items } = await sure(() => putBytes<{ items: string[] }>(`/official/hashtags?${about}`, data.buffer, mime, "POST"));
  return [...x.tags, ...items.filter((t) => !x.tags.some((y) => same(t, y)))].slice(0, MOST_TAGS);
}

export const fresh = (m: Many) => m.items.forEach((x) => x.pictures.forEach((p) => URL.revokeObjectURL(p.url)));

/** Reads a drop and gets every post ready. [pins]: code is always a code pin. */
export async function take(files: { path: string; file: File }[], pins: boolean, change: Change, how: How = "") {
  const id = crypto.randomUUID();
  const now: Change = (f) => change((m) => (m.id === id ? f(m) : m)); // a newer drop makes this one stop
  change((m) => { fresh(m); return { ...NONE, id, given: files, pins, busy: "Reading the files" }; });
  let found: Found[];
  try {
    const batch = await sort(await open(files), pins, (n, all) => now((m) => ({ ...m, busy: `Reading ${n + 1} of ${all}` })), how);
    found = batch.found;
    now((m) => ({ ...m, spare: batch.spare.map((p) => p.path), other: batch.other, split: batch.split, busy: "", items: found.map((f, i) => ({
      id: String(i), kind: f.kind, path: f.path, pin: f.pin, web: f.web, brought: null, title: f.title, text: f.text, tags: f.tags, pictures: [], picture: null, bare: false, broken: f.broken ?? "", files: f.files, trial: null, anyway: false,
      looking: true, state: "" as const, why: "", post: "", again: "" })) }));
  } catch (e) { return now((m) => ({ ...m, busy: "", problem: e instanceof Error ? e.message : "This can’t be read." })); }
  await some(found.map((f, i) => ({ f, i })), 3, async ({ f, i }) => {
    const pictures: Picture[] = [];
    for (const p of f.pictures.slice(0, 12)) { const got = await picture(p); if (got) pictures.push(got); }
    let tags = f.tags;
    try { tags = await hashtags(f); } catch { /* staff type one */ }
    const tried = f.kind === "pin" ? await test(f.pin) : {};
    now((m) => ({ ...m, items: m.items.map((x) => (x.id === String(i) ? { ...x, ...tried, pictures: [...x.pictures, ...pictures], picture: x.picture ?? (pictures.length === 1 ? pictures[0]! : null), tags: x.tags === f.tags ? tags : x.tags, looking: false } : x)) }));
  });
}

/** Fetches the libraries of a code pin and runs it once. */
export async function test(pin: Item["pin"]): Promise<{ trial: Trial | null; brought: Item["brought"] }> {
  if (!pin || pin.kind === "no") return { trial: null, brought: null };
  let brought: Item["brought"] = null;
  if (pin.kind === "web") try { brought = await sure(() => gather(pin)); } catch { /* it is fetched again when it is posted */ }
  return { brought, trial: await tryOut(pin, brought) };
}

/** A web page the other way, with hashtags that fit it. */
export async function turn(x: Item): Promise<Partial<Item>> {
  const made = await turned(x), now: Item = { ...x, trial: null, anyway: false, ...made };
  if (now.kind === "pin") Object.assign(now, await test(now.pin));
  try { return { ...now, tags: await hashtags({ ...now, tags: [] }), looking: false }; } catch { return { ...now, looking: false }; }
}

const GONE = "This was posted before and is no longer up.";
async function send(x: Item, as: string, tell: boolean): Promise<{ post: string; why: string }> {
  const { title, text, description } = toSend(x), path = as === "me" ? "/official/me/publications" : `/official/communities/${as}/publications`;
  const base = { title, hashtags: x.tags, notify: tell, category: "other", request_id: await requestId(x, as) };
  const pin = x.kind === "pin" && x.pin && x.pin.kind !== "no" ? x.pin : null;
  const start = (body: object) => sure(() => post<{ publication: OfficialPost }>(path, { ...base, ...body })).then((r) => r.publication.id);
  let id: string;
  if (pin) {
    const data = posted(pin).buffer, mime = pin.kind === "py" ? "text/x-python" : "text/html", brought = pin.kind === "web" ? x.brought ?? await gather(pin) : null;
    if (data.byteLength > PIN_MOST) throw new Error("With its files this comes to more than 25 MB.");
    id = await start({ kind: "file", mime, size: data.byteLength, sha256: await sha256(data), file_name: `${pin.name}.${pin.kind === "py" ? "py" : "html"}` });
    try {
      await sure(() => putBytes(`/official/publications/${id}/content`, data, mime));
      if (brought && (brought.held.length || brought.live.length || brought.missing.length)) await sure(() => putBytes(`/official/publications/${id}/supplies`, pack(brought).buffer, "application/zip"));
    } catch (e) { if (!(e instanceof ApiError && e.status === 409)) throw e; } // it went up the time before
  } else id = await start({ kind: "text", text, description, later: true });
  try {
    if (x.picture) { const data = await x.picture.blob.arrayBuffer(); await sure(() => putBytes(`/official/publications/${id}/cover`, data, "image/jpeg")); }
    const { publication } = await sure(() => post<{ publication: OfficialPost }>(`/official/publications/${id}/publish`));
    return { post: id, why: publication.status === "waiting" ? "Waits for a moderator" : "" };
  } catch (e) { throw e instanceof ApiError && (e.status === 409 || e.status === 404) ? new Error(GONE) : e; }
}
export const wasUp = (x: Item) => x.state === "failed" && x.why === GONE;

const one = (change: Change, id: string, x: Partial<Item>) => change((m) => ({ ...m, items: m.items.map((y) => (y.id === id ? { ...y, ...x } : y)) }));

/** Posts these, two at a time. What fails says why and can go again. */
export async function sendAll(m: Many, items: Item[], as: string, change: Change) {
  const now: Change = (f) => change((v) => (v.id === m.id ? f(v) : v));
  now((v) => ({ ...v, sending: true }));
  await some(items.filter(ready), 2, async (x) => {
    one(now, x.id, { state: "going", why: "" });
    try { one(now, x.id, { state: "posted", ...(await send(x, as, m.tell)) }); } catch (e) { one(now, x.id, { state: "failed", why: e instanceof Error ? e.message : "That didn’t work." }); }
  });
  now((v) => ({ ...v, sending: false }));
}

/** Takes everything this batch posted down again. */
export async function takeDown(m: Many, change: Change) {
  const now: Change = (f) => change((v) => (v.id === m.id ? f(v) : v));
  let failed = 0;
  await some(m.items.filter((x) => x.state === "posted"), 2, async (x) => {
    // The next time it is a new post.
    try { await sure(() => del(`/official/publications/${x.post}`)); one(now, x.id, { state: "out", why: "Taken down", post: "", again: crypto.randomUUID() }); } catch { failed++; }
  });
  if (failed) throw new Error(`${failed} couldn’t be taken down. Try again.`);
}
