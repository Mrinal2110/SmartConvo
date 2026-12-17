import { useQuery } from "@tanstack/react-query";
import { useEffect, useRef, useState } from "react";
import { get } from "../lib/api";
import { ErrorBox, Loading } from "./ui";

type P = { kind: "text"; title: string; text: string } | { kind: "file"; title: string; mime: string; size: number; url: string };

/** Shows a reported publication inside the console: PDFs drawn to canvas with PDF.js (no scripts, no
 *  forms, no live links), images as images, text as plain text. Each preview is written to the audit log. */
export function Preview({ pid }: { pid: string }) {
  const q = useQuery({ queryKey: ["preview", pid], queryFn: () => get<P>(`/publications/${pid}/preview`), staleTime: 8 * 60_000 });
  if (q.isLoading) return <Loading label="Fetching the file" />;
  if (q.error) return <ErrorBox error={q.error} />;
  const p = q.data!;
  if (p.kind === "text") return <pre className="whitespace-pre-wrap text-sm bg-base-200 rounded-box p-4 max-h-[60vh] overflow-y-auto">{p.text}</pre>;
  if (p.mime === "application/pdf") return <Pdf url={p.url} />;
  if (p.mime.startsWith("image/")) return <img src={p.url} alt={`Reported image: ${p.title}`} className="max-w-full rounded-box border hairline" referrerPolicy="no-referrer" />;
  if (p.mime === "text/plain") return <RemoteText url={p.url} />;
  return <p className="text-sm muted">This file type can't be shown here. Its title and report details are above.</p>;
}

function RemoteText({ url }: { url: string }) {
  const q = useQuery({ queryKey: ["text", url], queryFn: async () => (await fetch(url, { credentials: "omit", referrerPolicy: "no-referrer" })).text() });
  if (q.isLoading) return <Loading />;
  if (q.error) return <ErrorBox error={q.error} />;
  return <pre className="whitespace-pre-wrap text-sm bg-base-200 rounded-box p-4 max-h-[60vh] overflow-y-auto">{q.data}</pre>;
}

const MAX_PAGES = 20;

function Pdf({ url }: { url: string }) {
  const box = useRef<HTMLDivElement>(null);
  const [state, setState] = useState<{ pages: number; shown: number } | null>(null);
  const [err, setErr] = useState<unknown>(null);
  useEffect(() => {
    let cancelled = false;
    (async () => {
      try {
        const pdfjs = await import("pdfjs-dist");
        const worker = (await import("pdfjs-dist/build/pdf.worker.min.mjs?url")).default;
        pdfjs.GlobalWorkerOptions.workerSrc = worker;
        const doc = await pdfjs.getDocument({ url, enableXfa: false, isEvalSupported: false, withCredentials: false } as Parameters<typeof pdfjs.getDocument>[0]).promise;
        const shown = Math.min(doc.numPages, MAX_PAGES);
        if (cancelled) return;
        setState({ pages: doc.numPages, shown });
        const width = (box.current?.clientWidth ?? 480) - 2;
        for (let i = 1; i <= shown && !cancelled; i++) {
          const page = await doc.getPage(i);
          const base = page.getViewport({ scale: 1 });
          const viewport = page.getViewport({ scale: (width / base.width) * (window.devicePixelRatio || 1) });
          const canvas = document.createElement("canvas");
          canvas.width = viewport.width;
          canvas.height = viewport.height;
          canvas.style.width = "100%";
          canvas.className = "rounded-[8px] border hairline mb-3 bg-white";
          canvas.setAttribute("aria-label", `Page ${i}`);
          await page.render({ canvas, canvasContext: canvas.getContext("2d")!, viewport }).promise;
          box.current?.appendChild(canvas);
        }
      } catch (e) {
        if (!cancelled) setErr(e);
      }
    })();
    return () => {
      cancelled = true;
      if (box.current) box.current.innerHTML = "";
    };
  }, [url]);
  return (
    <div>
      {err ? <ErrorBox error={err} /> : null}
      {!state && !err && <Loading label="Drawing the pages" />}
      <div ref={box} />
      {state && state.pages > state.shown && <p className="text-xs muted">Showing the first {state.shown} of {state.pages} pages.</p>}
    </div>
  );
}
