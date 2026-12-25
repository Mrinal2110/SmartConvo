// The hashtags of a post being written: those folenzo picked from the content, and the person's own.

export const same = (a: string, b: string) => a.replaceAll(" ", "").toLowerCase() === b.replaceAll(" ", "").toLowerCase();

type Tags = { tags: string[]; picked: string[]; refused: string[] };

/** The content changed and folenzo picked again. What the person added stays, what they took out stays out, and the older picks
 *  make room for the new ones. */
export function repick({ tags, picked, refused }: Tags, items: string[], most: number): Pick<Tags, "tags" | "picked"> {
  const own = tags.filter((t) => !picked.includes(t));
  const now = items.filter((t) => ![...own, ...refused].some((x) => same(x, t))).slice(0, Math.max(0, most - own.length));
  return { tags: [...now, ...own], picked: now };
}

/** The hashtags that hold what is typed, those that start with it first. */
export function holding(all: string[], typed: string, most = 8): string[] {
  const want = typed.replace(/[# ]/g, "").toLowerCase();
  if (!want) return [];
  const run = (t: string) => t.replaceAll(" ", "");
  return all.filter((t) => run(t).includes(want)).sort((a, b) => Number(run(b).startsWith(want)) - Number(run(a).startsWith(want)) || a.length - b.length).slice(0, most);
}
