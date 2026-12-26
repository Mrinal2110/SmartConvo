"""The Privacy policy and the Terms, for people in the United States (Bru, 25 Dec: the US first). Edited by admins in the
panel (App > Policies).

They are public, because they are read before signing in and app stores ask for a link. The app gets the text as JSON
(/v1/legal/privacy); a browser gets a plain page (/privacy). A line starting with "# " is a heading.

These defaults describe what the app does today. They are drafts: a lawyer has not read them. {name} is the app's name at
the moment it is read (brand.py). The other words in curly brackets are BLANKS: an admin fills them in once, in the
panel, and both texts and the public pages use them. A blank nobody filled in shows as "[contact email]".
"""

import hashlib
import html
import os

from . import brand

PRIVACY = """# What this covers
This policy says what {name} collects, why, who sees it, and what you can do about it. {name} is run by {company}. "We" means them. It takes effect on {effective}.

# Who can use {name}
{name} is only for people aged 18 and over. If we learn that someone younger has an account, we close it and delete their details.
We ask for your birth date before you sign in. Your phone works out your age from it and doesn't keep or send the date. We keep only that you said you are 18 or over, and when.

# Your files
Files you add to My Space stay on your phone, and so does their text. We don't have them and nobody else in {name} can see them. We keep only totals: how many files, of which kinds, and how many pages, words, pictures, tables and topics. A file reaches us only when you post it.
What you type into an app or game in My Space stays on your phone, locked. We don't have it, and other apps, games and people in {name} can't see it. It stays when you remove the bookmark, and goes when you delete your account or remove {name} from your phone.

# Your details
When you sign in, Google gives us your name and email. We don't use your Google photo. You check your first and last name and choose a username.
You say which country you live in, so we know which rules apply. Your phone suggests the answer from its SIM card. We don't ask for your phone number, your city or your state, and we don't read your phone's location.
We keep which version of these pages you agreed to, and when.
Other people in {name} never see your email.

# What else we keep
What you add to your profile, such as a photo or a few words about you. The people and communities you subscribe to, the files you bookmark, the posts you found useful, and your phone's address for notifications.
Which posts were on your screen and which you opened. When you used an app or game from My Space, noted at most once a week. The person who posted sees how many, never who.
The hashtags you follow. They choose the posts on your Home, and they come back when you sign in on another phone. Other people don't see them.
The people you block. They are not told.
What you report, and what you ask us to remove. The person you reported is not told that it was you.
If you report an answer in a chat, that question and answer are sent to us so we can check it. Nothing else from your chats is sent.
If you turn on sharing usage, we count which features you use and which kinds of files you add. We keep these counts with your account for up to a year, so they are not anonymous. Google Analytics counts them for us too, with a random number for your copy of the app. Your files, their names, your questions and answers are never part of it. It is off until you turn it on, and you can turn it off in Settings.
If the app stops by mistake, it asks whether to send a crash report. A report says where in the app it happened, your phone's model and Android version, the app's version, and random numbers that tell one installed copy of the app from another. It never holds your files, their names, your name or your email. You can let the app send reports without asking, in Settings. Google Firebase Crashlytics keeps them for 90 days.
Our servers note the internet address of a phone or browser that calls them, to stop misuse.

# What you post
Files, articles, code and comments you post are stored on our servers and shown to other people with your name and username. A post also has a web page that anyone with its link can open. It shows your username, the post's title and picture, and the name of its first file.
Our staff can open what you posted, to check it.
When the picture check is on, a computer looks for nude or sexual pictures in what you post, in covers and in profile photos. Small copies of the pictures go to Google Cloud Vision for this, without your name. What it finds waits for our staff, and is taken down if nobody decides within 12 hours. Files in My Space are never checked.
Some posted code needs public code libraries. Your phone fetches those from the sites that hold them, and those sites see your phone's internet address.

# How we use it
To run the app, show you posts for your hashtags, answer you, and keep people safe. We don't sell your details, we don't share them for advertising, and there are no ads.

# Who sees it
People in {name} see your name, username, photo, profile and posts. Someone you subscribe to can see your name and that you subscribed. So can the owner of a community you subscribe to.
A few people who run {name} can see your details when their work needs it. Opening a full email address is recorded.
Google runs the sign-in, the servers, the notifications, the crash reports, the usage counts and the picture check for us. Our servers are in the United States, so your details are kept there wherever you live.
We share details with the authorities when the law asks for it. When something harms a child, we report it to the National Center for Missing & Exploited Children.

# How long we keep it
Until you delete the post or your account. After that:
Safety copies of our servers are kept for 30 days. We only open them to repair lost data.
Something staff took down is kept for 30 days, in case it was a mistake. If it harmed a child, it is kept for one year for the authorities.
Our record of what staff did, which has account numbers and no names, is kept for one year. Requests to remove something are kept for three years.

# Your choices
In Settings you can see and correct your details, take away your photo, block people, turn off notifications, and delete your account. Deleting is done at once. You can also ask by email, as {site}/delete-account explains.
You can ask us for a copy of what we hold about you.

# Do Not Track
Some browsers send a "Do Not Track" signal. We don't follow people across other sites or apps, and nobody else does it through {name}, so the signal changes nothing here.

# Changes
If we change this policy in a way that matters, we tell you in the app before it takes effect. The date at the top says which version you are reading.

# Contact
Write to {company} at {contact_email} with a question or a complaint. We answer within 30 days, and sooner in India, as the terms say."""

