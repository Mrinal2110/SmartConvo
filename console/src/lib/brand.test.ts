import { readFileSync } from "node:fs";
import { expect, test } from "vitest";
import { changes } from "../pages/Record";
import { FIRST, goodName, plainPath } from "./brand";

test("the built-in name and logo are the server's", () => {
  const py = readFileSync(new URL("../../../cloud/smartcloud/communities/brand.py", import.meta.url), "utf8");
  const long = (k: string) => new RegExp(`^${k} = \\(\\n([\\s\\S]*?)\\n\\)`, "m").exec(py)![1]!.split("\n").map((l) => l.trim().slice(1, -1)).join("");
  const short = (k: string) => new RegExp(`^${k} = "(.*)"`, "m").exec(py)![1];
  expect(FIRST).toEqual({ name: short("NAME"), view: short("VIEW"), path: long("PATH"), word_view: short("WORD_VIEW"), word_path: long("WORD_PATH") });
});

test("a drawing is written out plainly, however it was packed", () => {
  expect(plainPath("M0-1.5L1e1,2l.5.5z")).toBe("M0 -1.5L10 2l0.5 0.5z");
});

test("round corners packed without spaces keep their two flags", () => {
  expect(plainPath("M1 1a2 2 0 013.5 4z")).toBe("M1 1a2 2 0 0 1 3.5 4z");
});

test("a damaged drawing is refused", () => {
  for (const d of ["L1 1", "M1", "M0 0C1 2 3", "M0 0z5", "M0 0<b>", "M0 0 url(#x)"]) expect(() => plainPath(d), d).toThrow();
});

test("a name is short and in letters the heading can draw", () => {
  for (const n of ["folenzo", "Tom & Jo", "A1", "folenzo."]) expect(goodName(n), n).toBe(true);
  for (const n of ["", "a", " a b", "a  b", "<b>x</b>", "नमस्ते", "x".repeat(21)]) expect(goodName(n), n).toBe(false);
});

test("Record says the change in words, not the drawing", () => {
  const a = { ...FIRST, old_name: FIRST.name, old_view: FIRST.view, old_path: FIRST.path, old_word_view: FIRST.word_view, old_word_path: FIRST.word_path };
  expect(changes({ action: "settings.update", target_id: "brand", before: a, after: { ...a, name: "Leaf", path: "M0 0h9v9z", word_view: "", word_path: "" } })).toBe("Name folenzo to Leaf, New symbol, The name as plain text");
});
