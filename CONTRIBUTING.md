# Contributing

Thanks for helping. Bug reports, ideas and pull requests are all welcome.

## Reporting a problem

Open an issue with the bug report form. If it is about connecting or sending, attach the log from
**Settings → Diagnostics → Share**; it is plain English and contains no personal data.

## Making a change

1. Fork the repository and create a branch from `main`.
2. Build and test locally (JDK 21, Android SDK platform 37.2):

   ```bash
   ./gradlew :protocol:test :app:testDebugUnitTest :app:lintRelease :app:assembleDebug
   ```

3. Keep the change focused, and follow the style of the code around it (Kotlin, Jetpack Compose,
   Material 3). User-visible text goes into `strings.xml` in all three languages: English,
   Traditional Chinese and Simplified Chinese.
4. Protocol changes belong in `protocol/` with a test against the simulated badge, and an update
   to `docs/protocol.md` saying what was verified on a real badge.
5. Open a pull request. The `check` workflow must pass; pull requests are squash-merged.

Commit messages follow [Conventional Commits](https://www.conventionalcommits.org/), for example
`fix(editor): keep stickers inside the screen`.

## Hardware

Please never flash or modify badge firmware from Badgeek. Changes are tested in demo mode and, when
they touch Bluetooth, on a real badge; say in the pull request which you did.
