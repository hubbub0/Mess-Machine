# Play answer sheet: Production access, and the first upload

Written Dec 19 (MM-P72A). Two parts: the questions Google asks before a new personal account can go to production, and
the click path for putting the first build on the closed test (Card B, Dec 29). Nothing here is sent by Claude.

Tags: [Certain] checked in the repo, [Likely] how Play Console worked when written (labels may have moved).

## Part 1: Apply for production

[Likely] Google asks this only after the closed test has had at least 12 testers opted in for 14 days in a row.
Dashboard, "Apply for production". Answers to fill on the day; [brackets] are what only the test can tell.

### About your closed test

| Question | Draft answer |
|---|---|
| How did you recruit users for your closed test? | Friends, family and local musicians I invited by email, plus a few people who make music on their phones. Each got a download page with a tutorial and a tester guide. |
| How easy was it to recruit testers? | [Easy / Neither / Difficult]. [One line on what made it so.] |
| Describe the engagement you received from testers during your closed test | Testers used the app over the two weeks and sent [N] notes from the in-app bug button: [N] bugs, [N] tuning notes and [N] ideas. Crash and freeze reports arrived by themselves. |
| Summarize the feedback you received from testers | [Two or three lines: the main things people liked and the main problems they hit.] |

### About your app

| Question | Draft answer |
|---|---|
| Who is the intended audience of your app? | People 13 and over who like making music or messing with sound on a phone, from first-timers to producers who want a sketchpad. |
| Describe how your app provides value to users | It turns a phone into a hands-on beat machine: pads, a step grid, synths and the mic, with short lessons inside the app so beginners can make a loop in minutes. It works offline with no account and no ads. |
| How many installs do you expect in your app's first year? | [Pick a range, for example 1,000 to 10,000] |

### About your production readiness

| Question | Draft answer |
|---|---|
| What changes did you make to your app based on what you learned during closed testing? | [The fixes made from tester notes, one line each, with build numbers.] |
| How did you decide that your app is ready for production? | Every build passes an automated test of every screen and a run on an Android emulator before it ships. During the test, [N] builds went out, the crash reports dropped to [N], and the last [N] days had no new crash. |

## Part 2: Put the first build on the closed test (Card B, Dec 29)

Before this: the upload key secrets exist (your "Needs you" task), and a green build has added
`MessMachine-play.aab` to the latest release: https://github.com/hubbub0/Mess-Machine/releases/tag/latest

1. Download `MessMachine-play.aab` from the latest release to your computer.
2. Open Play Console: https://play.google.com/console and pick Mess Machine. (First time: Create app, name Mess
   Machine, App, Free, accept the declarations.)
3. Left menu: Test and release, Testing, **Closed testing**. Create a track or use "Closed testing - Alpha" [Likely].
4. **Testers** tab: choose Google Groups and enter the tester group's email (or Email lists with the 16 addresses).
   Save. Copy the "Join on the web" link: it should be
   https://play.google.com/apps/testing/app.shotgunstudio.messmachine (the download page's button uses it).
5. **Create new release**. Play App Signing: accept "Let Google manage and protect your app signing key"
   (recommended). Your upload key is the one in the GitHub secrets; Google keeps the real signing key.
6. Drag in `MessMachine-play.aab`. Release name: leave Play's (the build number). Release notes:
   "First test build. Tap the ladybug on the menu key to send Tyler a note."
7. Next, then **Save and publish** (Play may call it "Start rollout to Closed testing"). Google reviews the first
   test release; that can take a few days [Likely].
8. App content: fill the items in `PLAY-DATA-SAFETY.md` and `PLAY-CONTENT-RATING.md`, and the listing from
   `PLAY-STORE-LISTING.md`. Play will not send the release to review until these are done [Likely].

### Signing, in plain words

- [Certain] Your phone build ("latest" APK) is signed with the public key in the repo. That is fine for your phone and
  stays as it is.
- [Certain] The Play build is signed with a private upload key that never goes in the repo. Google re-signs it with
  its own key for testers.
- [Certain] Because the keys differ, a Play install and your phone build cannot install over each other. Keep your
  phone on the sideload build, or uninstall it (after sharing your messes to yourself) to try the Play one.
- After the first Play release, App integrity in Play Console shows Google's signing fingerprint (SHA-256). That goes
  in `web/account/.well-known/assetlinks.json` so links open the Play app (web/README.md, step 7).
