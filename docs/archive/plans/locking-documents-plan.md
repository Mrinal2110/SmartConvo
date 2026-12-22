# Plan: locking documents and who can ask

Dec 17, 2026 · @Bru

**What this replaces:** the Settings row “Privacy and who can ask me”, which opened Profile and had nothing behind it. It has been removed in PR 20. This plan is what goes back in its place. Nothing here is built yet.

**The problem with “request access”:** every reader would send a request and a person would approve each one. With hundreds of readers that is a queue nobody keeps up with, and readers wait. So the plan below never needs one-by-one approval.

## Recommendation in one line

Every Community publication is **Public**, **Private** (a chosen list, like Close Friends) or **Invite only** (anyone with the community’s invite link). Plus a fingerprint lock for private files in My Space. No approval queues, no payments in the beta.

## 1. Access levels for a publication

Chosen on the publish page (a new “Who can open it” choice), changeable later from the publication’s ⋮ menu.

| Level                | Who can open it                                            | How a reader gets in                                   | What others see                                                   | Admin work                                                             |
|----------------------|------------------------------------------------------------|--------------------------------------------------------|-------------------------------------------------------------------|------------------------------------------------------------------------|
| **Public** (default) | Anyone                                                     | Nothing to do                                          | Everything                                                        | None                                                                   |
| **Private**          | People on the community’s Private list                     | An admin adds them by @handle, or picks from followers | Nothing: it doesn’t appear in feeds, search or the community page | Keep the list. Remove someone any time; they lose access at once       |
| **Invite only**      | People who joined with the community’s invite link or code | Open the link once, or type the code                   | Cover, title and a lock with “Have an invite?”                    | Share one link (class group, notice board). Reset it to stop new joins |

Why this scales: Private is for a small, hand-picked group, where the admin already knows who they want. Invite only is for a large group: one link covers a whole class or society, and nobody approves anyone. One Private list and one invite link per community cover all its publications.

People on the Private list see a small “Private” mark on those publications, so they know not to share them. An Invite only publication shows its lock instead of Read, Ask, Listen and Save until the reader joins.

### Rules the server enforces (not just the app)

- Download, Read, Ask privately, discussions and reactions all check access on the server, so a modified app can’t skip the lock.

- Saving a copy offline stays a separate switch (“Readers can save a copy offline”). A locked, saveable publication can be read offline once unlocked; a locked, online-only one can’t be copied.

- Invite codes are stored hashed and rate-limited (a few wrong tries per minute). Resetting the link stops new joins; people who already joined stay unless the admin chooses “Remove everyone who joined with the old link”. The Private list is checked on every request, so removing someone takes effect at once.

## 2. Who can ask me (private questions)

One setting per community, on the community page for its admins (not in personal Settings):

| Choice                              | Meaning                                                     |
|-------------------------------------|-------------------------------------------------------------|
| Anyone who can open the publication | Today’s behaviour                                           |
| Followers only                      | Default for new communities                                 |
| No private questions                | The “Ask privately” option disappears from its publications |

The app already hides a reader’s name and strips phone numbers and emails from private questions; that stays.

## 3. Lock for private files in My Space

For files on the phone (bank statements, ID scans): **Lock with fingerprint** in a file’s ⋮ menu. A locked file’s chat, viewer and answers ask for the fingerprint or phone PIN first, and it’s left out of answers on Home until unlocked in that session. All on the phone (Android BiometricPrompt); no server work. Files are already stored encrypted.

## 4. Where it lives in the app

Keeping one Profile and one Settings:

- **Publication access** and **who can ask**: on the publish page and the community page (community admins only).

- **File lock**: the file’s ⋮ menu, plus one Settings switch “Ask for fingerprint to open locked files”.

- No new Settings rows for readers.

## 5. Order to build

1.  **Private** list and level, plus **Who can ask** (mostly server checks, one list screen and the choice on the publish page).

2.  **Invite only** with the invite link and code.

3.  **Fingerprint lock** for My Space files.

4.  Paid access is not planned for the beta.

## Decided

- Three levels for now: Public, Private and Invite only (Bru).

- New publications start Public, as today; the publisher can pick another level.

- One Private list and one invite link per community, not per publication.

- No paid access in the beta.
