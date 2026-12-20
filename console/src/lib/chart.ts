import type { Mode } from "./theme";

// Series colours for the three platforms and for any three-part split (outcomes, reasons). Slots 1-3 of the
// dataviz reference palette (blue, orange, aqua): they pass every check for all pairs on the card colour of
// each theme (white, #1B1B1F, #121212). On white, orange and aqua sit under 3:1, so every chart that uses
// them also names its parts in text (legend with values) and offers a table. Text never takes these colours.
const LIGHT = ["#257de0", "#f47230", "#00b894"] as const;
const DARK = ["#338ced", "#e76624", "#00a888"] as const;

export const slots = (mode: Mode): readonly string[] => (mode === "light" ? LIGHT : DARK);

export const SERIES_FOR = (mode: Mode) => {
  const s = slots(mode);
  return { android: s[0], ios: s[1], windows: s[2] } as const;
};

/** One-series charts (bars, sparklines) use the app's blue. */
export const ONE = "var(--dore-accent)";
