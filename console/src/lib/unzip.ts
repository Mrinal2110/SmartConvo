// Opens a zip in the browser, a file at a time: the list at its end first, then each file only when it is asked for.
// So a big zip of pictures is never in memory as a whole. Word files are zips too.

export type Packed = { path: string; size: number; read: () => Promise<Uint8Array<ArrayBuffer>> };

const MOST = 5000, LIST_MOST = 8 * 1024 * 1024;
const BROKEN = "This zip can’t be opened. Make it again, or drop the folder instead.";

const name = (b: Uint8Array) => { try { return new TextDecoder("utf-8", { fatal: true }).decode(b); } catch { return new TextDecoder("windows-1252").decode(b); } };

export async function unzip(zip: Blob): Promise<Packed[]> {
  const part = async (from: number, to: number) => new DataView(await zip.slice(from, to).arrayBuffer());
  const start = Math.max(0, zip.size - 65_557), tail = await part(start, zip.size);
  let end = tail.byteLength - 22;
  while (end >= 0 && tail.getUint32(end, true) !== 0x06054b50) end--;
  if (end < 0) throw new Error(BROKEN);
  const count = tail.getUint16(end + 10, true), long = tail.getUint32(end + 12, true), from = tail.getUint32(end + 16, true);
  if (count === 0xffff || from === 0xffffffff) throw new Error("This zip is too big. Drop the folder instead.");
  if (count > MOST || long > LIST_MOST) throw new Error(`There are more than ${MOST.toLocaleString("en-US")} files in this zip. Split it in two.`);
  const list = await part(from, from + long), out: Packed[] = [];
  let at = 0;
  for (let i = 0; i < count; i++) {
    if (at + 46 > list.byteLength || list.getUint32(at, true) !== 0x02014b50) throw new Error(BROKEN);
    const flags = list.getUint16(at + 8, true), how = list.getUint16(at + 10, true), packed = list.getUint32(at + 20, true), size = list.getUint32(at + 24, true);
    const n = list.getUint16(at + 28, true), skip = list.getUint16(at + 30, true) + list.getUint16(at + 32, true), head = list.getUint32(at + 42, true);
    const path = name(new Uint8Array(list.buffer, at + 46, n)).replaceAll("\\", "/");
    at += 46 + n + skip;
    if (path.endsWith("/")) continue;
    out.push({ path, size, read: async () => {
      if (flags & 1) throw new Error("This zip has a password. Make one without it.");
      const h = await part(head, head + 30);
      if (h.byteLength < 30 || h.getUint32(0, true) !== 0x04034b50) throw new Error(BROKEN);
      const data = head + 30 + h.getUint16(26, true) + h.getUint16(28, true), body = zip.slice(data, data + packed);
      if (how === 0) return new Uint8Array(await body.arrayBuffer());
      if (how !== 8) throw new Error(BROKEN);
      return inflate(body, size);
    } });
  }
  return out;
}

/** Stops as soon as there is more than the list said, so a small zip can't fill the memory. */
async function inflate(body: Blob, size: number): Promise<Uint8Array<ArrayBuffer>> {
  const out = new Uint8Array(size), reader = body.stream().pipeThrough(new DecompressionStream("deflate-raw")).getReader();
  let at = 0;
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    if (at + value.length > size) { void reader.cancel(); throw new Error(BROKEN); }
    out.set(value, at);
    at += value.length;
  }
  if (at !== size) throw new Error(BROKEN);
  return out;
}
