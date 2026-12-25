# Version 15: what was agreed, and where it stands

The design is `design/app/folenzo-app-version-15.html`. This branch (`claude/version-15`) builds it into the app, the server and
the admin panel. `main` stays equal to what is live until the owner has seen the app's screens and says yes.

Already in the app before this branch: the name and logo everywhere and in the panel, files that stay on the phone until Post,
deletes that always reach the server, a code pin's whole row as one button, blocking in Settings, reports on people and comments.

| Part | Agreed | State |
| --- | --- | --- |
| Home | No lines at the sides and no turning of hashtags under a held finger; posts use the room | done |
| Home | A tap on a hashtag opens a card above the bar: posts this week, Follow, Show only these posts. Closing the filter goes back to the same post | done |
| Home | Several files stand as blocks, three at most, beside a big number, without the word "files" | done |
| Home | A person's face is round; a community's is square and says "Community" | done |
| Home | After "You're all caught up": posts from other hashtags | done |
| Bar | A feed icon for Home | done |
| Code pin | One group of buttons when open: code, enlarge, close | done |
| You | No Self/Public switch; Post stands in its place; no round + | done |
| You | Three totals; the hashtags you follow with your own posts, to look at only | done |
| You | Frosted frames over the moving background | done |
| My Space | Tabs Files, Code pins, Bookmarks; Private and Posted; no tags, no rename, no short names | done |
| My Space | A bookmark whose post was deleted stays 24 hours, with the hours left | done |
| Hashtags | At least 7 at sign-up, in a step of its own; never under 7 later | done |
| Hashtags | What a person follows is saved in their account; a new phone has it again | done |
| Hashtags | Under Yours an unticked line stays 5 seconds | done |
| Hashtags | Activity: most posts, rising, quietest | done |
| Community | Replaces Subs: new for you, your kind of people, who you follow, your communities | done |
| Community | "They may see your name", said once before the first follow | done |
| Communities | One name each, checked while it is typed and again at Create | done |
| Posts | The server adds #CodePin and #Article; nobody takes them off; they count towards the 7 a person follows | done |
| Home | A switch in the panel turns the hashtag filter off: then a tap on a hashtag does nothing | done in the app and the server; the switch itself is on `claude/panel-communities` |
| Panel | Settings of things that are gone leave the panel | done |
| Text | Privacy policy and help say what the app now does | done |

Left out, with the owner's yes (25 Dec): short names for files, and the All/Creators/Communities/Yours buttons.
