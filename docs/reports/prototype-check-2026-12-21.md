# dore prototype check

Dec 21, 2026

The look is close, but the prototype isn’t ready to copy into the app. The biggest gaps are the missing sign-in and lock, publishers who can’t answer anyone, and actions that say they worked when nothing changed. I opened all 11 app screens in light and dark, pressed the buttons, and checked the 3 console pages. This is the [version from 7:03 PM](https://claude.ai/artifact/EYd42T9KEDwwipmcjLGUfi), with the new Home. Nothing was changed.

## Fix these first

1. **No sign-in or lock.** The prototype starts on an open Home. The [lock design](https://claude.ai/artifact/52WDeoTB1bKUgyZUVTofdr) covers this.
2. **A publisher can’t answer.** Doubts and questions on your own community say “Waiting for an answer”, but there is no button to reply.
3. **Adding a file to My Space adds nothing.** It says “In My Space” at 100%, and the list stays the same.
4. **Ask and Download choices are ignored.** They are asked for when making a community, then never saved or used.
5. **Two communities can have the same name.** I made a second “Ward 12 Council”. It replaced the verified one, and its posts showed under mine.
6. **Back goes to the wrong place.** Science, then Meera, then Maths, then Back twice shows Maths again instead of Science.
7. **Most files can’t be read.** Read opens only Housing scheme guidelines, always at page 7 of 64, with no way to change page.

## Buttons that do nothing yet

The first six only show “This part stays as it is today”.

| Screen | Button | What’s needed |
| --- | --- | --- |
| Profile | Settings | A grouped settings page |
| My Space, + | Paste text | A box to paste into, and a name for the file |
| My Space, + | Follow a folder | Choose a folder, then show it’s being followed |
| My Space, three dots | Add a tag | Pick or make a tag |
| New post | Add a file | Pick, remove and reorder files |
| New post | Add an image | Pick one, or hide the button for now |
| Every file except one | Read | Open that file |
| Chat | Typing your own question | Only the suggested questions get an answer |
| Inbox | Both messages | Open the answer or the post |
| Own analytics | The waiting doubt | Open it, ready to answer |
| Person page | Followers, communities, documents | Make them work, as Followers does on your own profile |
| File details | Comments count | Open the comments |

## Bugs

| Screen | What happens | What’s needed |
| --- | --- | --- |
| My Space | Opening the last file’s details leaves its Read button under the pill | Scroll until the whole card clears the pill |
| My Space | After deleting Rent agreement 2026, #Rent still says 2 files and still opens the deleted file | Update the tag when a file goes |
| My Space and Community | A search with no match shows an empty page | Say nothing was found |
| Community | Search hides files but leaves every community showing | Search communities and people too |
| Home | Removing every hashtag changes nothing in the feed | Decide what the feed shows with no hashtags |
| Home | The blue dot on the bell stays after the inbox is opened | Clear it |
| Home and lists | Back returns to the top of the page, not where you were | Remember the place |
| Profile | Back from Activity returns to the Communities tab | Remember the tab |
| New post | A second post in another community takes the file out of the first one | Give each post its own file |
| New community | Leaving at step 2 reopens at step 2 next time | Start again, or offer to continue the draft |
| Following | Following Meera doesn’t change her follower count | Add one |
| Upload | There is no cancel button | Add one |
| File details, Home | No close button, and the Esc key does nothing | Add a cross, as the comments have |

## Logic that doesn’t add up

| Screen | Problem | Suggestion |
| --- | --- | --- |
| Activity | “Kabir asked a doubt” opens the community’s Documents tab | Open that doubt |
| New post | With several communities, + picks the newest one without asking | Ask which community |
| Following a person | You can’t unfollow just one of their communities | Allow a mute for each community |
| Chat | Tapping “Page 2, line 4” turns Spotlight back on after you switched it off | Show the line once and leave the switch alone |
| Community page | The header says 12 doubts, but the tab lists 3. English says 6 documents, but lists none | Make counts match, or show “See all” |
| Chat | River walk stories and Shop stock list answer “Who can apply?” | Use questions that fit each file |
| New community | “I’m in the audience” can still create one and post | Keep it, but show the person’s role on the page |
| Everywhere | People can’t report a post, but the console has a Reports page | Add Report to posts, files and comments |
| Own community | No way to edit it, or to delete a post | Add Edit and Delete for the owner |

## Layout, against your visual rules

| Rule | Where it breaks |
| --- | --- |
| Long names wrap | A long community name is cut off in lists with no dots, and cut mid-word when it’s created. File names in a Home post are also cut |
| One card style | Files are white cards on Home, lined rows in Community, and a floating card when opened in My Space |
| Fewer lines | A Home post has a card edge, a dotted line and a full line. The dotted line can go when there’s one file |
| No gradients behind text | Post text fades behind the pill, and the console has a blue gradient behind its headings |
| Labels of 1 or 2 words | “people opened it”, “Words on each sheet”, “Documents people react to most” |
| Real names and photos | Posters are drawn shapes, not photos |
| No placeholder text | “No documents in this sample” on a new community. The page behind most chats is filler text |
| Status bar | There isn’t one, so screens start right at the top edge |
| Buttons above the keyboard | Never shown for chat, comments, search, New post or New community |
| Left align | Numbers under a profile name spread to both edges, so the last one doesn’t line up with anything below |
| Black and white first | Coloured posters fill most of Discover |

Two more: hashtags at the edges are very small sideways capitals, which are hard to read. Some tap areas are too short, such as the name on a post and “Page 2, line 4”, both 26 high. Android recommends at least 48.

## Screens that are missing

- Sign-in, dore sign-up and profile setup
- Settings
- Making a tag, and choosing its files
- Answering a doubt or a question
- Editing a community, and deleting a post
- Reporting a post, file or comment
- Swiping a My Space row for Tag and Delete, which is in the app
- No internet, failed upload and wrong file type
- An empty My Space for someone new

## Admin console

| Page | Problem | What’s needed |
| --- | --- | --- |
| App look | 17 settings change the small preview at most, never the phone. They include text size, card style, time, verified mark, Repost, message size and the sign-up switch | Connect each one |
| App look | The Motion and Access tabs don’t change the preview | Play the motion, and show the locked pill |
| App look | Reset says “Published”, and the glow colour doesn’t go back | Reset everything, then wait for Publish |
| Reports | Keep and Remove do the same thing: the report disappears, with no confirm and no Undo | Two real results, and Undo |
| Reports | The reported item can’t be opened | Open it before deciding |
| Menu | Only 3 pages. There is no People page, so Community access can’t be given | Add People first |

## What works well

- The top bar on Home leaves and returns as one piece
- The fan of files, and one bookmark per file
- Chat with Spotlight: the page glides to the right line each time, and starts blurred on reopening
- Comments: they scroll, and the box to add one stays in place
- Hold to delete, with Undo
- Light and dark match on every screen
- No code errors appeared while testing
