import { LOGO_PATHS, LOGO_VIEWBOX } from "./logoPaths";

/** The dore logo in the text colour, the same drawing as in the app. */
export function Logo({ className }: { className?: string }) {
  return (
    <svg className={className} viewBox={LOGO_VIEWBOX} role="img" aria-label="dore">
      {LOGO_PATHS.map((d) => <path key={d} d={d} fillRule="evenodd" />)}
    </svg>
  );
}
