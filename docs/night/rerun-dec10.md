# Rerun of build 326 (Dec 10)

- Build 326 (be839fd, the Dec 9 merge) never published: GitHub's side failed that morning (the apk job hit the
  45-minute limit with no test output, the macOS job was never picked up, "Internal server error" on the run).
  The same tree passed the big test on night/dec9 (run 324, 7m 50s).
- An empty commit does not start "Build the app": its push filter (`paths-ignore`) needs at least one changed file.
  A rerun commit must touch a file, e.g. this one under docs/, with `[same app]` in the message to skip the big test.
