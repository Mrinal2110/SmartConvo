import { useQuery } from "@tanstack/react-query";
import { type FormEvent, useState } from "react";
import { Empty, Head, Loaded, Problem, useDesk } from "../components/ui";
import { del, get, post } from "../lib/api";
import { useRoom } from "../lib/desk";
import { ROLE_NAME, when } from "../lib/format";
import type { Role, StaffRow } from "../lib/types";
import { app } from "../lib/brand";

const ROLES: [Role, string][] = [
  ["writer", "Only posts: articles, files and code pins, in your own communities. Sees and takes down only their own posts, and nothing else here."],
  ["moderator", "Handles reports, communities, posts and hashtags. Never sees people’s details, and can’t post or change settings."],
  ["admin", "Can do everything, also adding and removing people here."],
];

export function Staff() {
  const { me } = useRoom();
  const { ask, say } = useDesk();
  const q = useQuery({ queryKey: ["staff"], queryFn: () => get<{ items: StaffRow[] }>("/staff") });
  const [email, setEmail] = useState("");
  const [role, setRole] = useState<Role>("writer");
  const [err, setErr] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);
  const add = async (e: FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setErr(null);
    try {
      await post("/staff", { email: email.trim(), role });
      say(`Made ${email.trim()} ${role === "admin" ? "an admin" : `a ${role}`}`);
      setEmail("");
      await q.refetch();
    } catch (x) { setErr(x); } finally { setBusy(false); }
  };
  const remove = (s: StaffRow) => ask({
    title: `Take away ${s.email ?? "this person"}’s role?`, body: "They lose this panel on their next tap. Google asks you to sign in again first.", yes: "Take away", stop: true,
    run: async () => { await del(`/staff/${s.uid}`); say(`Took away ${s.email ? `${s.email}’s` : "their"} role`); },
  });
  return (
    <>
      <Head title="Team" sub="Who can sign in to this panel, and what each of them can do." />
      <section>
        <h2 style={{ marginBottom: 12 }}>Add someone</h2>
        <form className="form staffadd" onSubmit={add}>
          <label className="lb">Google account<input className="f" type="email" required placeholder="name@gmail.com" value={email} onChange={(e) => setEmail(e.target.value)} /></label>
          <label className="lb">Role<select className="f" value={role} onChange={(e) => setRole(e.target.value as Role)}>{ROLES.map(([r]) => <option key={r} value={r}>{ROLE_NAME[r]}</option>)}</select></label>
          <button className="b k" disabled={busy}>{busy ? "Working" : "Add"}</button>
        </form>
        {!!err && <Problem error={err} />}
        <p className="meta" style={{ marginTop: 10 }}>They sign in to {app()} with Google once first. Then they open {location.host || "this panel"} and sign in with the same account.</p>
      </section>
      <Loaded q={q}>{ROLES.map(([r, about]) => {
        const L = q.data?.items.filter((s) => s.active && s.role === r) ?? [];
        return (
          <section key={r}><div className="sh"><h2>{ROLE_NAME[r]}s</h2><span className="meta num">{L.length}</span></div><p className="sub" style={{ marginBottom: 8 }}>{about}</p>
            {L.length ? <ul className="reg">{L.map((s) => (
              <li key={s.uid}><div className="t"><b>{s.email ?? s.uid.slice(0, 8)}</b><span className="meta">Since {when(s.granted_at)}</span></div>
                {s.uid === me.uid ? <span className="meta">You</span> : <button className="b stop" onClick={() => remove(s)}>Take away</button>}</li>
            ))}</ul> : <Empty>Nobody yet.</Empty>}</section>
        );
      })}</Loaded>
    </>
  );
}
