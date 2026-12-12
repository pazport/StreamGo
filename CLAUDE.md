# Working on FlixGoPlxy

- **Keep the two apps in step.** FlixGoPlxy is an Android app (`app/`) and a Roku channel
  (`roku/`). A change people can see goes into both in the same commit, unless it can't exist
  on one of them (the Android player work: FFmpeg, mpv, Dolby Vision, stall recovery, buffer
  settings, downloads, self-installing updates). Say so when a change is one-sided.
- Every push to main is a release (vX.Y.Z) with the APK and the Roku zip at the same version.
- Commit subjects and bodies are shown to users in the What's new popups and on the release
  page (`tools/release_notes.py`), so write them in plain language for people using the app.
- Checks: `./gradlew testDebugUnitTest`; for Roku, BrighterScript
  (`npx brighterscript@0 --project roku/bsconfig.json`), `python3 roku/tools/check_components.py`
  and `npx @rokucommunity/brs roku/tests/PlexTest.brs roku/components/lib/Plex.brs`.
- Never commit the signing keystore or passwords; they live only in GitHub secrets.
