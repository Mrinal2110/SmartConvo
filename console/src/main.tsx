import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { StrictMode } from "react";
import { createRoot } from "react-dom/client";
import { App } from "./App";
import "./index.css";
import { brand, watchBrand } from "./lib/brand";
import { savedLook, setLook } from "./lib/theme";

setLook(savedLook());
/** The picture on the browser's tab: today's logo, black or white with the computer's theme. */
const tab = () => {
  const { view, path } = brand();
  const [x, y, w, h] = view.split(" ").map(Number) as [number, number, number, number], side = Math.max(w, h);
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="${x - (side - w) / 2} ${y - (side - h) / 2} ${side} ${side}"><style>path{fill:#131415}@media(prefers-color-scheme:dark){path{fill:#fff}}</style><path fill-rule="evenodd" d="${path}"/></svg>`;
  document.querySelector<HTMLLinkElement>('link[rel="icon"]')!.href = `data:image/svg+xml,${encodeURIComponent(svg)}`;
};
tab();
watchBrand(tab);
const client = new QueryClient({
  defaultOptions: { queries: { staleTime: 30_000, refetchOnWindowFocus: false, retry: (n, e) => n < 1 && !(e as { status?: number }).status } },
});
createRoot(document.getElementById("root")!).render(
  <StrictMode>
    <QueryClientProvider client={client}>
      <App />
    </QueryClientProvider>
  </StrictMode>,
);
