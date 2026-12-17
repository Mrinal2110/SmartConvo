import { describe, expect, it } from "vitest";
import { change, day, people } from "./format";
import { colors, wordmark } from "../tokens.generated";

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
  it("prints UTC days", () => {
    expect(day("20261214")).toBe("14 Dec");
  });
});

describe("tokens", () => {
  it("come from design/tokens.json", () => {
    expect(colors.light.canvas).toBe("#F4F8FE");
    expect(colors.light.gold).toBe("#FFC1C9");
    expect(wordmark.text).toBe("dore");
  });
});
