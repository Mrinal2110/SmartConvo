"""The Privacy policy and the Terms (Bru, 22 Dec): first drafts, edited by admins in DoRe Console (Settings).

They are public, because they are read before signing in and app stores ask for a link. The app gets the text as JSON
(/v1/legal/privacy); a browser gets a plain page (/privacy). A line starting with "# " is a heading.

These defaults describe what the app does today. They are drafts: a lawyer has not read them, and the
words in square brackets are for the owner to fill in. {name} is the app's name at the moment it is read (brand.py).
"""

import html

from . import brand

PRIVACY = """# What this covers
This policy says what {name} collects, why, and what you can do about it.

# Your files
Files you add to My Space are read on your phone. The files and their text stay on your phone. We keep only totals on our servers: how many files, of which kinds, and how many pages, words, pictures, tables and topics. File names, topic names and text are not sent.

# Your details
From Google we take your name and email. We don't use your Google photo. You give us your country, state and city once, to open your feed, and your mobile number if you want to. Your city and country show under your name on your posts only if you turn that on in Settings. Other people in {name} never see your email or your mobile number.

# What else we keep
What you add to your profile, the people and communities you subscribe to, the files you save, and your phone's address for notifications.
Which posts were on your screen, so the person who posted can see how many people saw a post, and which post brought you when you subscribe to somebody. They see numbers, never who.
The hashtags you pick are sent to find posts for you. They are not stored with your account.
If you report an answer in a chat, that question and answer are sent to us so we can check it. Nothing else from your chats is sent.
If you turn on sharing usage, we count which features you use. Your files, questions and answers are never part of it.
If the app stops by mistake, it asks whether to send a crash report. A report says where in the app it happened, your phone's model and Android version, the app's version, and random numbers that tell one installed copy of the app from another. It never holds your files, their names, your name or your email. You can let the app send reports without asking, in Settings. Google Firebase Crashlytics keeps them for 90 days.

# What you post
Files, articles, code and comments you post are stored on our servers and shown to other people with your full name.

# How we use it
To run the app, show you posts for your hashtags, answer you, and keep people safe. We don't sell your details.

# Who sees it
A few people who run {name} can see your details when their work needs it. Opening a full email or mobile number is recorded.
Google runs the sign-in and the servers. We share details with the authorities only when the law asks for it.

# How long we keep it
Until you delete the post or your account. Safety copies of our servers are kept for 30 days, so something you delete can stay in them for up to 30 days before it is gone. We only open them to repair lost data. Some records may be kept longer if the law asks for it.

# Your choices
You can see and correct your details, take away your photo, turn off notifications, and delete your account in Settings.

# Children
Someone under 18 needs a parent's permission to use {name}.

# Contact
Write to [name] at [email] with a question or a complaint. We answer within [number] days."""

TERMS = """# Using {name}
By signing in you agree to these terms. If you don't agree, please don't use {name}.

# Your account
One Google account for each person. Give your real name. If you add a mobile number, make it your own.

# What you post
Post only files you wrote or may share. You keep the rights to them. You let us store them and show them to people in {name}.

# What is not allowed
No copied books, private information about others, hate, threats, or pretending to be someone else.

# Reports
Anyone can report a post. We may hide or remove it, and close an account that keeps breaking the rules.

# Answers
{name} shows lines from your files. Check the page itself before you rely on an answer, above all for money, health or law.

# Verified mark
It means we checked who runs a community. It doesn't mean every file is right.

# Changes
We tell you in the app before these terms change in a way that matters.

# Law
These terms follow the law of India. The courts of [city] decide a dispute.

# Contact
Write to [name] at [email]."""

TITLES = {"privacy": "Privacy policy", "terms": "Terms"}


def words(text: str) -> str:
    """The text as people read it, with the name of today."""
    return text.replace("{name}", brand.name())


def page(name: str, text: str) -> str:
    """The same text as a small web page. Everything an admin typed is escaped."""
    body = "\n".join(f"<h2>{html.escape(x[2:])}</h2>" if x.startswith("# ") else f"<p>{html.escape(x)}</p>"
                     for x in (line.strip() for line in words(text).splitlines()) if x)
    return (f'<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width">'
            f"<title>{TITLES[name]} · {html.escape(brand.name())}</title><style>body{{font:17px/1.55 system-ui,sans-serif;max-width:640px;margin:0 auto;"
            f"padding:24px 20px 60px;color:#0a0a0a;background:#fff}}h1{{font-size:28px}}h2{{font-size:19px;margin:28px 0 6px}}p{{margin:0 0 8px}}"
            f"</style><h1>{TITLES[name]}</h1>{body}</html>")
