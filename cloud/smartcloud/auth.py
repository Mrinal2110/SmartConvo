"""Who may call: only the real app (Firebase App Check token, when configured), within rate limits,
and only for what the user agreed to (consent scopes sent by the app)."""

import ipaddress
import logging
import os
import threading
import time

import jwt
from fastapi import Header, HTTPException, Request

APPCHECK_PROJECT = os.environ.get("SC_APPCHECK_PROJECT_NUMBER", "")  # empty = off (local runs only)
# "enforce" rejects calls without a valid token; "monitor" (phone testing with sideloaded builds)
# logs them and lets them through. Firebase sign-in is still checked on every Communities call.
APPCHECK_MODE = os.environ.get("SC_APPCHECK_MODE", "enforce")
_log = logging.getLogger("smartcloud.appcheck")
_JWKS_URL = "https://firebaseappcheck.googleapis.com/v1/jwks"
_jwks_client = jwt.PyJWKClient(_JWKS_URL, cache_keys=True, lifespan=6 * 3600) if APPCHECK_PROJECT else None


def check_app(token: str, project_number: str = APPCHECK_PROJECT, jwks_client=None) -> dict:
    client = jwks_client or _jwks_client
    key = client.get_signing_key_from_jwt(token).key
    claims = jwt.decode(token, key, algorithms=["RS256"], audience=f"projects/{project_number}",
                        issuer=f"https://firebaseappcheck.googleapis.com/{project_number}")
    return claims


async def require_app(x_firebase_appcheck: str | None = Header(default=None)) -> None:
    if not APPCHECK_PROJECT:
        return
    problem = None
    if not x_firebase_appcheck:
        problem = "app check token missing"
    else:
        try:
            check_app(x_firebase_appcheck)
        except Exception:
            problem = "app check token invalid"
    if problem is None:
        return
    if APPCHECK_MODE == "monitor":
        _log.warning("allowed in monitor mode: %s", problem)
        return
    raise HTTPException(401, problem)


def consent(scope: str):
    """Dependency: the request must carry the user's consent for this kind of data."""
    async def dep(x_sc_consent: str | None = Header(default=None)) -> None:
        scopes = {s.strip() for s in (x_sc_consent or "").split(",")}
        if scope not in scopes:
            raise HTTPException(403, f"user consent '{scope}' required")
    return dep


class RateLimiter:
    """Token bucket per caller. In memory: with Cloud Run max-instances kept small this is close enough,
    and the hard cost cap is the instance limit, not this."""

    def __init__(self, per_minute: float, burst: int):
        self.rate = per_minute / 60.0
        self.burst = burst
        self.buckets: dict[str, tuple[float, float]] = {}
        self.lock = threading.Lock()

    def allow(self, key: str) -> bool:
        now = time.monotonic()
        with self.lock:
            tokens, last = self.buckets.get(key, (float(self.burst), now))
            tokens = min(self.burst, tokens + (now - last) * self.rate)
            if tokens < 1:
                self.buckets[key] = (tokens, now)
                return False
            self.buckets[key] = (tokens - 1, now)
            if len(self.buckets) > 50_000:
                self.buckets.clear()
            return True


def address(request: Request) -> str:
    """Where a call comes from. Cloud Run puts the real address last in X-Forwarded-For; what stands before it is only
    what the caller wrote. A home's IPv6 addresses count as one (/64)."""
    last = request.headers.get("x-forwarded-for", "").rsplit(",", 1)[-1].strip()
    host = last or (request.client.host if request.client else "unknown")
    try:
        ip = ipaddress.ip_address(host)
    except ValueError:
        return host[:64]
    return str(ipaddress.ip_network(f"{ip}/64", strict=False)) if ip.version == 6 else str(ip)


SHARED = 10  # many phones of one mobile network share an address, so an address gets this many times one phone's room


def limiter(bucket: RateLimiter):
    by_address = RateLimiter(per_minute=bucket.rate * 60 * SHARED, burst=bucket.burst * SHARED)

    async def dep(request: Request, x_sc_install: str | None = Header(default=None)) -> None:
        where = address(request)
        # The address first: a new install id for each call must not get around it.
        if not by_address.allow(where) or not bucket.allow(f"{where}|{(x_sc_install or '')[:64]}"):
            raise HTTPException(429, "too many requests, try again later")
    return dep
