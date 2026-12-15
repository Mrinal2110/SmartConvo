// Direct phone access to Firestore and Storage, bypassing the server: what each fake account can read,
// and that nobody can write. Run inside `firebase emulators:exec --only firestore,storage`.
import { after, before, test } from "node:test";
import { readFileSync } from "node:fs";
import { assertFails, assertSucceeds, initializeTestEnvironment } from "@firebase/rules-unit-testing";
import { collection, doc, getDoc, getDocs, limit, query, setDoc, updateDoc, where } from "firebase/firestore";
import { getBytes, ref, uploadString } from "firebase/storage";

let env;
const as = (uid) => env.authenticatedContext(uid, { firebase: { sign_in_provider: "google.com" } }).firestore();
const asGuest = (uid) => env.authenticatedContext(uid, { firebase: { sign_in_provider: "anonymous" } }).firestore();

before(async () => {
  env = await initializeTestEnvironment({
    projectId: "demo-dore-rules",
    firestore: { rules: readFileSync("../firestore.rules", "utf8") },
    storage: { rules: readFileSync("../storage.rules", "utf8") },
  });
  await env.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await setDoc(doc(db, "communities/c1"), { handle: "gvs", owner_uid: "owner", admins: ["admin"], status: "active" });
    await setDoc(doc(db, "communities/c2"), { handle: "hidden", owner_uid: "rival", admins: [], status: "hidden" });
    await setDoc(doc(db, "publications/p1"), { community_id: "c1", status: "ready", title: "Fees" });
    await setDoc(doc(db, "publications/p2"), { community_id: "c1", status: "draft", title: "Draft" });
    await setDoc(doc(db, "follows/follower_c1"), { uid: "follower", community_id: "c1" });
    await setDoc(doc(db, "notes/n1"), { community_id: "c1", requester_uid: "follower", question: "Late fee?" });
    await setDoc(doc(db, "users/follower/inbox/r_n1"), { kind: "note_reply", note_id: "n1" });
    await setDoc(doc(db, "handles/gvs"), { community_id: "c1" });
    await setDoc(doc(db, "push_tokens/t1"), { uid: "follower", token: "x" });
    await uploadString(ref(ctx.storage(), "communities/c1/publications/p1/original"), "hello");
  });
});
after(async () => env && env.cleanup());

test("signed-out phones read nothing", async () => {
  const db = env.unauthenticatedContext().firestore();
  await assertFails(getDoc(doc(db, "communities/c1")));
  await assertFails(getDoc(doc(db, "publications/p1")));
});

test("guest (anonymous) accounts read nothing, not even their own follows", async () => {
  await assertFails(getDoc(doc(asGuest("follower"), "communities/c1")));
  await assertFails(getDoc(doc(asGuest("follower"), "publications/p1")));
  await assertFails(getDoc(doc(asGuest("follower"), "follows/follower_c1")));
});

test("active communities and ready publications are readable when signed in", async () => {
  await assertSucceeds(getDoc(doc(as("stranger"), "communities/c1")));
  await assertSucceeds(getDoc(doc(as("stranger"), "publications/p1")));
  await assertSucceeds(getDocs(query(collection(as("stranger"), "publications"), where("status", "==", "ready"), limit(10))));
  await assertFails(getDoc(doc(as("stranger"), "communities/c2")));
});

test("drafts: only the community's owner and admins", async () => {
  await assertSucceeds(getDoc(doc(as("owner"), "publications/p2")));
  await assertSucceeds(getDoc(doc(as("admin"), "publications/p2")));
  await assertFails(getDoc(doc(as("follower"), "publications/p2")));
  await assertFails(getDoc(doc(as("rival"), "publications/p2")));
  await assertFails(getDocs(query(collection(as("follower"), "publications"), limit(10))));
});

test("notes: the asker and the publisher side only", async () => {
  await assertSucceeds(getDoc(doc(as("follower"), "notes/n1")));
  await assertSucceeds(getDoc(doc(as("owner"), "notes/n1")));
  await assertSucceeds(getDoc(doc(as("admin"), "notes/n1")));
  await assertFails(getDoc(doc(as("stranger"), "notes/n1")));
  await assertFails(getDoc(doc(as("rival"), "notes/n1")));
});

test("follows and inbox: own only", async () => {
  await assertSucceeds(getDoc(doc(as("follower"), "follows/follower_c1")));
  await assertFails(getDoc(doc(as("stranger"), "follows/follower_c1")));
  await assertSucceeds(getDoc(doc(as("follower"), "users/follower/inbox/r_n1")));
  await assertFails(getDoc(doc(as("owner"), "users/follower/inbox/r_n1")));
});

test("server-only collections are closed", async () => {
  for (const path of ["handles/gvs", "push_tokens/t1", "counters/x", "requests/x", "reports/x", "outbox/x"]) {
    await assertFails(getDoc(doc(as("owner"), path)));
  }
});

test("no phone can write anything, not even the owner", async () => {
  await assertFails(setDoc(doc(as("owner"), "publications/p3"), { community_id: "c1", status: "ready" }));
  await assertFails(updateDoc(doc(as("owner"), "communities/c1"), { verified: true }));
  await assertFails(updateDoc(doc(as("follower"), "communities/c1"), { admins: ["follower"] }));
  await assertFails(setDoc(doc(as("follower"), "follows/follower_c2"), { uid: "follower", community_id: "c2" }));
  await assertFails(updateDoc(doc(as("owner"), "notes/n1"), { reply: "forged" }));
  await assertFails(setDoc(doc(as("stranger"), "handles/taken"), { community_id: "x" }));
  await assertFails(setDoc(doc(as("follower"), "users/follower/inbox/fake"), { kind: "note_reply" }));
});

test("storage: no direct reads or writes, signed links only", async () => {
  const st = env.authenticatedContext("owner").storage();
  await assertFails(getBytes(ref(st, "communities/c1/publications/p1/original")));
  await assertFails(uploadString(ref(st, "communities/c1/publications/p9/original"), "x"));
});
