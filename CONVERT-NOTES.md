# CONVERT-NOTES

Working notes for the React Native to Kotlin conversion. The phase hand-back is kept at the
top so the reviewer sees it first.

## Phase 1 review: PASSED (2026-12-15)

Checked by the reviewer:
- Shared files `server/src/shared/syncProtocol.ts` and `photoSync.ts` are byte-identical to the
  old `src/lib` files; `src/lib` re-exports them. The Worker bundles (`wrangler deploy --dry-run`,
  nothing deployed).
- `npx tsc --noEmit`, `server` typecheck, `npx jest` (586/586) and
  `./gradlew :core:test :app:testDebugUnitTest :app:lintDebug assembleDebug assembleRelease ktlintCheck` all pass.
- Release APK signer SHA-256 `4ad8598b...0fdf` equals the app installed on the OnePlus
  (versionCode 1), and the new versionCode is 2, so it will install over it with data kept.
- Commit has no AI attribution.

Fixed by the reviewer:
- **Compose names back to PascalCase.** Lowercase composables were a workaround for ktlint;
  `kotlin-app/.editorconfig` now sets `ktlint_function_naming_ignore_when_annotated_with = Composable`.
  From now on every composable is PascalCase (`HomeScreen`, `SettingsRow`).
- **New `preview` build type** (`com.snapspend.app.preview`, name "Snap Spend Preview",
  `app/src/preview/res`). It installs beside the real app, so every phase can be checked on the
  OnePlus without replacing it. Installed and launched on the OnePlus: shows "Snap Spend Preview".

For later phases:
- Phase 9: Google sign-in only works for `com.snapspend.app` (OAuth client), so sign-in is checked
  with the release build at the switch, not in the preview build.
- Phase 5: the preview app can't read the real app's database (separate sandbox). Test the
  legacy importer with fixture DBs and a copy of the owner's DB pulled by the reviewer.
- Phase 10: the Worker resolves `zod` from the repo-root `node_modules`. Before the React Native
  files are deleted, add `zod` to `server/package.json`.
- AGP 9 deprecation warnings (`android.builtInKotlin=false`, old DSL) are accepted for now.

## Phase 1 handed back (2026-12-15)

- **What was ported**
  - `src/lib/syncProtocol.ts` and `src/lib/photoSync.ts` are now thin re-exports of
    `server/src/shared/syncProtocol.ts` and `server/src/shared/photoSync.ts`. The shared copies are
    the single source of truth. `server/src/index.ts`, `server/src/sync.ts`,
    `server/src/photos.ts` and `__tests__/syncServer.test.ts` import the shared copies.
  - New `kotlin-app/` project: Gradle KTS root, `core` Kotlin/JVM module, `app` Android module,
    version catalog, wrapper, ktlint, signing, minSdk 24, arm64-v8a only, desugaring on, R8 off.
  - Empty Compose app showing "Snap Spend", with the adaptive icon, monochrome icon (API 33+),
    round icon, legacy launcher icons and the splash from `assets/images/`.
  - Contract fixtures in `kotlin-app/core/src/test/resources/`: one of every sync document kind,
    an old receipt document without the optional fields, an old backup without `categories` /
    `balance`, and a full response fixture.
- **Tests**
  - TypeScript: 586/586 pass. The 36 sync/photo/API tests that exercise the moved files pass.
  - Kotlin: 1/1 skeleton test passes (`core`). 0 of the TypeScript tests are ported in Phase 1 by
    design; the sync, photo and backup tests are scheduled for Phase 3 (mapping below).
  - Fixtures were checked against the zod schemas with a temporary Jest test (8/8 passed), then the
    temporary test was removed. The fixtures are not part of the counted suite.
