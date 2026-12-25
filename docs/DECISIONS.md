# Decisions

## 2026-12-25: 0.9.96, looks only
Decided by Bru. No feature is added or removed, except that the ruler at Community's right edge is gone.

- **Every page takes shadcn/ui's look** (neutral colours, thin edges, small corners). The app stays native Kotlin.
- **You:** the name types itself, turns into the @username, and goes back. How long it stays is set in the admin panel (Controls, Profile).
- **You and Subs share one place in the bar at the bottom.** Tap or flick to change; small arrows stand above and below the icon. It stays where it was left, and starts on You when the app is opened anew.
- **Code pins on Home:** small icons take turns inside the description. On or off, speed, colour and which icons are set in the admin panel (Controls, Post icons). Other posts have none.
- **Hashtags on Home posts** are shown one at a time and slide.
- **Behind You:** drifting icons. **Behind Subs:** a globe with stars.
- **Numbers the app counts roll** to their new value. Numbers people write in posts are never touched.
- **Likes, comments, reposts and bookmarks show their number on Home.** The bookmark number is shown only to the person who posted.
- With the phone's "remove animations" setting on, everything stands still.

## 2026-12-23: Files live in My Space, posts only point to them
Decided by Bru.

- **No downloads from posts.** Files, gizmos and anything else in a post can be opened, not downloaded there.
- **Bookmark to keep.** Bookmarking a post makes it appear in the person's My Space, where it opens the same way.
- **Uploads happen only in My Space.** Downloads were meant for My Space too, and were then switched off everywhere (see below).
- **All files are added to and deleted from My Space** (PDFs, gizmos, effects and so on). Articles are the exception.
- **The profile or post screen only writes articles.** It has no file upload.
- **Every file in My Space has a "Post it" option** when expanded. The file is already attached; the person adds a description and taps Post.
- **Deleting a post does not delete the file** from its owner's My Space.
- **If an admin removes a file,** people are warned 24 hours before it goes.

This replaces the earlier "Write or paste / Add a file" choice in New post.

### Still open
- If the maker deletes the post, what happens to other people's bookmarks of it?
- My Space files stay encrypted on the phone until posted today. Keep that, or store them on the server?

## 2026-12-23: Other decisions the same day
- Usernames show with @. # is only for hashtags.
- Home stays clean: nothing plays there, and a tap opens the post.
- Dory doesn't build gizmos. Its safe box supplies a starter set of 10 common tools that posted pages need.
- The CodePin box only presents gizmos made elsewhere. People paste the code or add the file; there is no editor or building tool in Dory.
- Hashtags are grouped into categories by us, not linked automatically (for example, #Cricket sits under Sports). First sort them into categories, then plan the rest. People browse a neat, compact page and choose what they want to see, never one huge list.
- Hashtags will show numbers in future, to attract people. This replaces the earlier "no counts on hashtags" rule; the design should leave room for them.
- The # page has tabs inside, and each category lists all of its hashtags.
- Each hashtag shows compact numbers right next to it, such as posts, reach and engagement.
- The # page only lists hashtags. A hashtag's posts are seen on Home, after the person adds it.
- Downloads are off everywhere for now, including My Space. Files can only be opened and previewed there. This answers the open question about downloading bookmarked files.
- New person's order: sign in with Google or Facebook, then one details page filled in with what the sign-in gave (asking only for what is missing), then choosing hashtags, then Home. This replaces the earlier idea of asking for details after some posts.
- The 10 tools for the CodePin box stay off the main code and the live server until Bru has reviewed them.
- The rolling hashtag page and the new person's sign-in are approved and joined into one final design. The mobile number stays optional.
- The design work isn't finished, so building it into the app waits.
