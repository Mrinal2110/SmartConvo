import { skipped } from "./pin";

/** Everything in what was dropped, folders opened. */
export async function dropped(dt: DataTransfer): Promise<{ path: string; file: File }[]> {
  const entries = [...dt.items].map((i) => (i.kind === "file" ? i.webkitGetAsEntry() : null)).filter((x) => !!x), files = [...dt.files];
  if (!entries.length) return files.map((file) => ({ path: file.name, file }));
  const walk = async (e: FileSystemEntry, at: string): Promise<{ path: string; file: File }[]> => {
    if (skipped(at + e.name)) return [];
    if (e.isFile) return new Promise((ok) => (e as FileSystemFileEntry).file((file) => ok([{ path: at + e.name, file }]), () => ok([])));
    const reader = (e as FileSystemDirectoryEntry).createReader(), out: { path: string; file: File }[] = [];
    for (;;) {
      const some = await new Promise<FileSystemEntry[]>((ok) => reader.readEntries(ok, () => ok([])));
      if (!some.length) return out;
      for (const x of some) out.push(...await walk(x, `${at}${e.name}/`));
    }
  };
  return (await Promise.all(entries.map((e) => walk(e, "")))).flat();
}
