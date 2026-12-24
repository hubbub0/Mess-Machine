# Mess Machine launch prep (MM-P72A)

**Summary**
1. Everything Claude prepares for the Play closed test, made Dec 19 2026 (card MM-P72A, due Dec 31).
2. YES from Tyler on 6 items by Dec 30 (list below). Nothing here was sent or uploaded.
3. Done Dec 24, 2026: the upload key exists (kept by Tyler, backed up on his PC) and both GitHub secrets are saved, so every green build on main adds MessMachine-play.aab to the latest release.

## You review (YES by Dec 30)

| # | Item | File |
|---|---|---|
| 1 | Tutorial | [TUTORIAL.md](TUTORIAL.md) (the page `web/account/get/tutorial/` is made from it) |
| 2 | Tester guide | [TESTER-GUIDE.md](TESTER-GUIDE.md) (the page `web/account/get/testers/` is made from it) |
| 3 | Invite email | [INVITE-EMAIL.md](INVITE-EMAIL.md) |
| 4 | Privacy policy | [web/account/privacy/index.html](../../web/account/privacy/index.html) |
| 5 | Terms | [web/account/terms/index.html](../../web/account/terms/index.html) |
| 6 | Store listing | [PLAY-STORE-LISTING.md](PLAY-STORE-LISTING.md) |

Facts only you can give, used by the pages and sheets (answer with your YES):

- Support email shown on every page and the store listing. Goes in `MM_SUPPORT_EMAIL` in `web/account/config.js`.
- Developer name exactly as on Google Play (Shotgun Studio, or your own name for a personal account). Goes in
  `MM_DEVELOPER`.
- Terms say the law of the State of Washington, United States. Change it if that is wrong.
- The swear words in five sound names: rating Teen, or rename them (`PLAY-CONTENT-RATING.md`, decision).

## Also made (no review needed)

- Download page: `web/account/get/index.html`, a big "Join the test on Google Play" button plus the tutorial and tester
  guide. It lives on the account site (`web/README.md`), so it goes up with the privacy, terms and delete pages, at
  `https://<account site>/get/`.
- Delete-my-account page: `web/account/delete/index.html` (finished; now also says notes were never tied to an account).
- Play answer sheets: [PLAY-DATA-SAFETY.md](PLAY-DATA-SAFETY.md), [PLAY-CONTENT-RATING.md](PLAY-CONTENT-RATING.md),
  [PLAY-STORE-LISTING.md](PLAY-STORE-LISTING.md), [PLAY-PRODUCTION.md](PLAY-PRODUCTION.md) (production questions and
  the first-upload click path for Dec 29).
- Play-ready build: the `play` build type in `app/build.gradle.kts`. Same app, but no self-updater and no install
  permissions (`app/src/play/AndroidManifest.xml`), notes and crash reports go to Hubbub (Mess Machine, Notes) instead
  of GitHub, signed with a private upload key from GitHub secrets. Every green build on main makes it after the phone
  download is published and adds `MessMachine-play.aab` to the latest release, once the key exists. It is never
  uploaded to Play by the build. Tyler's sideload build and its updater are unchanged.

## After your YES

1. A worker fills the support email and developer name, and puts the account site up on Netlify (web/README.md steps
   1 to 5), so `/get/`, `/privacy/`, `/terms/` and `/delete/` are live.
2. The links in the invite email and the store listing get the real address.
3. Change the tutorial or tester guide in the Markdown, then run `python3 tools/launch-pages.py` to remake the pages.
