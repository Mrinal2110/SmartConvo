/// <reference types="vite/client" />
interface ImportMetaEnv {
  readonly VITE_FIREBASE_API_KEY?: string;
  readonly VITE_FIREBASE_AUTH_DOMAIN: string;
  readonly VITE_FIREBASE_PROJECT_ID: string;
  readonly VITE_FIREBASE_APP_ID: string;
  readonly VITE_RECAPTCHA_ENTERPRISE_KEY?: string;
  readonly VITE_PROJECT?: string;
  readonly VITE_GA4_URL?: string;
  readonly VITE_DEMO?: string;
}
