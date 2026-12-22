# dore feed lock plan

Dec 21, 2026

Google is the only account. My Space opens straight after Google sign-in. Home and its feed open once the person gives a few details, one time. Community appears only for people an admin allows. The server already saves some of these details and has an on/off switch, but it doesn’t yet refuse anyone. Try it in the [clickable design](https://claude.ai/artifact/52WDeoTB1bKUgyZUVTofdr).

## What each person sees

| Stage | My Space | Home | Community | Pill |
| --- | --- | --- | --- | --- |
| Not signed in | Closed | Closed | Closed | None, only Continue with Google |
| Signed in with Google | Open | Locked | Hidden | Two places, Home faded with a small lock |
| Details given | Open | Open | Hidden | Two places |
| Community given by an admin | Open | Open | Open | Stretches to three |
| Community taken away | Open | Open | Hidden | Shrinks to two, and anyone inside Community lands on Home |

Tapping or swiping to a locked Home brings up “Open your feed” from the bottom, and My Space goes blurry behind it. Closing it returns to My Space, and what was typed is kept.

## The details we ask for

| Detail | Filled in already? | Needed |
| --- | --- | --- |
| First name | Yes, from Google | Yes |
| Last name | Yes, from Google | Yes |
| Mobile | No | Yes |
| Country | Yes, India to start with | Yes |
| State | No, picked from a list | Yes |
| City | No | Yes |

Google sign-in gives us the name, email and photo. It doesn’t give the mobile number, country, state or city, so we have to ask for those.

## What the code does today

| Part | Today | Needed |
| --- | --- | --- |
| Google sign-in | Works, and is remembered | No change |
| Email sign-in | Also offered | Remove it for new people. Existing email testers keep working |
| Details | Saves name, mobile and city on the account | Add first name, last name, country and state |
| On/off switch | In the console settings, off by default | Keep it. It turns the whole lock on |
| What the switch locks | Community, plus opening posts. The Home feed stays visible | Home. Community follows the admin’s permission instead |
| Who is refused | Nobody. The lock is only drawn in the app | The server must refuse too |
| Community permission | Doesn’t exist | One setting per person |

This reverses a rule set on 20 December, when Home was free. The app’s current panel is titled “Sign up with dore” and says “Home and My Space stay free”, so both have to go.

## Server changes

1. **Save the new details.** `PUT /me/premium` takes name, mobile and city today. Add first name, last name, country and state, and check that each one is filled.
2. **One answer about access.** `GET /app/look` already returns the switch and whether the details were given. Add whether the person has Community.
3. **Community permission.** Save it on the person’s own record, with who gave it and when. Add an admin call, such as `POST /users/{uid}/access`, that asks for a reason and is written to the audit log like the other user actions.
4. **Refuse Home without the details.** Check it on `/feed`, `/posts`, and opening, downloading, saving or reacting to a publication.
5. **Refuse Community without permission.** Check it on `/discover`, `/search`, creating a community, publishing, following and questions.
6. **Don’t lock out publishers.** People who already own or run a community get the permission automatically before the switch goes on.
7. **Switch off means no change.** With the lock off, every call works as it does today.

The AI button already uses a list of allowed usernames. I wouldn’t copy that for Community: it stops at 200 names, and it breaks when someone changes their username.

## App changes

1. **Check access before the first page.** Today the app learns about the lock only when Home loads. A locked Home would never load, so this moves to the start. The last answer is kept on the phone for when it’s offline.
2. **Open on My Space** while Home is locked. The app opens on Home today, and Back also returns there.
3. **New pill.** Two or three places, the lock on Home, and the stretch and shrink.
4. **Details panel.** A normal solid panel from the bottom, with the page behind blurred. The keyboard stays closed until someone taps a box. The blur needs Android 12, so older phones get a dimmed page instead.
5. **Don’t ask twice.** The app already asks for a name and username in profile setup. Use that name in the panel.
6. **Links and alerts.** Tapping one that opens a post asks for the details first, then continues to that post.
7. **Lock again on sign-out.** The app only ever sets the unlock to yes. If a second person signs in on the same phone without restarting the app, Home could open for them.
8. **Names on posts.** Without Community, the community’s name on a Home post is plain text and doesn’t open its page.

## Coming back

The details belong to the Google account. Someone who signs in on a new phone with the same Google account goes straight in and is never asked again. There is no dore password, no separate sign-up and no log in.

## Order of work

1. Server: the new details, the checks and the permission, with the switch off.
2. The console switch for each person.
3. The app: access check, pill, details panel.
4. Give the permission to existing publishers.
5. Turn the switch on once people have the new app. Older versions would show an empty or failing Home.

Existing testers will be asked for the details once.

## How we know it works

- [ ] A person who hasn’t given the details gets no posts from the server, even without using the app
- [ ] Giving them opens Home at once, and on a second phone with the same Google account
- [ ] Giving and removing Community changes the pill the next time the app checks
- [ ] Signing out and into a new account shows Home locked again
- [ ] With no internet, a person whose feed is already open still gets in
- [ ] With the switch off, nothing changes for anyone

## The risk to test first

People are asked for a mobile number before they have seen a single post. Some may stop there. \[ASSUMPTION\] The mobile number also isn’t checked by a code, so it doesn’t prove who someone is.

**Cheapest test:** show the clickable design to five people who would use dore, and ask them to get to Home. **Stop and rethink if** two or more won’t give the number, or can’t say what Home offers.

The clickable design is in this folder: `feed-lock-design.html`.
