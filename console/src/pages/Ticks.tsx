import { BadgeCheck } from "lucide-react";
import { useInfiniteQuery, useQuery } from "@tanstack/react-query";
import { useState } from "react";
import { Empty, Head, Loaded, Seg } from "../components/ui";
import { get } from "../lib/api";
import { OURS, useModeration, useRoom } from "../lib/desk";
import { when } from "../lib/format";
import type { Community, Page, TickRow } from "../lib/types";
import { Row, useWaiting } from "./Waiting";
import { app } from "../lib/brand";

export function Ticks() {
  const { admin, open } = useRoom();
  const m = useModeration();
  const [show, setShow] = useState<"asked" | "has">("asked");
  const w = useWaiting(), asked = w.items.filter((x) => x.kind === "tick");
  const people = useQuery({ queryKey: ["ticks", "on"], queryFn: () => get<{ items: TickRow[] }>("/ticks?show=on") });
  const groups = useInfiniteQuery({
    queryKey: ["communities", "verified", "ticks"], queryFn: ({ pageParam }) => get<Page<Community>>(`/library/communities?tick=verified${pageParam && `&cursor=${pageParam}`}`),
    initialPageParam: "", getNextPageParam: (p) => p.next ?? undefined,
  });
  const have = groups.data?.pages.flatMap((p) => p.items).filter((c) => c.status === "active") ?? [];
  const count = people.data && groups.data ? ` ${people.data.items.length + have.length}${groups.hasNextPage ? "+" : ""}` : "";
  const line = (key: string, name: string, handle: string | null | undefined, text: string, see: (() => void) | null, take: (() => void) | null) => {
    const words = <><span><b>{name}</b> {handle && <span className="meta">@{handle}</span>}</span><em>{text}</em></>;
    return <li key={key} className="it nochk4"><BadgeCheck className="i" aria-hidden />{see ? <button className="o" onClick={see}>{words}</button> : <div className="o">{words}</div>}
      <div className="acts">{take && <button className="b stop" onClick={take}>Take away</button>}</div></li>;
  };
  return (
    <>
      <Head title="Ticks" sub={`Off for everyone at the start, except ${app()} and admins. People apply, you check who they are, and the tick shows only after you approve.`}>
        <Seg label="Show" value={show} onChange={setShow} options={[["asked", `Applied${w.ready ? ` ${asked.length}` : ""}`], ["has", `Has it${count}`]]} />
      </Head>
      {show === "asked" ? <Loaded q={w}>{asked.length ? <><ul className="its">{asked.map((x) => <Row key={x.id} w={x} />)}</ul>
        <p className="meta" style={{ marginTop: 12 }}>{admin ? "Tap a line to see the details they gave when they registered." : "Admins can also see the details people registered with."}</p></> : <Empty>Nobody is asking for the tick.</Empty>}</Loaded>
        : <Loaded q={people}><Loaded q={groups}><ul className="its">
          {have.filter((c) => c.owner === OURS).map((c) => line(c.id, c.name, c.handle, `${app()}’s own page. Always on`, () => open({ kind: "community", item: c }), null))}
          {people.data?.items.map((p) => line(p.uid, p.name || "No name", p.username, p.admin ? "Admin. Always on" : `A person. ${p.at ? `Given ${when(p.at)}` : "Has the tick"}`, admin ? () => open({ kind: "person", uid: p.uid }) : null, p.admin ? null : () => m.personTick(p, false)))}
          {have.filter((c) => c.owner !== OURS).map((c) => line(c.id, c.name, c.handle, `Community, run by ${c.owner_name || "someone without a name"}`, () => open({ kind: "community", item: c }), () => m.tick(c, false)))}
        </ul>{groups.hasNextPage && <div className="more"><button className="b" onClick={() => groups.fetchNextPage()}>Show more</button></div>}</Loaded></Loaded>}
    </>
  );
}
