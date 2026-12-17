import { useSyncExternalStore } from "react";

export type Mode = "light" | "dark";
const KEY = "dore-console-theme";

function current(): Mode {
  return document.documentElement.dataset.theme === "dore-dark" ? "dark" : "light";
}

export function initTheme() {
  const saved = localStorage.getItem(KEY) as Mode | null;
  const mode = saved ?? (matchMedia("(prefers-color-scheme: dark)").matches ? "dark" : "light");
  document.documentElement.dataset.theme = mode === "dark" ? "dore-dark" : "dore-light";
}

export function setTheme(mode: Mode) {
  localStorage.setItem(KEY, mode);
  document.documentElement.dataset.theme = mode === "dark" ? "dore-dark" : "dore-light";
}

function subscribe(cb: () => void) {
  const mo = new MutationObserver(cb);
  mo.observe(document.documentElement, { attributes: true, attributeFilter: ["data-theme"] });
  return () => mo.disconnect();
}

export function useTheme(): Mode {
  return useSyncExternalStore(subscribe, current, () => "light");
}
