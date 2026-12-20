import { useSyncExternalStore } from "react";

/** The app's two looks (light, black) plus a softer charcoal dark. */
export type Mode = "light" | "dark" | "black";
export const MODES: { value: Mode; label: string }[] = [
  { value: "black", label: "Black" }, { value: "dark", label: "Dark" }, { value: "light", label: "Light" },
];
const KEY = "dore-console-theme";

function read(): Mode {
  const t = document.documentElement.dataset.theme;
  return t === "dore-black" ? "black" : t === "dore-dark" ? "dark" : "light";
}

function apply(mode: Mode) {
  document.documentElement.dataset.theme = `dore-${mode}`;
}

export function initTheme() {
  let saved: string | null = null;
  try { saved = localStorage.getItem(KEY); } catch { /* storage off: use the system setting */ }
  const mode: Mode = saved === "light" || saved === "dark" || saved === "black"
    ? saved : matchMedia("(prefers-color-scheme: dark)").matches ? "black" : "light";
  apply(mode);
}

export function setTheme(mode: Mode) {
  try { localStorage.setItem(KEY, mode); } catch { /* not remembered, still applied */ }
  apply(mode);
}

function subscribe(cb: () => void) {
  const mo = new MutationObserver(cb);
  mo.observe(document.documentElement, { attributes: true, attributeFilter: ["data-theme"] });
  return () => mo.disconnect();
}

export function useTheme(): Mode {
  return useSyncExternalStore(subscribe, read, () => "light");
}
