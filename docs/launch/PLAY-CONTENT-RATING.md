# Play answer sheet: Content rating and target audience

For Play Console, App content: Content rating (the IARC questionnaire) and Target audience and content. Written Dec 19
(MM-P72A). One decision is yours (YES or change), marked below.

## Content rating questionnaire

| Question | Answer | Why |
|---|---|---|
| Email for the rating certificate | [your Play Console email] | |
| Category | **All other app types** (a music making app; not a game, not social media) [Likely] | aRPGio mode is a small game inside a music tool |
| Violence | **No** | Creature and anatomy-chart art, no violence shown |
| Sexuality | **No** | |
| Language: does the app contain profanity or crude humor? | **Yes, strong language** | See the decision below |
| Controlled substances | **No** | |
| Gambling (real or simulated) | **No** | |
| Can users interact or exchange content with each other? | **Yes** | Shared messes, invite links, share links (with an account) |
| Does the app share the user's current physical location with other users? | **No** | |
| Does the app allow users to purchase digital goods? | **No** | |
| Does the app contain unrestricted internet access (a browser)? | **No** | |
| Is the app a web browser or search engine? | **No** | |
| Is the app primarily news or educational? | **No** | |

Expected result [Guessing]: Teen (ESRB) and 16 (PEGI) with "Strong Language" and "Users Interact", because of the
language below.

### Decision: the swear words in sound names (YES or change)

[Certain] Five of the built-in loops carry the f-word in their names, each as a loop and a hit (10 entries in
`app/src/main/assets/sounds/library.json`): "Fat Glide Fuckers", "Sick fuckin beat", "Snippy Fuck", "DysFunked hope i
didnt fuck it up" (and "What Cannot Be Killed", which is fine). The names show in the Sounds list. The audio itself was
not checked for words.

- **A (as written above):** answer Yes to strong language and take a Teen / 16 rating. Nothing changes in the app.
- **B:** rename those sounds for every build (for example "Fat Glide F-ers"), then answer No and get a lower rating.
  That is a separate small job.

Either way the answers must match the app: Google checks, and a wrong rating can take the app down.

## Target audience and content

| Question | Answer |
|---|---|
| Target age groups | **13 to 15, 16 to 17, 18 and over** (not under 13) |
| Could the app unintentionally appeal to children? | **No** [Guessing], see the note |
| Store listing presence | No ads; the listing words avoid "for kids" |

Note: [Certain] the app has a Kids mode (MM-P67) and a kids' lesson. [Likely] Choosing an under-13 age group puts the
app under Play's Families policy, which does not fit email accounts, user content and the swear words. Keeping
13 and over, and leaving Kids mode out of the store listing, is the simpler path. Google may still ask about Kids mode
in review; the honest answer is that it is a simple play screen for small hands with an adult, inside an app for 13
and over.

## Other App content items (same page in Play Console)

| Item | Answer |
|---|---|
| Privacy policy | `https://<account site>/privacy/` |
| Ads | **No ads** |
| App access | **Some functionality is restricted**: online messes and playing together need an account. Give reviewers the review account from `docs/ACCOUNTS-SPEC.md` (one hand-made account `review@<site host>` with a password; type the email, then the password where the code goes). Make it on the server first. Everything else works without signing in. |
| News app | No |
| COVID-19 contact tracing | No |
| Government app | No |
| Financial features | None |
| Health | None |
| Foreground service permissions | `mediaPlayback`: "Keeps your loop playing when you leave the app or turn the screen off, with a notification that has Stop." Play may ask for a short screen recording of that [Likely]. |
