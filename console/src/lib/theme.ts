/** Light, dark, or whatever the computer uses. Remembered in this browser. */
export type Look = "" | "light" | "dark";
const KEY = "folenzo-admin-look";

export function savedLook(): Look {
  try {
    const v = localStorage.getItem(KEY);
    return v === "light" || v === "dark" ? v : "";
  } catch {
    return ""; // storage is off: follow the computer
  }
}

export function setLook(look: Look) {
  if (look) document.documentElement.dataset.theme = look;
  else delete document.documentElement.dataset.theme;
  try { localStorage.setItem(KEY, look); } catch { /* applied, not remembered */ }
}
