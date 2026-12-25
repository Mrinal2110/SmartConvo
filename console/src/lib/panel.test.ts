import { SWITCHES } from "../pages/Switches";
import { lookups, MENU, MOVED, search } from "./menu";
import { beforeAll, describe, expect, it, vi } from "vitest";
import { changes } from "../pages/Record";
import { tried } from "../pages/Safety";
import { reasonText } from "./desk";
import { BY_KEY, GROUPS, LEFT_OUT, LIMITS, range, read, sections, show } from "./controls";
import { demoFetch } from "./demo";
import { actionLabel, change, day, hashtag, left, people } from "./format";
import type { Settings } from "./types";

let s: Settings;
beforeAll(async () => {
  vi.stubGlobal("location", { search: "" });
  s = await (await demoFetch("GET", "/settings")).json();
});

describe("format", () => {
  it("hides small numbers of people", () => {
    expect(people(-1)).toBe("fewer than 5");
    expect(people(12)).toBe("12");
  });
  it("compares against the previous period", () => {
    expect(change(110, 100)?.dir).toBe("up");
    expect(change(100, 0)).toBeNull();
    expect(change(100, 100)?.text).toBe("no change");
  });
  it("prints UTC days and hashtags", () => {
    expect(day("20261214")).toBe("14 Dec");
    expect(hashtag("central limit theorem")).toBe("#CentralLimitTheorem");
  });
});

describe("the 48 hours", () => {
  const at = (h: number) => new Date(Date.now() + h * 3600000 + 1000).toISOString();
  it("counts down in whole hours and says when it is late", () => {
    expect([left(at(47)), left(at(0.5)), left(at(-1))]).toEqual(["47 h left", "Under 1 h left", "Late"]);
  });
  it("closes a removal request once, and takes down the post it names", async () => {
    const all = await (await demoFetch("GET", "/removal-requests")).json(), r = all.items.find((x: { publication_id: string | null }) => x.publication_id);
    const send = () => demoFetch("POST", `/removal-requests/${r.id}`, { decision: "removed", note: "It is what they say" });
    expect((await send()).status).toBe(200);
    expect((await send()).status).toBe(409);
    const posts = await (await demoFetch("GET", "/library/publications")).json();
    expect(posts.items.find((x: { id: string }) => x.id === r.publication_id).status).toBe("removed");
  });
});

describe("app controls", () => {
  it("cover every setting the server has but the ones left out on purpose, and nothing it doesn't have", () => {
    const leaves = (v: unknown, at: string): string[] =>
      v && typeof v === "object" && !Array.isArray(v) ? Object.entries(v).flatMap(([k, x]) => leaves(x, at ? `${at}.${k}` : k)) : [at];
    const server = (["home", "motion", "files", "chat", "access", "moderation"] as const).flatMap((k) => leaves(s[k], k));
    expect([...Object.keys(BY_KEY), ...LEFT_OUT].sort()).toEqual(server.sort());
  });
  it("take every range from the server, with today's value inside it", () => {
    for (const c of GROUPS.flatMap((g) => g.controls).filter((x) => x.kind === "number")) {
      const name = c.key.split(".")[1]!;
      expect(s.bounds[name], c.key).toBeDefined();
      const [lo, hi] = range(s, c.key);
      expect(read(s, c.key), c.key).toBeGreaterThanOrEqual(lo);
      expect(read(s, c.key), c.key).toBeLessThanOrEqual(hi);
    }
  });
  it("send whole sections and leave everything else as it was", () => {
    const out = sections(s, { "home.headline_sp": 24, "moderation.limits_new.note": 3 });
    expect(Object.keys(out)).toEqual(["home", "moderation"]);
    expect(out.home).toEqual({ ...s.home, headline_sp: 24 });
    expect(out.moderation!.limits_new).toEqual({ ...s.moderation.limits_new, note: 3 });
    expect(out.moderation!.limits_old).toEqual(s.moderation.limits_old);
    expect(s.home.headline_sp).toBe(23);
  });
  it("read as words", () => {
    expect(show("home.headline_sp", 21)).toBe("21 sp");
    expect(show("home.lit_by", "top")).toBe("Top post");
    expect(show("home.show_date", false)).toBe("Off");
  });
});

describe("alarms", () => {
  it("say what the code tried in plain words", () => {
    expect(tried({ kinds: { phone_files: 2, start_app: 1 } })).toBe("Tried to read files on the phone and start another app");
  });
});

describe("record", () => {
  it("says what changed in plain words", () => {
    expect(changes({ action: "settings.update", target_id: "home", before: s.home, after: { ...s.home, headline_sp: 24 } })).toBe("Headline size 23 sp to 24 sp");
    expect(changes({ action: "settings.update", target_id: "switches", before: { premium_gate: false }, after: { premium_gate: true } })).toBe("Lock off to on");
    expect(changes({ action: "access.apply", target_id: "", before: null, after: { what: "community", on: true, people: 19 } })).toBe("Gave Community to 19 people");
    expect(changes({ action: "access.group", target_id: "g", before: { community: true }, after: { community: true }, extra: { removed: ["a"] } })).toBe("Took 1 person out");
    expect(actionLabel("moderation.remove", "publication")).toBe("Removed a post");
    expect(reasonText("copyright: a scan")).toBe("Copyright. a scan");
    expect(reasonText("Asked by email: a takedown")).toBe("Asked by email: a takedown");
  });
});

describe("menu", () => {
  const ids = MENU.flatMap((s) => s.pages.map((p) => p.id));
  it("has a page for every setting and switch, and one address each", () => {
    expect(new Set(ids).size).toBe(ids.length);
    for (const g of GROUPS) expect(ids).toContain(g.page);
    for (const c of Object.values(BY_KEY)) expect(ids).toContain(c.page);
    expect(GROUPS.flatMap((g) => g.switches ?? []).sort()).toEqual(SWITCHES.map((x) => x.key).sort());
    expect(GROUPS.flatMap((g) => g.limits ?? []).sort()).toEqual(LIMITS.map(([k]) => k).sort());
    for (const to of Object.values(MOVED)) expect(ids).toContain(to);
  });
  const names = (text: string, admin = true) => search(text, admin).map((f) => f.name);
  it("finds a setting by its name, by its help and by its topic", () => {
    expect(search("headline size", true)[0]).toEqual({ to: "posts-look?at=home.headline_sp", name: "Headline size", where: "Posts, How they look" });
    expect(names("communities per")).toContain("Communities per person");
    expect(names("tick")[0]).toBe("People, Ticks");
    expect(names("pause")).toEqual(expect.arrayContaining(["Pause posting", "Pause usage counts"]));
    expect(names("comments a day").slice(0, 2)).toEqual(["Comments a day, new or struck", "Comments a day, everyone else"]);
    expect(names("add someone")[0]).toBe("Team");
    expect(names("zzz")).toEqual([]);
  });
  it("shows a moderator only what they can open", () => {
    const all = search("", false).map((f) => f.to);
    expect(all).toContain("waiting");
    for (const id of ["team", "policies", "posts-look", "find", "post"]) expect(all).not.toContain(id);
    expect(names("headline size", false)).toEqual([]);
    expect(lookups("asha", false).map((f) => f.to)).toEqual(["posts?q=asha", "communities?q=asha"]);
  });
});
