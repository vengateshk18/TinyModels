# Contributing to TinyModels

Thanks for helping! TinyModels is a community project — issues, pull requests, and
ideas are all welcome.

## Ways to contribute

- **Report bugs** — use the bug-report issue template; include device model, RAM,
  Android version, model + file used, and steps to reproduce.
- **Fix bugs / add features** — comment on the issue first so work isn't duplicated.
- **Improve docs** — README, privacy site (`docs/*.html`), code comments.
- **Add tests** — unit tests live beside the tree under `app/src/test`; run the full
  suite before pushing.

## Setup

```bash
git clone https://github.com/vengateshk18/TinyModels.git
cd TinyModels
./gradlew :app:assembleDebug
```

Requirements: a recent Android Studio, JDK 17, and Android SDK 37. An arm64 device with ≥ 4 GB RAM is
needed to actually run models; UI-only changes build and test without one.

## Workflow

1. Fork the repo and create a branch from `main`:
   `git checkout -b feat/short-description` (or `fix/...`).
2. Make focused changes — one concern per PR, no drive-by refactors.
3. Verify: `./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug`.
   Add regression tests for behavior changes. Follow `AGENTS.md` for local toolchain and device-testing rules.
4. Keep the privacy promise: no new network calls, SDKs, or permissions without
   calling it out in the PR **and** updating `docs/privacy.html` + `docs/security.html`.
5. Open the PR against `main` with a clear description, test evidence, and screenshots
   for UI changes.

## Code style

- Kotlin + Jetpack Compose, MVI (single immutable `UiState` per screen).
- Match surrounding code; keep functions small and named after behavior.
- User-visible text belongs in Android string resources. Add matching translations and format placeholders in all seven non-English locales. Errors should be understandable and never expose stack traces.

## Release checks

- Run CI against the merged candidate. On a test device, upgrade from the last
  signed Play build with existing local data; confirm chats, model files, preferences,
  and widgets survive. Test a fresh install separately.
- Check App Lock and widgets around leaving the app, back navigation, rotation,
  and restore; check Chat ↔ Voice handoff and ads with test creatives.
- Use a version code higher than the highest code already in Play Console. Verify
  signing, privacy policy, Contains ads and Data safety before rollout.
- Publish and verify AdMob consent configuration only after the linked privacy
  policy is live. Never use live clicks to test placements.

## Code of Conduct

Be kind and constructive — see [CODE_OF_CONDUCT.md](CODE_OF_CONDUCT.md).