TERMS = """# Using {name}
These terms are an agreement between you and {company}, who runs {name}. You agree to them when you tick the box as you sign up. They take effect on {effective}. If you don't agree, please don't use {name}.

# Who can use it
You must be 18 or over. If you are not, you may not have an account, and we close it when we find out.

# Your account
One account for each person. Give your real name. You are responsible for what is done with your account.

# What you post
Post only what you made or may share. You keep the rights to it. You let us store it, copy it and show it to people in {name} and on its web page, for free, only to run {name}. That ends when you delete it, except for safety copies, which go within 30 days, and copies of apps on people's phones, as the next part says.

# Apps and games
Some posts are apps or games. People can keep them in My Space and use them without internet.
When you post one, you agree that people who keep it have a copy on their phone. If you delete it, that copy works for 24 more hours. If we take it down, it stops as soon as their phone is online, and after 7 days at most on a phone that is offline.
We can take down an app or game without telling anybody first, when it breaks these terms.
Apps and games are made by people in {name}, not by us. We don't check each one before it is posted. Report one that does something wrong.

# What is not allowed
Copied books, music, films or other work you have no permission for.
Nudity or sexual content of any kind: pictures, videos, text, apps and games, also ones made by a computer, and also when everybody shown agreed. Health and school material that needs it is allowed.
Anything that sexualises or harms a child.
Private information about somebody else, hate, threats, bullying, or pretending to be someone else.
Anything that encourages violence, terrorism, suicide or self-harm, or sells drugs or weapons.
Betting, and any game where people pay for a chance to win or can win money or prizes.
Copies of somebody else's app or game, and names, characters or logos you may not use.
Spam, and files or code made to harm a phone or get at somebody's data.
Anything against the law.

# Reports and blocking
You can report a post, a comment, a photo, a person or a community. When you report somebody, you stop seeing them until we have decided. You can block a person in Settings.
We may hide or remove something, or close an account, when it breaks these terms. Pictures that look nude or sexual can be held back or removed by a computer. A person looks again if you write to us. If you think we were wrong, write to {contact_email}.

# Sexual pictures shown without agreement
If a nude or sexual picture or video of you is in {name} and you didn't agree to that, tell us in the app or at {site}/remove-content. You don't need an account. We take it down within 48 hours of a proper request, with the copies we can find.

# Copyright
If your work was posted without permission, send a notice at {site}/remove-content or to {contact_email}. Say what the work is, where it is in {name}, and how to reach you, and sign it. The page asks for everything US law wants.
We tell the person who posted it. If they think it was a mistake, they can send us a counter-notice, and we may put the post back as the law allows.
We close the accounts of people who do this again and again.

# Answers
{name} shows lines from your files. Check the page itself before you rely on an answer, above all for money, health or law.

# Verified mark
It means we checked who runs a community. It doesn't mean every file is right.

# No promises
{name} is given as it is. We try to keep it working and safe, but we can't promise that it always works or that what people post is right. Keep your own copy of files that matter to you.

# If something goes wrong
As far as the law allows, we don't pay for losses that come from using {name}, or from what other people post. Nothing here takes away a right that the law says you can't give up.

# Ending it
You can delete your account at any time in Settings. We may stop {name}, or a part of it, and tell you in the app first when we can.

# Changes
We tell you in the app before these terms change in a way that matters. If you go on using {name} after that, you agree to the new terms.

# If you live in India
For a complaint, write to our grievance contact for India: {company}, {contact_email}. We confirm it within 24 hours and settle it within 7 days, or sooner where Indian law asks for it.

# Law
These terms follow the law of {law_state} and of the United States. The courts of {law_state} decide a dispute, unless the law where you live says otherwise.

# Contact
Write to {company} at {contact_email}."""

# Earlier texts written here. The panel saves the whole text with the blanks, so without this a new default would never be
# read. A text somebody changed in the panel is not on this list and stays as it is.
EARLIER = {
    "08af9227489faeba0c8b7de2f55adfd0a32f40d6e18f5dedf61920195316f758",  # privacy, until 25 Dec
    "cf1fdb926cdefe0ba9d6e0f421536f5ad90af7f81cf21725de2469ee89bfea1e",  # terms, until 25 Dec
}


def current(stored: str, default: str) -> str:
    """The stored text, or today's default when it is only an earlier default."""
    return default if hashlib.sha256(stored.encode()).hexdigest() in EARLIER else stored


TITLES = {"privacy": "Privacy policy", "terms": "Terms"}


BLANKS = {"company": "[who runs it]", "contact_email": "[contact email]", "law_state": "[state]", "effective": "[date]"}
SITE = os.environ.get("SC_PUBLIC_URL", "").rstrip("/")  # the address people see (sharepage._site)


def words(text: str, site: str = "") -> str:
    """The text as people read it, with the name of today and the blanks filled in. [site]: the address it is read at."""
    from . import config
    said = config.get("legal")
    for k, empty in BLANKS.items():
        text = text.replace("{" + k + "}", said[k] or empty)
    return text.replace("{site}", SITE or site).replace("{name}", brand.name())


def page(name: str, text: str, site: str = "") -> str:
    """The same text as a small web page. Everything an admin typed is escaped."""
    body = "\n".join(f"<h2>{html.escape(x[2:])}</h2>" if x.startswith("# ") else f"<p>{html.escape(x)}</p>"
                     for x in (line.strip() for line in words(text, site).splitlines()) if x)
    return (f'<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width">'
            f"<title>{TITLES[name]} · {html.escape(brand.name())}</title><style>body{{font:17px/1.55 system-ui,sans-serif;max-width:640px;margin:0 auto;"
            f"padding:24px 20px 60px;color:#0a0a0a;background:#fff}}h1{{font-size:28px}}h2{{font-size:19px;margin:28px 0 6px}}p{{margin:0 0 8px}}"
            f"</style><h1>{TITLES[name]}</h1>{body}</html>")
