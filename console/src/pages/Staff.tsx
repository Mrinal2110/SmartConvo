import { useQuery } from "@tanstack/react-query";
import { type FormEvent, useState } from "react";
import { Head, Loaded, Problem, useDesk } from "../components/ui";
import { del, get, post } from "../lib/api";
import { useRoom } from "../lib/desk";
import { when } from "../lib/format";
import type { Role, StaffRow } from "../lib/types";
import { app } from "../lib/brand";

export function Staff() {
  const { me } = useRoom();
  const { ask, say } = useDesk();
  const q = useQuery({ queryKey: ["staff"], queryFn: () => get<{ items: StaffRow[] }>("/staff") });
  const [email, setEmail] = useState("");
  const [role, setRole] = useState<Role>("moderator");
  const [err, setErr] = useState<unknown>(null);
  const [busy, setBusy] = useState(false);
  const add = async (e: FormEvent) => {
    e.preventDefault();
    setBusy(true);
    setErr(null);
    try {
      await post("/staff", { email: email.trim(), role });
      say(`Made ${email.trim()} ${role === "admin" ? "an admin" : "a moderator"}`);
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
      <Head title="Staff" sub="Admins can do everything. Moderators handle reports, communities, posts and hashtags, and never see people’s details." />
      <Loaded q={q}><ul className="reg">{q.data?.items.filter((s) => s.active).map((s) => (
        <li key={s.uid}><div className="t"><b>{s.email ?? s.uid.slice(0, 8)}</b><span className="meta">Since {when(s.granted_at)}</span></div>
          <span>{s.role === "admin" ? "Admin" : "Moderator"}</span>{s.uid === me.uid ? <span className="meta">You</span> : <button className="b stop" onClick={() => remove(s)}>Take away</button>}</li>
      ))}</ul></Loaded>
      <section>
        <h2 style={{ marginBottom: 12 }}>Add someone</h2>
        <form className="form staffadd" onSubmit={add}>
          <label className="lb">Google account<input className="f" type="email" required placeholder="name@gmail.com" value={email} onChange={(e) => setEmail(e.target.value)} /></label>
          <label className="lb">Role<select className="f" value={role} onChange={(e) => setRole(e.target.value as Role)}><option value="moderator">Moderator</option><option value="admin">Admin</option></select></label>
          <button className="b k" disabled={busy}>{busy ? "Working" : "Add"}</button>
        </form>
        {!!err && <Problem error={err} />}
        <p className="meta" style={{ marginTop: 10 }}>They must have signed in to {app()} once. Google asks you to sign in again first.</p>
      </section>
    </>
  );
}
