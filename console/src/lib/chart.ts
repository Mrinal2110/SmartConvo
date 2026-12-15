// Series colours for the three platforms. Brand-warm but distinct; validated with the dataviz palette
// checks (lightness band, chroma floor, colour-blind and normal-vision separation, contrast) on the
// canvas colour of each theme. Text never takes these colours: labels stay in ink.
export const SERIES = {
  light: { android: "#2E6FCC", ios: "#B07D1E", windows: "#B4477A" },
  dark: { android: "#4F8BE6", ios: "#C2912F", windows: "#D0629A" },
} as const;
