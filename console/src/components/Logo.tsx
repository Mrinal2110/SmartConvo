import { useSyncExternalStore } from "react";
import { brand, watchBrand } from "../lib/brand";
import type { Brand } from "../lib/types";

/** The name and the logo of today. A change on the page Name and logo shows at once. */
export const useBrand = () => useSyncExternalStore(watchBrand, brand);

/** The symbol, in the text colour. */
export const Mark = ({ b, className }: { b: Brand; className?: string }) => (
  <svg className={className} viewBox={b.view} aria-hidden><path d={b.path} fillRule="evenodd" /></svg>
);

/** The name in its own letters, or as text when nobody drew it. */
export const Word = ({ b, className }: { b: Brand; className?: string }) => (b.word_path
  ? <svg className={`wd ${className ?? ""}`} viewBox={b.word_view} role="img" aria-label={b.name}><path d={b.word_path} fillRule="evenodd" /></svg>
  : <b className={className}>{b.name}</b>);

/** The name of today at the top of the panel. The symbol is the app's icon and stands nowhere else (Bru, 25 Dec). */
export const Logo = ({ className }: { className?: string }) => <span className={`lk ${className ?? ""}`}><Word b={useBrand()} /></span>;
