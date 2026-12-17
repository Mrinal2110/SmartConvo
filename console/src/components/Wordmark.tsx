import { wordmark } from "../tokens.generated";

/** The DoRe name: lowercase script, ink colour. The face comes from design/tokens.json (font.wordmark). */
export function Wordmark({ size = 34, label }: { size?: number; label?: string }) {
  return (
    <span className="inline-flex items-baseline gap-2 select-none" aria-label={label ? `dore ${label}` : "dore"}>
      <span
        aria-hidden
        style={{ fontFamily: "var(--dore-font-wordmark)", fontSize: size, lineHeight: 1, letterSpacing: 0 }}
        className="text-base-content"
      >
        {wordmark.text}
      </span>
      {label && <span aria-hidden className="eyebrow">{label}</span>}
    </span>
  );
}
