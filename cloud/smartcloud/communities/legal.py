"""The Privacy policy and the Terms (Bru, 22 Dec): first drafts, edited by admins in DoRe Console (Settings).

They are public, because they are read before signing in and app stores ask for a link. The app gets the text as JSON
(/v1/legal/privacy); a browser gets a plain page (/privacy). A line starting with "# " is a heading.

These defaults describe what the app does today. They are drafts: a lawyer has not read them.
"""

import html

PRIVACY = """# What dore is
dore reads your documents and answers questions about them. It also lets communities, such as a school or a residents' group, share documents with people.

# Your own files
Files you add to My Space are read on your phone and stay on your phone. dore does not send the files, their names or their text to us.
We keep only totals about them with your account, such as how many files, pages, words and pictures you have added, so your profile can show them.

# What we keep about you
Your name and email address from Google when you sign in.
The details you give to open your feed: your mobile number, country, state and city.
What you add yourself: a username, a photo, a line about you and your place.
What you do in communities: posts, comments, questions, the people and communities you follow, and the files you save.
The hashtags you pick, to find posts for you.

# What other people see
Your name, username, photo, your line and your place, and the posts and comments you write.
Your email address and mobile number are never shown to other people using dore.

# Who can see your details
A small number of dore staff, only when their work needs it. Each time a full email address or mobile number is opened, it is recorded.
We do not sell your details.

# Where it is kept
On Google Cloud and Firebase, which run our servers and sign-in.

# Usage information
If you agree to share usage, we count things like how often a page is opened. We never include your questions or the text of your files.

# Deleting your account
You can delete your account in Settings at any time. Your profile, details, communities, posts, comments and totals are removed.

# Contact
Write to us from Settings if you have a question about your information."""

TERMS = """# Using dore
You may use dore to read and ask about documents, and to share documents with communities. Use it lawfully and be kind to other people.

# What you post
Post only documents you wrote or have the right to share. You stay the owner of what you post.
You let dore show your posts to people using the app until you remove them.

# What is not allowed
Copies of books or papers you have no right to share, pretending to be a person or an organisation, spam, abuse, and private information about others.
We can hide or remove posts and close accounts that break these rules.

# Verified communities
The verified mark means dore staff checked that a community belongs to who it says. It does not mean we checked every document.

# Answers
dore answers from your documents and shows where the answer came from. It can be wrong. Check the document before you rely on an answer about health, money or the law.

# The service
dore is still being built. Parts of it can change or stop working for a while.

# Leaving
You can stop using dore and delete your account in Settings at any time."""

TITLES = {"privacy": "Privacy policy", "terms": "Terms"}


def page(name: str, text: str) -> str:
    """The same text as a small web page. Everything an admin typed is escaped."""
    body = "\n".join(f"<h2>{html.escape(x[2:])}</h2>" if x.startswith("# ") else f"<p>{html.escape(x)}</p>"
                     for x in (line.strip() for line in text.splitlines()) if x)
    return (f'<!doctype html><html lang="en"><meta charset="utf-8"><meta name="viewport" content="width=device-width">'
            f"<title>{TITLES[name]} · dore</title><style>body{{font:17px/1.55 system-ui,sans-serif;max-width:640px;margin:0 auto;"
            f"padding:24px 20px 60px;color:#0a0a0a;background:#fff}}h1{{font-size:28px}}h2{{font-size:19px;margin:28px 0 6px}}p{{margin:0 0 8px}}"
            f"</style><h1>{TITLES[name]}</h1>{body}</html>")
