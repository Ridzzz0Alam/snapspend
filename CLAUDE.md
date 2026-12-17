# CLAUDE.md — Snap Spend

You are building **Snap Spend**, a personal Android receipt-scanning expense tracker.
Owner: a single user in Debrecen, Hungary. Not published to any store. Installed by sideloading an APK.

Read these before doing anything, every session:
1. `docs/SPEC.md` is the source of truth for features, data model, Gemini contract and output format.
2. `docs/PROGRESS.md` is the phased checklist. Work only on the **first unchecked phase**.
3. `docs/DECISIONS.md` records decisions already made (create it if missing). Don't re-litigate them.

## Target devices
- Samsung Galaxy S23 Ultra (recent Android) and OnePlus 7 (Android 12).
- `minSdk` 24 (Android 7.0), `arm64-v8a` only. Must run on both phones. Android only.

## Stack (fixed, do not swap without asking; D119, D120)
- Native **Kotlin** + Jetpack Compose + Navigation Compose, in `kotlin-app/` (Gradle, JDK 17). Versions are in `kotlin-app/gradle/libs.versions.toml`.
- Two modules: `core` (pure Kotlin, no Android imports) and `app` (Android).
- Room (`snapspend-room.db`) for data, DataStore for settings, encrypted storage for API keys and the sync token
- ML Kit document scanner for capture; the photo picker for gallery
- OkHttp + kotlinx.serialization for Gemini, the other AI providers and sync. No AI SDKs.
- WorkManager for background sync; Credential Manager for Google sign-in
- JUnit and Robolectric for tests, ktlint for style
- `server/`: the sync Worker stays **TypeScript** (Cloudflare Workers, Neon Postgres, R2, `zod`), with Vitest tests in `server/test/`

## Hard rules
- **Money is an integer `Long` in minor units**: whole forints for HUF, cents for EUR and USD (D117). Never floats for money. Quantities may be REAL (e.g. 0.792 kg).
- All AI output is validated (`core/receipt`) before touching the DB. Invalid → show the error and allow manual edit or retry. Never crash.
- Never log or print the API key. `.env*`, `*.keystore` and `credentials*` go in `.gitignore`.
- Formatting of the Daily Log must match `docs/SPEC.md §6` **exactly**. The golden tests there are the contract.
- Keep business logic (formatting, totals, validation, Gemini parsing) in the `core` module as pure, unit-tested Kotlin. Screens stay thin.
- In `kotlin-app/`, run `./gradlew :core:test :app:testDebugUnitTest :app:lintDebug ktlintCheck` before you mark anything done. After a change in `server/`, run `npm run typecheck` and `npm test` there. All must pass.
- Never change the package name `com.snapspend.app` or the signing key, or the app can no longer update in place. Test with the preview build first.
- Any Room schema change needs a version bump and a migration.
- Small commits, one per completed checklist item, conventional messages (`feat:`, `fix:`, `test:`, `chore:`).
- **No AI attribution in git.** Never add `Co-Authored-By` trailers or "Generated with Claude Code" lines to commits or PRs. Commits are authored solely by the owner's configured git identity, so the agent never appears as a co-author or in the GitHub Contributors tab.
- Git remote: `git@github.com:Ridzzz0Alam/snapspend.git` (branch `main`).
- If something in SPEC is ambiguous, choose the simplest reasonable option, write it in `docs/DECISIONS.md`, and continue.
- If you are blocked (missing tool, failing native build you cannot fix after 2 attempts), stop and write the blocker at the top of `docs/PROGRESS.md` under `## BLOCKED`.

## Folder layout
```
kotlin-app/core/     pure Kotlin: money, format (Daily Log), receipt, llm, totals, items, sync, backup, export
kotlin-app/app/      Android: data (Room, repositories), sync, wallet, dailytotal, media, notifications, ui
server/              sync Worker (TypeScript): src/, src/shared/ (sync document format), test/
scripts/             make-icons.py, make-tone.py
docs/                SPEC.md, PROGRESS.md, DECISIONS.md
```
Older entries in `docs/` and `CONVERT*.md` name files of the old React Native app (`src/`, `app/`, `modules/`).
That code is no longer in the repo; it is in git history up to the commit that removed it (D120).

## Definition of done for a phase
All items checked, typecheck and tests green, app launches on a connected phone via `./gradlew :app:installPreview`,
and a short "How to verify" note added under the phase in PROGRESS.md.
