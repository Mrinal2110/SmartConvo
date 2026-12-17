"""DoRe Console API as its own service (Cloud Run dore-admin-api): only /health and /v1/admin.

The public app API (smartcloud.app) never mounts these routes, and this service never serves the app's
endpoints, so neither can be reached through the other. Started with SC_APP=smartcloud.admin_app:app.
"""

from fastapi import FastAPI

from .admin.routes import router

app = FastAPI(title="DoRe Console API", version="1.0.0", docs_url=None, redoc_url=None, openapi_url=None)
app.include_router(router)


@app.get("/health")
def health() -> dict:
    return {"ok": True, "service": "admin"}
