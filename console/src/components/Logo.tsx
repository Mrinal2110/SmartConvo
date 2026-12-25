import { useSyncExternalStore } from "react";
import { brand, watchBrand } from "../lib/brand";
import type { Brand } from "../lib/types";

/** The name and the logo of today. A change on the page Name and logo shows at once. */
export const useBrand = () => useSyncExternalStore(watchBrand, brand);

/** The logo alone, in the text colour. */
export const Mark = ({ b, className }: { b: Brand; className?: string }) => (
  <svg className={className} viewBox={b.view} aria-hidden><path d={b.path} fillRule="evenodd" /></svg>
);

/** The logo with the name beside it. */
export function Logo({ className }: { className?: string }) {
  const b = useBrand();
  return <span className={`lk ${className ?? ""}`}><Mark b={b} /><b>{b.name}</b></span>;
}
