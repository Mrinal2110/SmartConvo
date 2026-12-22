# dore 0.9.94, page by page

> Written just before the release. 0.9.94, with the security fixes, went live later the same day.

Dec 22, 2026

**dore 0.9.94 is built and passes its automated checks, but nobody has used it on a real phone, and it is not live.** The people using dore today still have 0.9.91.

“Works” below means that automated checks passed, with made-up data and a private test copy of the server. It does not mean that it was tried by hand.

## The app

| Page | Works | Not tested, or different from what you might expect |
| --- | --- | --- |
| Sign in | Continue with Google is the only way to make an account. People who already used an email can still sign in. | Real Google sign-in with this version. |
| Registration | Name and email come from Google. dore asks only for what is missing, including an Indian mobile number. | The number is not confirmed with a code. |
| Home | The saved Home shows first and clears when you sign out. Posts, hashtag filter, several files in one post, and 20 posts to look at before registration. | How smooth the movement feels on a phone. |
| My Space | File cards that open in place, this week, last week and months, search that opens out, hold to delete, and Undo. Removing a bookmark removes its copy. | Hold is set to 2 seconds. |
| Reader | Scanned pages, and pictures inside Word, PowerPoint and PDF files, are read as text. | Reading pictures on a real phone. Files already in My Space must be added again to get this. |
| Chat | Answers link to the line they came from. The chat menu has Read file and Clear chat. | Voice, because it needs a phone. |
| Tag chat | Ask several files at once, compare two files, and see which file and line an answer used. | Comparing still makes mistakes: 17 of 24 test questions were right on the last first run. |
| Post and file details | Read, Save and Download, the numbers, comments, and deleting one file while the post stays. | Uploading to and downloading from the live storage. |
| Comments | Anyone whose Home is open can comment. The panel fits the number of comments. | The Loved button is gone from this panel. |
| Community | Discover, Following and Yours. It is locked for everyone except admins and the people an admin lets in. | The lock does nothing until its switch is turned on at release. |
| New community and new post | Three communities for each account in total, and a proper question on each step. | Nobody has been chosen to check a community’s proof. |
| Profile | Full name, no Google photo, and only totals from My Space. | Reinstalling may count the same files again. |
| Activity | Only for people who posted or asked something. | Notifications arriving on a real phone. |
| Settings | Grouped, with Update app kept for the testing period. | Updating a phone from 0.9.91 to 0.9.94. |

## The admin panel

Every page was run against the new server with made-up people, and nothing failed to match: people, uploads, moderation, bulk access with undo, groups, installs, settings and staff. The page for reviewing answers is still the old, separate one.

## The server and security

- 253 server checks passed and 3 were skipped.
- The security fixes are written and tested but not on Git. They go up when the repository is private.
- The app is harder to take apart, and new builds no longer appear on GitHub’s public pages. A determined person can still study an app on their own phone.
- The privacy policy and terms still have blanks for the name, email, phone number and city.

## Only drawn, not built

- Trending hashtags and popular files in Discover. You said these are for later.
- The other looks: Headline, Paper and Blocks. The app uses the current one.

## Choices made without asking you

Tell me if you want any of these changed.

- Following no longer lists new uploads, and Yours no longer lists your uploads. They are on Home and on the community’s page.
- A community’s page does not show who owns it.
- A photo is hidden after 5 reports, and only accounts with a confirmed email can report.
- Comments are limited to 20 a day for new accounts and 60 a day later.
- Useful marks and new followers show in Activity but send no notification.
- A copy someone already downloaded stays on their phone after the file is deleted.
- Undoing a takedown also removes the strike.
- The blurred background needs Android 12 or newer. The welcome slides no longer mention Community, so people without access don’t see its name there.

## To try on a phone before release

1. Update a phone that has 0.9.91, and check that its files are still there.
2. Sign in with Google and register.
3. Add a Word file with a poster in it, a PowerPoint slide that is only a picture, and a PDF page with both text and a picture. Ask about each one.
4. Post a file, then save, download and delete it.
5. Check that a normal account sees no way into Community.

## Questions for you

None of these stops the work.

1. Should an upload that someone cancels use up one of the day’s posts? I suggest no.
2. Is 2 seconds the right time to hold Delete?
3. Should everyone see the names of a person’s followers?
4. May two accounts use the same mobile number?
5. Who checks a community’s proof before it gets the verified mark?
6. Should saved groups in the admin panel fill themselves?
