"""admin panel API: analytics, moderation, accounts and settings for folenzo staff, under /v1/admin.

Runs as its own Cloud Run service (folenzo-admin-api, SC_APP=smartcloud.admin_app:app), so the public app API
never carries these routes. Firebase Hosting serves the console and rewrites /v1/admin/** here.

Three roles, admin, moderator and writer (who only posts, see official.py), are Firebase custom claims ("role", plus
"moderator": true for the first two so the app's own moderation endpoint keeps working), and must match an active
staff/{uid} document. See auth.py.
"""
