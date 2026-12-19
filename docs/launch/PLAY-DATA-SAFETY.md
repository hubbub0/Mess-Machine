# Play answer sheet: Data safety

For Play Console, App content, Data safety. Written Dec 19 (MM-P72A) from the Play build's code (build type `play`) and
the privacy page (`web/account/privacy/`). If the app changes what it sends, change this sheet and the privacy page
together.

Tags: [Certain] read from the code, [Likely] how Play's form worked when written (wording may have moved).

## Section 1: Data collection and security

| Question | Answer |
|---|---|
| Does your app collect or share any of the required user data types? | **Yes** |
| Is all of the user data collected by your app encrypted in transit? | **Yes** (every call is HTTPS: Supabase, Hubbub's note drop-box, GitHub) [Certain] |
| Do you provide a way for users to request that their data is deleted? | **Yes**: in the app (Messes, your name, Delete account) and on the web at `https://<account site>/delete/` |
| Delete account URL | `https://<account site>/delete/` (the account site from `web/README.md`; the address is fixed once the site is up) |

## Section 2: Data types

Only what leaves the phone counts. Messes, sounds and mic takes kept on the phone are not "collected" [Likely]. Nothing
is shared with third parties: Supabase, Netlify and the mail service work for us, which Play counts as service
providers, not sharing [Likely].

| Data type (Play's name) | Collected | Shared | Optional? | Why (Play's purposes) | What it is in Mess Machine |
|---|---|---|---|---|---|
| Personal info: **Email address** | Yes | No | Optional (only with an account) | Account management, App functionality | Sign-in codes go to it |
| Personal info: **Name** | Yes | No | Optional (only with an account) | Account management, App functionality | The display name you pick, shown to people you share with |
| Personal info: **User IDs** | Yes | No | Optional (only with an account) | Account management | The account number the server makes |
| Audio: **Voice or sound recordings** | Yes | No | Optional (only sounds you put in an online mess) | App functionality | Mic takes and sounds saved online with an account, and sounds offered to the Vault |
| App activity: **Other user-generated content** | Yes | No | Optional | App functionality | Online messes and their history, reports, and the text of bug notes |
| App activity: **App interactions** | Yes | No | Optional (only when you send a note) | Analytics | The last few taps attached to a bug note |
| App info and performance: **Crash logs** | Yes | No | **Required** (sent by itself after a crash) | Analytics | Crash, freeze and memory-close reports: the error, build, phone model, Android version |
| App info and performance: **Diagnostics** | Yes | No | Optional (only when you send a note) | Analytics | Audio buffer, underruns and slow audio blocks in a bug note |

Not collected (answer No): location, financial info, health and fitness, messages, photos and videos, files and docs,
calendar, contacts, web browsing, device or other IDs, installed apps, search history. The phone model is not a device
ID [Likely].

For every type above: **processed ephemerally: No**.

## Notes for Tyler

- [Certain] The Play build sends crash reports by itself (the sideload build only does with your GitHub key), which is
  why Crash logs is Required.
- [Certain] Speech to text for voice notes is the phone's own speech service. We never get the sound, so it is not
  listed.
- [Certain] The app has no ads, analytics libraries or trackers.
- If accounts are switched off for the test, the account rows still stay: the code ships in the build.
