import { beforeAll, describe, expect, it, vi } from "vitest";
import { boxes, ceiling, span } from "../components/charts";
import { demoFetch } from "./demo";
import { short } from "./format";
import { ALL, chosen, postsAt, readChoice } from "./stats";
import type { PostStats } from "./types";

beforeAll(() => { vi.stubGlobal("location", { search: "" }); });

describe("numbers", () => {
  it("are written in full until they get long", () => {
    expect([short(0), short(9412), short(12_431), short(308_234), short(1_284_310), short(null)]).toEqual(["0", "9,412", "12,431", "308.2K", "1.28M", "–"]);
  });
  it("stand on round lines", () => { expect([0, 3, 7, 41, 1500, 9001].map(ceiling)).toEqual([4, 4, 8, 60, 2000, 10000]); });
  it("name one day, or a week", () => {
    expect(span({ first: "20261224", last: "20261224" })).toBe("24 Dec");
    expect(span({ first: "20261218", last: "20261224" })).toBe("18 Dec to 24 Dec");
  });
});

describe("boxes", () => {
  it("fill the space, each as big as its number, and never leave it", () => {
    const v = [412, 318, 287, 176, 40, 9, 1], b = boxes(v, 600, 300), all = v.reduce((t, x) => t + x, 0);
    b.forEach((x, i) => {
      expect(x.w * x.h).toBeCloseTo((v[i]! / all) * 180_000, 3);
      expect(x.x + x.w).toBeLessThanOrEqual(600.001);
      expect(x.y + x.h).toBeLessThanOrEqual(300.001);
    });
    expect(boxes([5], 100, 50)).toEqual([{ x: 0, y: 0, w: 100, h: 50 }]);
    expect(boxes([], 100, 50)).toEqual([]);
  });
});

describe("a choice", () => {
  it("goes into the address and comes back the same", () => {
    const c = { ...ALL, type: "pdf" as const, hashtag: "study notes", status: "hidden" as const, first: "20261201", last: "20261207", days: 91 };
    expect(readChoice(new URLSearchParams(postsAt(c).split("?")[1]))).toEqual(c);
    expect(postsAt(ALL)).toBe("posts");
  });
  it("ignores an address nobody could have chosen", () => {
    expect(readChoice(new URLSearchParams("type=other&status=draft&days=5"))).toEqual(ALL);
    expect(readChoice(new URLSearchParams("type=toString")).type).toBe("");
  });
  it("only asks for a list once something is chosen", () => {
    expect([ALL, { ...ALL, days: 364 }, { ...ALL, type: "pdf" as const }, { ...ALL, status: "hidden" as const }].map(chosen)).toEqual([false, false, true, true]);
  });
});

it("the sample server's list is as long as its number", async () => {
  for (const q of ["status=hidden&type=slides", "status=waiting"]) {
    const s: PostStats = await (await demoFetch("GET", `/stats/posts?${q}`)).json(), l = await (await demoFetch("GET", `/library/publications?${q}`)).json();
    expect(l.items.length).toBe(Math.min(50, s.total));
  }
});
