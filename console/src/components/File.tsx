import { useQuery } from "@tanstack/react-query";
import { useEffect, useRef, useState } from "react";
import { get } from "../lib/api";
import { Problem, Seg, Wait } from "./ui";

type P = { kind: "text"; title: string; text: string } | { kind: "file"; title: string; mime: string; size: number; url: string; /** How many files the post has. */ files?: number };

/** A posted file, opened only when staff ask for it, because every opening is written in Record. */
export function File({ pid }: { pid: string }) {
  const [open, setOpen] = useState(false);
  return (
    <div>
      <h3 style={{ marginBottom: 8 }}>The file</h3>
      {open ? <Contents pid={pid} /> : <button className="b" onClick={() => setOpen(true)}>Open it here</button>}
      <p className="meta" style={{ marginTop: 6 }}>Opening a file is written in Record.</p>
    </div>
  );
}

/** PDFs drawn to canvas with PDF.js (no scripts, no forms, no live links), images as images, text as plain text. */
function Contents({ pid }: { pid: string }) {
  const [file, setFile] = useState(0);
  const [count, setCount] = useState(1);
  return (
    <>
      {count > 1 && <div style={{ marginBottom: 10 }}><Seg label="File" value={file} onChange={setFile} options={Array.from({ length: count }, (_, i) => [i, `File ${i + 1}`] as const)} /></div>}
      <One key={file} pid={pid} file={file} counted={setCount} />
    </>
  );
}

function One({ pid, file, counted }: { pid: string; file: number; counted: (n: number) => void }) {
  const q = useQuery({ queryKey: ["preview", pid, file], queryFn: () => get<P>(`/publications/${pid}/preview${file ? `?file=${file}` : ""}`), staleTime: Infinity });
  const files = q.data?.kind === "file" ? q.data.files : undefined;
  useEffect(() => { if (files) counted(files); }, [files, counted]);
  if (q.isLoading) return <Wait>Fetching the file</Wait>;
  if (q.error) return <Problem error={q.error} />;
  const p = q.data!;
  if (p.kind === "text") return <pre className="quote pre">{p.text}</pre>;
  if (p.mime === "application/pdf") return <Pdf url={p.url} />;
  if (p.mime.startsWith("image/")) return <div className="pages"><img src={p.url} alt={p.title} referrerPolicy="no-referrer" /></div>;
  // Web pages and code are only ever shown as their text here, never run.
  if (p.mime.startsWith("text/") || CODE.has(p.mime)) return <RemoteText url={p.url} />;
  return <p className="meta">This type of file can’t be shown here. <a className="link" href={p.url} rel="noreferrer">Download it to check</a>, and only open it if you trust it.</p>;
}

function RemoteText({ url }: { url: string }) {
  const q = useQuery({ queryKey: ["text", url], staleTime: Infinity, queryFn: async () => (await fetch(url, { credentials: "omit", referrerPolicy: "no-referrer" })).text() });
  if (q.isLoading) return <Wait />;
  if (q.error) return <Problem error={q.error} />;
  return <pre className="quote pre">{q.data}</pre>;
}

const CODE = new Set(["application/json", "application/javascript", "application/x-python"]);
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
      {err ? <Problem error={err} /> : null}
      {!state && !err && <Wait>Drawing the pages</Wait>}
      <div className="pages" ref={box} />
      {state && state.pages > state.shown && <p className="meta">Showing the first {state.shown} of {state.pages} pages.</p>}
    </div>
  );
}
