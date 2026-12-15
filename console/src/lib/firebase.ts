// Google sign-in for staff. The session lives only in this browser tab (closing it signs out), and every
// API call carries the Firebase ID token plus an App Check token (reCAPTCHA Enterprise) when configured.
import { type FirebaseApp, initializeApp } from "firebase/app";
import { type AppCheck, getToken, initializeAppCheck, ReCaptchaEnterpriseProvider } from "firebase/app-check";
import {
  type Auth,
  browserSessionPersistence,
  getAuth,
  GoogleAuthProvider,
  onIdTokenChanged,
  reauthenticateWithPopup,
  setPersistence,
  signInWithPopup,
  signOut as fbSignOut,
  type User,
} from "firebase/auth";

type Config = { apiKey: string; authDomain: string; projectId: string; appId: string };

let app: FirebaseApp | null = null;
let auth: Auth | null = null;
let appCheck: AppCheck | null = null;

async function loadConfig(): Promise<Config> {
  // Firebase Hosting serves the project's web config here; local development uses .env.local instead.
  const env = import.meta.env;
  if (env.VITE_FIREBASE_API_KEY) {
    return {
      apiKey: env.VITE_FIREBASE_API_KEY,
      authDomain: env.VITE_FIREBASE_AUTH_DOMAIN,
      projectId: env.VITE_FIREBASE_PROJECT_ID,
      appId: env.VITE_FIREBASE_APP_ID,
    };
  }
  const r = await fetch("/__/firebase/init.json", { credentials: "omit" });
  if (!r.ok) throw new Error("Firebase config not found");
  return r.json();
}

export async function init(): Promise<Auth> {
  if (auth) return auth;
  const config = await loadConfig();
  // Sign in through this site's own origin (Hosting serves /__/auth), so no third-party cookies are needed.
  if (!import.meta.env.DEV) config.authDomain = location.host;
  app = initializeApp(config);
  const siteKey = import.meta.env.VITE_RECAPTCHA_ENTERPRISE_KEY;
  if (siteKey) {
    appCheck = initializeAppCheck(app, {
      provider: new ReCaptchaEnterpriseProvider(siteKey),
      isTokenAutoRefreshEnabled: true,
    });
  }
  auth = getAuth(app);
  await setPersistence(auth, browserSessionPersistence);
  return auth;
}

const provider = () => {
  const p = new GoogleAuthProvider();
  p.setCustomParameters({ prompt: "select_account" });
  return p;
};

export async function signIn(): Promise<void> {
  const a = await init();
  await signInWithPopup(a, provider());
}

/** A fresh Google sign-in, needed before deleting an account or changing a role. */
export async function reauth(): Promise<void> {
  const a = await init();
  if (!a.currentUser) return signIn();
  await reauthenticateWithPopup(a.currentUser, provider());
}

export async function signOut(): Promise<void> {
  if (auth) await fbSignOut(auth);
}

export function watch(cb: (u: User | null) => void): () => void {
  let stop = () => {};
  init().then((a) => {
    stop = onIdTokenChanged(a, cb);
  });
  return () => stop();
}

export async function headers(): Promise<Record<string, string>> {
  const a = await init();
  const h: Record<string, string> = {};
  if (a.currentUser) h.Authorization = `Bearer ${await a.currentUser.getIdToken()}`;
  if (appCheck) h["X-Firebase-AppCheck"] = (await getToken(appCheck, false)).token;
  return h;
}

export async function refreshToken(): Promise<void> {
  const a = await init();
  if (a.currentUser) await a.currentUser.getIdToken(true);
}
