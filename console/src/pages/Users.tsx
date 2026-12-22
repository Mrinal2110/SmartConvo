import { IconSearch } from "@tabler/icons-react";
import { useInfiniteQuery, useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useState } from "react";
import { Badge, Card, Drawer, Empty, ErrorBox, Loading, PageHeader, ReasonDialog } from "../components/ui";
import { del, get, post, qs } from "../lib/api";
import { PLATFORM_LABEL, when } from "../lib/format";
import type { Page, Platform, UserRow } from "../lib/types";

const PROVIDER: Record<string, string> = { "google.com": "Google", phone: "Phone", password: "Email", anonymous: "Guest" };

export function Users({ toast, me }: { toast: (m: string) => void; me: string }) {
  const [input, setInput] = useState("");
  const [search, setSearch] = useState("");
  const [open, setOpen] = useState<string | null>(null);
  const q = useInfiniteQuery({
    queryKey: ["users", search],
    queryFn: ({ pageParam }) => get<Page<UserRow>>(`/users${qs({ q: search, cursor: pageParam })}`),
    initialPageParam: "" as string,
    getNextPageParam: (p) => p.next ?? undefined,
  });
  const items = q.data?.pages.flatMap((p) => p.items) ?? [];
  return (
    <>
      <PageHeader title="Users" sub="Accounts, newest first. Emails stay masked unless you reveal one, and every reveal is logged.">
        <form className="join" onSubmit={(e) => { e.preventDefault(); setSearch(input.trim()); }}>
          <input className="input input-sm join-item w-64" placeholder="Exact email or account id" value={input}
            onChange={(e) => setInput(e.target.value)} aria-label="Find an account" />
          <button className="btn btn-sm join-item" aria-label="Search"><IconSearch size={16} stroke={1.5} /></button>
        </form>
        {search && <button className="btn btn-ghost btn-sm" onClick={() => { setSearch(""); setInput(""); }}>Clear</button>}
      </PageHeader>
      {q.isLoading && <Loading />}
      {q.error && <ErrorBox error={q.error} />}
      {q.data && !items.length && <Card><Empty>{search ? "No account with exactly that email or id." : "No accounts yet."}</Empty></Card>}
      {!!items.length && (
        <Card className="p-0 overflow-x-auto">
          <table className="table">
            <thead><tr><th>Account</th><th>Sign-in</th><th>Details</th><th>Created</th><th>Last seen in the app</th><th className="text-right">Strikes</th><th>Status</th></tr></thead>
            <tbody>{items.map((u) => {
              const seen = Object.entries(u.usage).map(([p, v]) => ({ p: p as Platform, ...v! }))
                .sort((a, b) => (b.last_seen ?? "").localeCompare(a.last_seen ?? ""));
              return (
                <tr key={u.uid} className="hover:bg-base-200 cursor-pointer" tabIndex={0} onClick={() => setOpen(u.uid)}
                  onKeyDown={(e) => e.key === "Enter" && setOpen(u.uid)}>
                  <td><div className="font-mono text-xs">{u.uid.slice(0, 8)}</div><div className="muted text-xs">{u.email_masked || "no email"}</div></td>
                  <td>{u.providers.map((p) => PROVIDER[p] ?? p).join(", ") || "–"}</td>
                  <td className="space-x-1 whitespace-nowrap">{u.details_given ? "Given" : <span className="muted">Not yet</span>}{u.community && <Badge>Community</Badge>}</td>
                  <td className="muted whitespace-nowrap">{when(u.created_at)}</td>
                  <td className="whitespace-nowrap">{seen.length ? `${PLATFORM_LABEL[seen[0].p]} ${seen[0].app_version ?? ""} · ${when(seen[0].last_seen)}` : <span className="muted">Not sharing usage</span>}</td>
                  <td className="text-right tabular-nums">{u.strikes}</td>
                  <td className="space-x-1">{u.disabled && <Badge tone="danger">Disabled</Badge>}{u.role && <Badge tone="gold">{u.role}</Badge>}{!u.exists && <Badge>Deleted</Badge>}</td>
                </tr>
              );
            })}</tbody>
          </table>
        </Card>
      )}
      {q.hasNextPage && <div className="flex justify-center mt-4"><button className="btn btn-sm" onClick={() => q.fetchNextPage()}>Load more</button></div>}
      {open && <UserDrawer uid={open} me={me} onClose={() => setOpen(null)} toast={toast} />}
    </>
  );
}

