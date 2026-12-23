import { expect, test } from "vitest";
import { repick } from "./tags";

test("picks go in, own hashtags stay, and what was taken out stays out", () => {
  const first = repick({ tags: ["My Town"], picked: [], refused: [] }, ["technology", "code", "planets"], 8);
  expect(first).toEqual({ tags: ["technology", "code", "planets", "My Town"], picked: ["technology", "code", "planets"] });
  const again = repick({ ...first, tags: ["technology", "planets", "My Town"], picked: ["technology", "planets"], refused: ["code"] }, ["technology", "code", "my town", "chess"], 8);
  expect(again.tags).toEqual(["technology", "chess", "My Town"]);
});

test("never more than fit, and nothing left when the content is gone", () => {
  const full = repick({ tags: ["a1", "b1", "c1"], picked: [], refused: [] }, ["d", "e", "f", "g", "h", "i"], 8);
  expect(full.tags).toHaveLength(8);
  expect(repick({ ...full, refused: [] }, [], 8).tags).toEqual(["a1", "b1", "c1"]);
});
