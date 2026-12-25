import { describe, expect, it } from "vitest";
import { executable, short } from "./trial";

describe("the test run of code pins", () => {
  it("counts files that run apart from those that go with them, each once", () => {
    expect(executable(["a/index.html", "a/app.js", "a/app.js", "a/look.css", "a/cat.png", "b.py", "c.tsx"])).toEqual({ runs: 4, rest: 2, kinds: "1 web page, 1 script, 1 React file, 1 Python file" });
  });
  it("calls a missing library an error, and a missing font a note", () => {
    const got = short({ held: [], live: [], missing: ["https://unpkg.com/x/y.js?v=1", "https://fonts.gstatic.com/a.woff2"] });
    expect(got.faults).toHaveLength(1);
    expect(got.note).toContain("One font or picture");
  });
});
