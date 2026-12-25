"""Firebase handles (Firestore, Storage bucket, Auth, FCM) behind one small object, so tests can run the
whole API against the Firebase emulators and swap only the push sender."""

import hashlib
import os
import re
import threading
from datetime import timedelta
from urllib.parse import quote, urlencode

PROJECT = os.environ.get("SC_FIREBASE_PROJECT", os.environ.get("GOOGLE_CLOUD_PROJECT", "demo-folenzo"))
BUCKET = os.environ.get("SC_COMMUNITY_BUCKET", f"{PROJECT}.firebasestorage.app")
# Which Firestore database: "(default)" now (US, for testing); later a named database in asia-south1,
# switched here without code changes before any real data exists.
DATABASE = os.environ.get("SC_FIRESTORE_DB", "(default)")
SIGNER_EMAIL = os.environ.get("SC_SIGNER_EMAIL", "")  # Cloud Run service account; signs URLs via IAM
SIGNED_URL_MINUTES = 10

_lock = threading.Lock()
_backend = None


# Types a browser only shows and never runs. Every other file is stored and sent as plain bytes.
PASSIVE = ("application/pdf", "image/jpeg", "image/png", "image/webp", "image/gif")


def stored_type(mime: str) -> str:
    return mime if mime in PASSIVE else "application/octet-stream"


def emulated() -> bool:
    return bool(os.environ.get("FIRESTORE_EMULATOR_HOST"))


class Pusher:
    """FCM through the Admin SDK. Messages carry ids and public titles only, never questions or replies."""

    def send_topic(self, topic: str, data: dict, title: str, body: str) -> None:
        from firebase_admin import messaging
        messaging.send(messaging.Message(topic=topic, data=data,
                                         notification=messaging.Notification(title=title, body=body),
                                         android=messaging.AndroidConfig(priority="normal",
                                                                         collapse_key=data.get("type"))))

    def send_tokens(self, tokens: list[str], data: dict) -> list[str]:
        """Data-only push (the app loads the item after sign-in). Returns tokens that are no longer valid."""
        from firebase_admin import messaging
        if not tokens:
            return []
        resp = messaging.send_each_for_multicast(messaging.MulticastMessage(tokens=tokens, data=data))
        dead = []
        for token, r in zip(tokens, resp.responses):
            if not r.success and r.exception is not None and type(r.exception).__name__ in (
                    "UnregisteredError", "SenderIdMismatchError", "InvalidArgumentError"):
                dead.append(token)
        return dead


class Backend:
    def __init__(self, pusher: Pusher | None = None):
        import firebase_admin
        from firebase_admin import firestore
        from google.cloud import storage

        with _lock:
            try:
                self.app = firebase_admin.get_app("folenzo")
            except ValueError:
                opts = {"projectId": PROJECT, "storageBucket": BUCKET}
                cred = None
                if emulated():
                    from google.auth.credentials import AnonymousCredentials

                    class _EmuCred(firebase_admin.credentials.Base):
                        def get_credential(self):
                            return AnonymousCredentials()
                    cred = _EmuCred()
                self.app = firebase_admin.initialize_app(cred, opts, name="folenzo")
        self.db = firestore.client(self.app, database_id=DATABASE)
        if os.environ.get("STORAGE_EMULATOR_HOST"):
            from google.auth.credentials import AnonymousCredentials
            self.gcs = storage.Client(project=PROJECT, credentials=AnonymousCredentials())
        else:
            self.gcs = storage.Client(project=PROJECT)
        self.bucket = self.gcs.bucket(BUCKET)
        self.pusher = pusher or Pusher()

    # ---- signed links: the only way a phone touches a publisher file ----
    def _sign(self, path: str, method: str, content_type: str | None = None, headers: dict | None = None,
              answer: dict | None = None) -> str:
        host = os.environ.get("STORAGE_EMULATOR_HOST")
        if host:  # emulator: no signing service; tests upload with the admin client instead
            base = host if host.startswith("http") else f"http://{host}"
            return f"{base}/v0/b/{BUCKET}/o/{quote(path, safe='')}?alt=media&emulated=1" + (
                "&" + urlencode(answer) if answer else "")
        import google.auth
        from google.auth.transport.requests import Request
        creds, _ = google.auth.default(scopes=["https://www.googleapis.com/auth/cloud-platform"])
        creds.refresh(Request())
        return self.bucket.blob(path).generate_signed_url(
            version="v4", expiration=timedelta(minutes=SIGNED_URL_MINUTES), method=method,
            content_type=content_type, headers=headers, **(answer or {}),
            service_account_email=SIGNER_EMAIL or getattr(creds, "service_account_email", None),
            access_token=creds.token)

    def upload_url(self, path: str, content_type: str, max_bytes: int) -> tuple[str, dict]:
        # Generation 0: the link works only while nothing is there, so a file that was checked can't be replaced by it.
        content_type = stored_type(content_type)
        headers = {"x-goog-content-length-range": f"0,{max_bytes}", "x-goog-if-generation-match": "0"}
        return self._sign(path, "PUT", content_type, headers), {"Content-Type": content_type, **headers}

    def download_url(self, path: str) -> str:
        return self._sign(path, "GET")

    def file_url(self, path: str, name: str, mime: str) -> str:
        """A posted file, always sent as a download with a harmless type, so a page somebody posted never opens as a
        live website from Google's address. Both are part of the signature: changing them breaks the link."""
        from .rules import download_name
        full = download_name(name, mime, name)
        plain = re.sub(r"[^A-Za-z0-9 ._()-]", "_", full)
        return self._sign(path, "GET", answer={
            "response_disposition": f"attachment; filename=\"{plain}\"; filename*=UTF-8''{quote(full, safe='')}",
            "response_type": stored_type(mime)})

    def read_blob(self, path: str, limit: int) -> bytes | None:
        blob = self.bucket.blob(path)
        if not blob.exists():
            return None
        blob.reload()
        if blob.size is None or blob.size > limit:
            return b""
        return blob.download_as_bytes()

    def write_blob(self, path: str, data: bytes, content_type: str) -> None:
        self.bucket.blob(path).upload_from_string(data, content_type=content_type)

    def delete_blob(self, path: str) -> None:
        blob = self.bucket.blob(path)
        if blob.exists():
            blob.delete()


def get() -> Backend:
    global _backend
    if _backend is None:
        _backend = Backend()
    return _backend


def set_backend(b: Backend) -> None:
    global _backend
    _backend = b


def token_id(token: str) -> str:
    return hashlib.sha256(token.encode()).hexdigest()[:40]
