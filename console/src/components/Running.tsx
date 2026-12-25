import { useEffect, useRef } from "react";
import { type Pin, shown } from "../lib/pin";

/** The code, running in a frame that knows nothing of the panel: another origin, no sign-in, no calls home (firebase.json, "/pin"). */
export function Running({ pin, onError }: { pin: Extract<Pin, { page: string }>; onError: (t: string) => void }) {
  const ref = useRef<HTMLIFrameElement>(null);
  useEffect(() => {
    const hear = (e: MessageEvent) => {
      const to = ref.current?.contentWindow;
      if (!to || e.source !== to) return;
      const d = e.data as { pinReady?: boolean; folenzoError?: string } | null;
      if (d?.pinReady) to.postMessage({ pin: shown(pin) }, "*"); // a sealed frame has no name to send to
      if (typeof d?.folenzoError === "string") onError(`The code has a problem: ${d.folenzoError.slice(0, 160)}.`);
    };
    addEventListener("message", hear);
    return () => removeEventListener("message", hear);
  }, [pin, onError]);
  return <iframe ref={ref} title="Your code, running" sandbox="allow-scripts allow-forms" src={import.meta.env.DEV ? "/pin.html" : "/pin"} />;
}
