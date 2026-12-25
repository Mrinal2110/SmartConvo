import { readFileSync } from "node:fs";
import { expect, test } from "vitest";
import { BACK_ICONS } from "./backIcons";
import { LAND } from "./land";

const read = (path: string) => readFileSync(new URL(`../../../${path}`, import.meta.url), "utf8");
const APP = "app/src/communitiesOn/java/com/folenzo/app/communities";

test("the panel, the app and the server know the same 52 icons, in the same order", () => {
  const keys = BACK_ICONS.map((x) => x[0]);
  expect(keys.length).toBe(52);
  expect([...read(`${APP}/Glyphs.kt`).matchAll(/Glyph\("([^"]+)"/g)].map((m) => m[1])).toEqual(keys);
  const lists = read("cloud/smartcloud/communities/config.py").match(/POST_ICONS = \(([\s\S]*?)\n\)[\s\S]*?BACK_ICONS = POST_ICONS \+ \(([\s\S]*?)\n\)/)!;
  expect([...`${lists[1]}${lists[2]}`.matchAll(/"([^"]+)"/g)].map((m) => m[1])).toEqual(keys);
});

test("the globe in the panel has the app's land", () => {
  expect(read(`${APP}/Globe.kt`)).toContain(`LAND = "${LAND}"`);
});