- **Commands run and result**
  - `cd server && npm run typecheck`: passes.
  - `npx tsc --noEmit`: passes.
  - `npx jest --runInBand`: `Test Suites: 44 passed, 44 total` and `Tests: 586 passed, 586 total`.
  - `cd kotlin-app && ./gradlew :core:test :app:testDebugUnitTest :app:lintDebug assembleDebug ktlintCheck`:
    `BUILD SUCCESSFUL`.
  - APK check: package `com.snapspend.app`, versionCode `2`, minSdk `24`, targetSdk `37`,
    native-code `arm64-v8a`, signed by `CN=Snap Spend, O=Personal, C=HU`,
    SHA-256 `4ad8598b...0fdf` (the owner's existing key).
- **Known gaps, guesses, differences**
  - Versions: AGP 9.5.3, Gradle 9.9.4, Kotlin 2.4.21, Compose BOM 2026.11.01, jvmTarget 17.
    `compileSdk = 37` with `compileSdkMinor = 2` because the cached Compose/material3 artifacts
    require API 37.1 or 37.2.
  - AGP 9 built-in Kotlin is disabled (`android.builtInKotlin=false`, `android.newDsl=false`) so
    the Kotlin Android plugin and the standard DSL work as before. This prints deprecation
    warnings but builds cleanly. Revisit when AGP 10 arrives.
  - ktlint 15.0.1 flags the usual PascalCase Compose names, so the two composables are lowercase
    (`snapSpendTitle`, `snapSpendTitlePreview`).
  - Splash is a `windowBackground` layer-list (`Theme.SnapSpend.Starting`), not
    `core-splashscreen`. Android 12+ still draws its system splash from the launcher icon. The
    white/black background follows `values` / `values-night`, matching `app.json`.
  - `versionCode = 2`, `versionName = "2.0.0"`. Debug and release both use the owner's release key
    when the `SNAPSPEND_RELEASE_*` Gradle properties exist; otherwise debug falls back to the
    standard debug key.
  - The catalog already lists Room, KSP, DataStore and Navigation Compose for later phases, but
    none is applied or resolved yet. The KSP/Room versions are provisional.
  - The Worker still resolves `zod` from the repo-root `node_modules`, exactly as it already did
    before this move. `server/package.json` was not changed.
  - No `AppContainer`, navigation, theme, database or real screen yet; those start in later phases.
- **Reviewer checks on the phone**
  - Do not install this Phase 1 APK on the owner's daily OnePlus. It has the owner's key and
    versionCode 2, so it would replace the real app with the empty shell. Use an emulator or spare
    device to check that it launches and shows "Snap Spend".
  - Check the launcher icon, monochrome icon and splash against the old app.

## Test mapping (Phase 1 scope)

| TypeScript test | Kotlin test | Scheduled |
|---|---|---|
| `__tests__/syncServer.test.ts` | `core/src/test/.../SyncProtocolTest.kt` and `SyncServerContractTest.kt` | Phase 3 |
| `__tests__/sync.test.ts` | `core/src/test/.../SyncProtocolTest.kt`, app repository tests | Phase 3 / 5 |
| `__tests__/syncApi.test.ts` | `core/src/test/.../SyncApiTest.kt` with MockWebServer | Phase 3 |
| `__tests__/photoSync.test.ts` | `core/src/test/.../PhotoSyncTest.kt` | Phase 3 |
| `__tests__/photoGallery.test.ts` | `core/src/test/.../PhotoGalleryTest.kt` | Phase 3 |
| `__tests__/backup.test.ts` | `core/src/test/.../BackupTest.kt`, Room merge test | Phase 3 / 5 |
| `__tests__/fixtures/golden.ts` | `core/src/test/resources/` golden files | Phase 2 |

Fixtures created now (all validated against the zod schemas):

- `sync/receipt_full.json`: current receipt document with every optional field present.
- `sync/receipt_old.json`: older receipt document without `photos`, `walletKey`,
  `walletDescriptor`, `walletNoReceipt`, the transfer fields, the pass fields or `currency`.
- `sync/categories.json`, `sync/aliases.json`, `sync/balance.json`: one of each list/balance doc.
- `sync/sync_response.json`: push/pull response containing one of every document kind.
- `backup/backup_v1.json`: current v1 backup with categories and balance.
- `backup/backup_v1_old.json`: older v1 backup without categories and balance.

## Open questions

1. Confirm the AGP/Kotlin/Gradle trio and `targetSdk = 37` (minor 0) against the phones. The
   compile side needs 37.2 only because of the Compose artifacts.
2. Confirm the provisional Room/KSP/DataStore/Navigation versions before Phase 5, when they are
   first resolved.
3. Decide whether the final UI wants the Android 12 system splash to use `core-splashscreen` for a
   closer match to the Expo splash. Phase 1 keeps it dependency-free.
4. The fixture files are hand-written from the schemas. They can be regenerated from the
   TypeScript tests later if the wire format changes.
