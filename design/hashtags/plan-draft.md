# Dory hashtags: categories and explore plan

23 December 2026. A text copy of the plan. **Draft: Bru hasn't approved the categories or the plan, and none of it is built.** The spreadsheet is `categories-draft.xlsx`.

Every hashtag sits in exactly one of 12 categories, set by hand. The # page shows those categories first, never one long list. Nothing in this plan is built yet.

## The 12 categories

All 1,047 hashtags people can use today are sorted. The full lists are in the spreadsheet “Dory hashtag categories, first draft”, where each hashtag has a drop-down to move it.

| Category | Hashtags | What is in it |
| --- | --- | --- |
| Stories & books | 110 | Stories, poems, comics, novels, writing tips |
| Art & design | 102 | Drawing, painting, crafts, logos, fashion |
| Tech | 75 | Code, web pages, AI, gadgets, spreadsheets |
| Science & maths | 93 | Physics, space, human body, algebra |
| Study | 140 | Notes, exams, teaching, languages |
| History & society | 57 | Empires, freedom struggle, law, politics |
| Money & work | 90 | Business, jobs, saving, taxes |
| Health & family | 63 | Fitness, medicine, parenting, self care |
| Food & home | 71 | Recipes, cooking, repairs, home |
| Nature & farming | 69 | Crops, animals, climate, gardening |
| Travel & culture | 86 | Places, festivals, religions, traditions |
| Fun | 91 | Sports, games, music, film, hobbies |

The 400 dark hashtags stay switched off, so they are not sorted.

Three placements to check first: languages sit under Study, Indian states and cities under Travel & culture, and music and film under Fun.

## New hashtags and editing

A hashtag somebody types goes into a 13th place called **More** until a person sorts it. Search finds it as soon as a live post carries it. Dory never guesses its category.

The admin panel already lists every used hashtag and can pin or hide one. Sorting needs four additions:

- A category column, with a drop-down to move a hashtag.
- An **Unsorted** view, most used first, so the ones that matter are sorted first.
- A small page to add, rename and reorder categories.
- The server keeps the category with each hashtag, so a change reaches phones without an app update.

Each change goes into the admin log, as pin and hide do today.

## What fills the # page

| List | Rule | What Dory has to start keeping |
| --- | --- | --- |
| Trending | Hashtags that at least 5 different people posted with in the last 7 days, most people first | Who posted with it this week |
| Latest | Shown in place of Trending when fewer than 3 hashtags pass that rule | Nothing new |
| New | First carried by a live post in the last 7 days | The day a hashtag was first used |
| A category | Hashtags with posts first, then “No posts yet” in a separate part | The newest live post of each hashtag |
| More | Hashtags nobody has sorted yet | Nothing new |

The numbers 5, 3 and 7 are starting guesses, not tested. They should be changeable in the admin panel.

**Stopping a few accounts from pushing a hashtag up:**

- People are counted, not posts. Fifty posts by one person count as one.
- An account counts only once it is 3 days old.
- One person can put at most 2 hashtags into New in a week.
- A hidden hashtag never shows in any list, and abusive ones are refused when typed.

**Privacy:** Dory keeps only totals for each hashtag today, no names. Counting different people means keeping a scrambled account code beside the hashtag for 7 days, then deleting it. The privacy page has to say so before this goes live.

## Numbers beside each hashtag

Every hashtag can show three true public numbers without tracking anyone new: **posts, reach and engagement**. Beside the name goes one number, posts, as in “#Cricket 128”. The hashtag’s own page shows all three on one line.

| Number | What it means | What Dory has today | What it needs | Privacy |
| --- | --- | --- | --- | --- |
| Posts | Live posts that carry the hashtag | Counted for every hashtag, shown only in the admin panel | Send it to the app | No change |
| Reach | Times files in those posts were opened. One person counts once per file, and the maker’s own opens don’t count | Counted for each file | Add up by hashtag | No change |
| Engagement | Useful taps, reposts, saves, comments and reactions on those posts, added together | Counted for each post | Add up by hashtag | No change |
| New this week | Posts added in the last 7 days | Each post has its date | Add up by hashtag | No change |
| People posting | Different people who posted with it | Each post has its maker | Add up by hashtag | A total only, no names |
| Followers | People who chose the hashtag for their Home | Not kept | Store each person’s choices | **Breaks a promise, see below** |

**Reach is opens, not different people.** Someone who opens three cricket files counts three times. Counting different people for each hashtag would mean a record of what each person reads, so this plan leaves it out. The app should say “opens” if anyone taps the number.

**Followers is the owner’s choice.** The privacy page says the hashtags people pick “are not stored with your account”. A followers number needs them stored, so that page would have to change first and people would have to be told. Recommended: not now.

**Running cost:** adding up once a night reads each live post once. Google’s free allowance is 50,000 reads a day, then $0.03 for each 100,000 ([Firestore pricing](https://cloud.google.com/firestore/pricing)). At 10,000 posts that stays inside the allowance if other use is low. Reach and engagement would be up to a day old.

**Rules that keep the numbers honest:**

- Never invent or round up a number. Short forms such as 1.2K are fine.
- Show no number at zero. “New” can stand there instead.
- A removed or hidden post leaves every total.
- A maker’s own taps on their own post don’t count toward engagement.

**Biggest risk:** small numbers push people away. “#Cricket 2” says the place is empty. A smallest number to show, such as 10 posts, could be set in the admin panel. The 10 is a guess to test.

## Build order

1. Agree the 12 categories.
2. Store them on the server and add editing to the admin panel.
3. Show the # page by category, with Latest and New.
4. Add Trending last. With few people posting, it would be empty or show one person’s posts.

**Strongest objection:** 1,047 hashtags with almost no posts is an empty shop. Hashtags with posts have to come first everywhere.

**Cheapest test:** show the 12 category names to 5 people. Ask each to find cricket, diabetes care, Telugu and a birthday invitation. If 2 or more people miss 2 or more of them, the categories are wrong and need changing before anything is built.

Links that Dory learns from posts are left out on purpose. Categories set by people come first.