function UserDrawer({ uid, me, onClose, toast }: { uid: string; me: string; onClose: () => void; toast: (m: string) => void }) {
  const qc = useQueryClient();
  const q = useQuery({ queryKey: ["user", uid], queryFn: () => get<UserRow>(`/users/${uid}`) });
  const [email, setEmail] = useState<string | null>(null);
  const [mobile, setMobile] = useState<string | null>(null);
  const [ask, setAsk] = useState<null | "reveal" | "mobile" | "allow" | "block" | "disable" | "enable" | "strikes" | "delete">(null);
  const done = (msg: string, close = false) => {
    toast(msg);
    setAsk(null);
    qc.invalidateQueries({ queryKey: ["users"] });
    qc.invalidateQueries({ queryKey: ["user", uid] });
    qc.invalidateQueries({ queryKey: ["audit"] });
    if (close) onClose();
  };
  const m = useMutation({
    mutationFn: async ({ kind, reason }: { kind: NonNullable<typeof ask>; reason: string }) => {
      if (kind === "reveal") return setEmail((await post<{ email: string }>(`/users/${uid}/reveal-email`, { reason })).email);
      if (kind === "mobile") return setMobile((await post<{ mobile: string }>(`/users/${uid}/reveal-mobile`, { reason })).mobile);
      if (kind === "allow" || kind === "block") return post(`/users/${uid}/access`, { community: kind === "allow", reason })
        .then(() => done(kind === "allow" ? "Community allowed." : "Community taken away."));
      if (kind === "disable") return post(`/users/${uid}/disable`, { reason }).then(() => done("Account disabled and signed out everywhere."));
      if (kind === "enable") return post(`/users/${uid}/enable`, { reason }).then(() => done("Account enabled."));
      if (kind === "strikes") return post(`/users/${uid}/strikes/reset`, { reason }).then(() => done("Strikes reset."));
      return del(`/users/${uid}`, { confirm: uid, reason }).then(() => done("Account and its data deleted.", true));
    },
    onSuccess: () => setAsk(null),
  });
  const u = q.data;
  const self = uid === me;
  return (
    <Drawer open onClose={onClose} title={`Account ${uid.slice(0, 8)}`} footer={u && u.exists && !self ? (
      <>
        {m.error && <span className="text-error text-sm mr-auto self-center">{(m.error as Error).message}</span>}
        {u.strikes > 0 && <button className="btn btn-ghost btn-sm" onClick={() => setAsk("strikes")}>Reset strikes</button>}
        {u.disabled ? <button className="btn btn-sm" onClick={() => setAsk("enable")}>Enable</button>
          : <button className="btn btn-sm" onClick={() => setAsk("disable")}>Disable</button>}
        <button className="btn btn-error btn-sm" onClick={() => setAsk("delete")}>Delete account and data</button>
      </>
    ) : undefined}>
      {q.isLoading && <Loading />}
      {q.error && <ErrorBox error={q.error} />}
      {u && (
        <>
          <dl className="grid grid-cols-[8rem_1fr] gap-y-2 text-sm">
            <dt className="muted">Account id</dt><dd className="font-mono text-xs self-center break-all">{u.uid}</dd>
            <dt className="muted">Email</dt>
            <dd>{email ?? u.email_masked ?? "–"} {!email && u.email_masked && (
              <button className="link link-hover text-xs ml-2" onClick={() => setAsk("reveal")}>Reveal</button>)}</dd>
            <dt className="muted">Sign-in</dt><dd>{u.providers.map((p) => PROVIDER[p] ?? p).join(", ") || "–"}</dd>
            <dt className="muted">Created</dt><dd>{when(u.created_at)}</dd>
            <dt className="muted">Last sign-in</dt><dd>{when(u.last_sign_in)}</dd>
            <dt className="muted">Strikes</dt><dd>{u.strikes}</dd>
            <dt className="muted">Status</dt><dd>{u.disabled ? <Badge tone="danger">Disabled</Badge> : "Active"}{u.role && <span className="ml-2"><Badge tone="gold">{u.role}</Badge></span>}</dd>
          </dl>
          <h3 className="eyebrow mt-6 mb-2">Registration</h3>
          {u.registration ? (
            <dl className="grid grid-cols-[8rem_1fr] gap-y-2 text-sm">
              <dt className="muted">Name</dt><dd>{[u.registration.first_name, u.registration.last_name].filter(Boolean).join(" ") || "–"}</dd>
              <dt className="muted">Mobile</dt>
              <dd>{(mobile ?? u.registration.mobile_masked) || "–"} {!mobile && u.registration.mobile_masked && (
                <button className="link link-hover text-xs ml-2" onClick={() => setAsk("mobile")}>Reveal</button>)}</dd>
              <dt className="muted">Place</dt><dd>{[u.registration.city, u.registration.state, u.registration.country].filter(Boolean).join(", ") || "–"}</dd>
              <dt className="muted">Completed</dt><dd>{u.registration.completed_at ? when(u.registration.completed_at) : "Not yet"}</dd>
            </dl>
          ) : <p className="text-sm muted">No details yet.</p>}
          {u.space && (
            <>
              <h3 className="eyebrow mt-6 mb-2">My Space</h3>
              <p className="text-sm tabular-nums">{([["files", "files"], ["pages", "pages"], ["words", "words"], ["pictures", "pictures"], ["tables", "tables"], ["topics", "topics"]] as const)
                .map(([k, label]) => `${u.space![k].toLocaleString("en-IN")} ${label}`).join(", ")}</p>
              <p className="text-xs muted mt-1">Totals only. File names and text stay on the phone.</p>
            </>
          )}
          <h3 className="eyebrow mt-6 mb-2">In the apps</h3>
          {Object.keys(u.usage).length ? (
            <table className="table table-sm">
              <thead><tr><th>Platform</th><th>Version</th><th>First seen</th><th>Last seen</th></tr></thead>
              <tbody>{Object.entries(u.usage).map(([p, v]) => (
                <tr key={p}><td>{PLATFORM_LABEL[p as Platform]}</td><td>{v?.app_version ?? "–"}</td><td>{when(v?.first_seen)}</td><td>{when(v?.last_seen)}</td></tr>
              ))}</tbody>
            </table>
          ) : <p className="text-sm muted">This person doesn't share usage stats.</p>}
          <h3 className="eyebrow mt-6 mb-2">Community</h3>
          <div className="flex items-start justify-between gap-4 mb-3">
            <div className="text-sm">
              <span className="font-medium">{u.community_access?.on ? "Allowed" : "Not allowed"}</span>
              {u.community_access?.at && <span className="muted"> · {when(u.community_access.at)}{u.community_access.by && ` by ${u.community_access.by}`}</span>}
              <span className="text-xs muted block">This matters only while "Lock Home and Community" is on in Settings.</span>
            </div>
            <button className="btn btn-sm" disabled={!u.exists} onClick={() => setAsk(u.community_access?.on ? "block" : "allow")}>
              {u.community_access?.on ? "Take away" : "Allow"}</button>
          </div>
          <p className="text-sm">{u.publications ?? 0} publication{u.publications === 1 ? "" : "s"} written.</p>
          {!!u.communities?.length && <ul className="text-sm mt-2 space-y-1">{u.communities.map((c) => <li key={c.id}>Owns @{c.handle} <span className="muted">({c.status})</span></li>)}</ul>}
          {self && <p className="text-xs muted mt-6">This is your own account, so changes to it are turned off here.</p>}
        </>
      )}
      <ReasonDialog open={ask === "reveal"} title="Reveal this email?" confirm="Reveal" needNote busy={m.isPending}
        body="Only do this for a support or erasure request. The reveal and your note go in the audit log."
        onCancel={() => setAsk(null)} onConfirm={({ note }) => m.mutate({ kind: "reveal", reason: note })} />
      <ReasonDialog open={ask === "mobile"} title="Reveal this mobile number?" confirm="Reveal" needNote busy={m.isPending}
        body="Only do this for a support or erasure request. The reveal and your note go in the audit log."
        onCancel={() => setAsk(null)} onConfirm={({ note }) => m.mutate({ kind: "mobile", reason: note })} />
      <ReasonDialog open={ask === "allow"} title="Allow Community?" confirm="Allow" needNote busy={m.isPending}
        body="They can open Community, follow, make communities and publish. They also need to have given their details."
        onCancel={() => setAsk(null)} onConfirm={({ note }) => m.mutate({ kind: "allow", reason: note })} />
      <ReasonDialog open={ask === "block"} danger title="Take Community away?" confirm="Take away" needNote busy={m.isPending}
        body="Community closes for them while the lock is on, including any community they run. Home is not affected."
        onCancel={() => setAsk(null)} onConfirm={({ note }) => m.mutate({ kind: "block", reason: note })} />
      <ReasonDialog open={ask === "disable"} danger title="Disable this account?" confirm="Disable" needNote busy={m.isPending}
        body="They are signed out on every device and can't sign in until you enable the account again."
        onCancel={() => setAsk(null)} onConfirm={({ note }) => m.mutate({ kind: "disable", reason: note })} />
      <ReasonDialog open={ask === "enable"} title="Enable this account?" confirm="Enable" busy={m.isPending}
        onCancel={() => setAsk(null)} onConfirm={({ note }) => m.mutate({ kind: "enable", reason: note })} />
      <ReasonDialog open={ask === "strikes"} title="Reset strikes?" confirm="Reset" busy={m.isPending}
        body="The account gets its normal daily limits back." onCancel={() => setAsk(null)}
        onConfirm={({ note }) => m.mutate({ kind: "strikes", reason: note })} />
      <ReasonDialog open={ask === "delete"} danger title="Delete this account and its data?" confirm="Delete for good"
        busy={m.isPending} typeToConfirm={uid} needNote
        body={<>This removes the sign-in, analytics, follows, questions, push tokens and every community this person owns with all its publications and files. <b>It can't be undone.</b> Google will ask you to sign in again first.</>}
        onCancel={() => setAsk(null)} onConfirm={({ note }) => m.mutate({ kind: "delete", reason: note })} />
    </Drawer>
  );
}
