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

## Phase 2 review: PASSED with fixes (2026-12-15)

Checked by the reviewer: every Phase 2 Kotlin file was read side by side with its TypeScript
(money, format, totals, dates, ranges, calendar, homeDays, monthView, categories, normalize).
Golden files equal SPEC §6 byte for byte. Rounding (`Math.round`), separators, negative amounts,
`lowercase()` (locale-free) and sort order all match. All checks pass: 91 Kotlin tests.

Fixed by the reviewer (regression tests in `core/src/test/.../ReviewPhase2Test.kt`):
- **kg quantities rounded differently from the old app.** `String.format("%.3f")` rounds the
  decimal text, JS `toFixed(3)` rounds the exact binary value: 0.7925 kg printed `0.793Kg`
  instead of `0.792Kg` (also 1.2945, 1.0005, 1.1115). Now `BigDecimal(value).setScale(3, HALF_UP)`.
- **Fractional piece quantities** printed `5.0E-4` where JS prints `0.0005`. Now plain decimals.
- **`groupDays` lost the TS generic**, so Home rows had no expense id to open. Now
  `groupDays(rows) { it.data }` returns `HomeDay<R>` with the caller's row; the old
  `groupDays(List<ReceiptData>)` overload stays for tests.
- **Crashes on malformed dates** (JS doesn't throw): `formatLogDate` returns the text as stored,
  `dailyTotals` skips a date it can't read.
- **Years 0-99** were accepted by `parseDisplayDate`; JS rejects them (Date.UTC maps them to 19xx).
- **Empty `min`/`max`** in `isSelectable`, `monthAfter`, `monthBefore` now mean "no limit", as in JS.

For later phases:
- Never use `String.format` for numbers that must match the old app (see CONVERT.md §9).
- `LocalDate.parse` / `YearMonth.parse` throw on bad input. Dates from the DB and from sync are
  validated, but anything typed or read by the LLM must go through `parseDisplayDate` first.

## Phase 3 review: PASSED with fixes (2026-12-15)

Checked by the reviewer with **differential runs**: the same inputs through the TypeScript
(`npx tsx`, the real zod schemas) and through Kotlin, outputs compared:
- AI receipt validation: 61 responses (valid, EUR/USD, broken in 50 ways): accept/reject, parsed
  data and issue paths now identical.
- Wallet: 16 notifications (Hungarian and English UI, refunds, symbols), 12 amounts, 7
  descriptors, 10 queue lines: identical.
- Backup: 25 files (valid, old, damaged): accept/reject identical.
- Sync: every fixture encoded by Kotlin is accepted by the Worker's zod schemas.
- Prompt (5,209 bytes) and response schema: byte-identical. XLSX: every zip part byte-identical.
All checks pass: 263 Kotlin tests, TypeScript 586.

Fixed by the reviewer (regression tests in `core/src/test/.../ReviewPhase3Test.kt` and
`SyncProtocolTest.neverSendsNullCurrency`):
- **Sync would have stopped.** `ReceiptDoc.currency` was `String? = null` and went out as
  `"currency": null`; the Worker's schema allows it missing but not null, and one bad doc fails
  the whole push. Now `currency: String = "HUF"` (missing means HUF, D117).
- **Wallet payments with a thin space (U+2009) were ignored.** Java `\s` is ASCII-only, JS `\s`
  is Unicode. New `core/text/JsText.kt` (`JS_SPACE_CHARS`, `JS_SPACE`, `JS_SPACES`), used in
  Wallet, `cleanApiKey` (a pasted key kept its NBSP), Balance and Themes.
- **`readyWalletLines` used regexes instead of parsing JSON**; it now parses like `JSON.parse` +
  `Number(...)`, so odd or cut-off queue lines behave as in the old app.
- **`validateReceipt` accepted `1e400`** (Infinity) and, for EUR, would have stored Long.MAX
  cents. Item and note issues now carry their path (`items.0.nameEn`, `notes.1`).
- **`parseBackup` accepted damaged backups** (unknown kind/unit/type, bad date, empty id,
  version 0, numbers or booleans written as text). New `receiptDocProblem`, `balanceDocProblem`
  and `strictTypeProblem` in `SyncProtocol.kt`.
- **`localMoment` threw on an out-of-range time**, which would crash Home; it now rolls over like
  JS `new Date(...)`.
- **Insights label ties** now sort with `java.text.Collator` (`LOCALE_ORDER`), as `localeCompare`
  did, not raw UTF-16 order.

Found in the **old app**, kept the same on purpose (owner to decide, not a porting bug):
- The XLSX export has no currency column: a EUR/USD expense shows its cents in the money
  column (12.50 EUR as 1250).

For later phases:
- Phase 5 and 9: every doc that comes from outside (backup file, sync pull) must pass
  `strictTypeProblem` on the raw JSON and `receiptDocProblem` / `balanceDocProblem` before it
  touches Room. Phase 9: also check `body.id == id` and `body.updatedAt == updatedAt`
  (zod's superRefine on the request).
- Phase 9: an unknown `kind` in a pulled doc throws in the sealed-class decoder: catch it per
  response and show the sync error, never crash.

## Phase 4 review: PASSED with fixes (2026-12-16)

Checked by the reviewer:
- All checks pass: `./gradlew :core:test :app:testDebugUnitTest :app:lintDebug assembleDebug
  assembleRelease ktlintCheck` (339 core tests), `npx tsc --noEmit`, `npx jest` (586/586).
- Differential run, same inputs through the TypeScript and the Kotlin: 12 statuses x 20 error
  bodies through `classifyChatError` and `classifyHttpError`, 17 chat, 8 Messages and 9 Gemini
  answer bodies, 10 fenced/unfenced answers through `extractJsonText`, the JSON and Anthropic
  schemas, all request bodies (3 chat flavours, Messages, Gemini with and without thinking),
  OpenRouter and Ollama model lists, 13 Ollama servers, provider routing and `PROVIDERS`. All
  matched after the fixes below, except one unreachable case: a non-string `refusal` (`true`)
  gives a detail of `true` in JS and none in Kotlin.
- Preview build installed and launched on the OnePlus; the current app untouched.

Fixed by the reviewer (regression tests in `ReviewPhase4Test.kt`):
- **Crash on a bad URL or key.** OkHttp throws `IllegalArgumentException` while building the
  request for a malformed URL (hand-typed Ollama server like `my pc:11434`) or a header value
  with a line break or non-ASCII character (a badly pasted key). `fetch` rejected there and the
  app showed a network error; the port crashed. And OkHttp's message quotes the header value, so
  `x-goog-api-key` / `x-api-key` would have leaked. `HttpTransport` now returns a network failure
  with a fixed text.
- **Keys printed by `toString()`.** `GeminiRequestOptions`, `JsonRequest`, `ReadOptions` and
  `ReaderConfig` are data classes holding the key; their `toString()` now shows `[key]`.
- **JS trim.** `JS_SPACE_CHARS` (Phase 3) was missing U+FEFF, which JS `\s` matches. Added, plus
  `String.jsTrim()`; the LLM code uses it (Kotlin's `trim()` keeps U+FEFF and drops U+001C..1F).
  The 58 other `trim()` calls from phases 2-3 are left for now: they only differ on those
  control characters and BOMs.
- OpenRouter price `true` counts as 1 like JS `Number(true)`.

## Phase 4 handed back (2026-12-16)

- **What was ported**
  - `src/lib/gemini.ts` -> `core/llm/Gemini.kt`: REST URL/header rules, typed errors and messages,
    HTTP error classification, key redaction, `testApiKey`, 90 s receipt timeout, one retry on
    429/5xx/timeout, Gemini 3 `thinkingLevel: "low"`, thought-part filtering, response parsing
    and zod-equivalent receipt validation.
  - `src/lib/llmProviders.ts` -> `core/llm/LlmProviders.kt`: all six providers and their model
    lists, `parseProvider`, `providerInfo`, `modelApi` routing, Ollama server normalization/cloud
    check and model-list parsing.
  - `src/lib/chatCompletions.ts` -> `core/llm/ChatCompletions.kt`: JSON schema conversion,
    provider-specific request bodies, three-step 400 fallback, retry rule, error classification,
    answer parsing, fenced JSON extraction, test-model call and shared HTTP JSON request.
  - `src/lib/anthropic.ts` -> `core/llm/Anthropic.kt`: Messages endpoint, schema conversion with
    `anyOf` nullables, three request bodies, headers, answer parsing and test-model call.
  - `src/lib/openrouter.ts` -> `core/llm/OpenRouter.kt`: endpoint/headers, receipt request,
    error classification, `GET /key`, image model list parsing/sorting and model fetch.
  - `src/lib/receiptReader.ts` -> `core/llm/ReceiptReader.kt`: provider routing for reading and
    testing, plus the `ReceiptReader` interface with `HttpReceiptReader` implementation.
  - `core/llm/Http.kt`: OkHttp transport with per-request call timeout and cancellable async
    execution; `core/llm/JsonSupport.kt`: strict JSON parsing helpers (kotlinx's
    `parseToJsonElement` accepts unquoted strings such as HTML, so `parseJsonOrNull` rejects
    non-standard JSON primitives like `JSON.parse`).
  - Moved the Phase 3 placeholders into `core/llm/Gemini.kt`: `ExtractedReceipt`, `GeminiError`,
    `GeminiErrorKind`, `GeminiResult`, and `DEFAULT_GEMINI_MODEL` (removed the local copy in
    `misc/Settings.kt` and updated `ScanQueue` and its tests).
  - Fixtures `gemini/valid_scanned.json` and `gemini/valid_total_only.json` are used from the
    existing test resources (already committed in Phase 3).
- **Tests**
  - Kotlin: 334 passing tests total, 71 new Phase 4 test methods in `core/src/test/.../llm/`.
    They cover all 83 TypeScript tests in the four source files (some TypeScript `it.each` tables
    and two-scenario tests are grouped into one Kotlin test method while keeping every assertion;
    HTTP tests use OkHttp `MockWebServer` with a recording/rewriting interceptor, including
    timeout, network-failure, retry, fallback, header and URL checks).
  - TypeScript: 83/83 in `gemini.test.ts`, `geminiReceipt.test.ts`, `openrouter.test.ts`,
    `llmProviders.test.ts`; full suite 586/586.
- **Commands run and result**
  - `cd kotlin-app && ./gradlew :core:test :app:testDebugUnitTest :app:lintDebug assembleDebug ktlintCheck`:
    `BUILD SUCCESSFUL` (334 core tests).
  - `npx tsc --noEmit`: passes.
  - `npx jest --runInBand`: `44 passed`, `586 passed`.
- **Known gaps, guesses, differences**
  - Added `com.squareup.okhttp3:okhttp` 5.5.1, `com.squareup.okhttp3:mockwebserver` 5.5.1 and
    `org.jetbrains.kotlinx:kotlinx-coroutines-core` 1.11.0 (needed for suspend HTTP calls).
    `core` remains free of Android imports.
  - HTTP calls are `suspend` functions; the TS `FetchLike` mock injection is replaced by an
    injectable `HttpTransport` wrapping OkHttp (tests use MockWebServer via an interceptor that
    records the original URL/headers/body and redirects to the local server).
  - `parseJsonOrNull` enforces strict JSON so a 200 HTML/non-JSON response is `bad_response`.
  - `toJsonSchema` / `toAnthropicSchema` preserve JSON property insertion order in the same way
    as the JS object construction; compared as parsed JSON trees in tests.
  - `LlmProviders.kt` uses typed enums (`AiProvider`, `ModelApi`) instead of TS string unions;
    wire names and all visible labels/notes are copied verbatim. `ProviderInfo.keyUrl` is a
    `String` (still matching `^https://`).
  - `GeminiErrorKind` keeps the existing `IMAGE` value from Phase 3 alongside the TS kinds.
  - `ReceiptReader` is an interface (`read`, `testKey`) over the ported top-level functions; the
    top-level `readReceipt`/`testReader` remain for parity with `receiptReader.ts`.
- **Reviewer checks on the phone**
  - None needed yet. Phase 4 is pure `core` code (no UI or Android dependency).

## Phase 3 handed back (2026-12-15)

- **What was ported**
  - Receipt contract: `receiptSchema` -> `receipt/ReceiptSchema.kt` (zod-equivalent validation,
    coercion, cents, abs adjustments, HUF whole-forint checks), `receiptPrompt` ->
    `receipt/ReceiptPrompt.kt` (prompt and response schema), `reviewDraft` ->
    `receipt/ReviewDraft.kt` (extract/stored drafts, modes, simple form, validation).
  - Maths and lists: `insights` -> `totals/Insights.kt`, `priceHistory` ->
    `items/PriceHistory.kt`, `search` -> `items/Search.kt`, `balance` -> `balance/Balance.kt`,
    `transfers` -> `balance/Transfers.kt`.
  - Wallet: `wallet` -> `wallet/Wallet.kt` (notification parsing, store names, matches,
    3-minute readiness).
  - Misc: `retention`, `scanQueue`, `notifications`, `settings`, `nativeError`, `themes`,
    `photoGallery` -> `misc/`.
  - Sync and export: `syncProtocol` -> `sync/SyncProtocol.kt`, `photoSync` ->
    `sync/PhotoSync.kt`, `backup` parse and merge decision -> `backup/Backup.kt`, `xlsx` and
    `exportWorkbook` -> `export/`.
  - `GeminiTypes.kt` is a small placeholder for `ExtractedReceipt` / `GeminiError` until the LLM
    clients in Phase 4; `DEFAULT_GEMINI_MODEL` is local in `misc/Settings.kt` for the same reason.
  - `ReceiptData` gained the optional card, payment, note, category, transfer, pass and
    raw-Gemini fields used by these modules.
- **Tests**
  - Kotlin: 254 passing tests, 163 new in this phase (including the reviewer's 6 Phase 2 cases).
  - TypeScript Phase 3 set: 234 assertions. Pure `core` behaviour is ported for every module.
  - Deferred because they need the Room/app layers: wallet database 17 assertions, backup
    database merge 8, photo-sync repository/Worker/migration/two-phone 11, non-shop database 4.
    `sync.test.ts` and `syncApi.test.ts` belong to Phases 5 and 9.
  - The three sync fixtures round-trip through Kotlin serialization; the old receipt fixture is
    compared after dropping null fields because `encodeDefaults = true` writes the optional
    fields as JSON null.
- **Commands run and result**
  - `cd kotlin-app && ./gradlew :core:test :app:testDebugUnitTest :app:lintDebug assembleDebug ktlintCheck`:
    `BUILD SUCCESSFUL`.
  - `npx tsc --noEmit`: passes.
  - `npx jest --runInBand`: `44 passed`, `586 passed`.
- **Known gaps, guesses, differences**
  - Added `kotlinx-serialization-json` 1.13.0 and the Kotlin serialization plugin. Sync uses
    `ignoreUnknownKeys`, `explicitNulls`, `encodeDefaults` and a custom quantity serializer so
    whole quantities serialize as integers, not `1.0`.
  - Sync document enums stay `String` in the models, so unknown kinds/units survive; the Worker
    remains the validator. `ReceiptSchema` uses typed Kotlin enums for the LLM contract.
  - Backup `parseBackup` and a pure `mergeOutcome` are ported; applying receipts to a database
    (`applyReceiptDoc` / `mergeBackup`) is Phase 5.
  - `WalletPayment.amount` is `Double` because a foreign notification can have decimals; stored
    expense totals stay `Long`, and matching compares the converted value.
  - `nativeError` approximates React Native's `cause.stackElements` with `Throwable.stackTrace`.
  - `themes` gradients and chart colours are Kotlin lists instead of TS tuples.
  - `retention` is an enum with `wire` / `label` / `months`; `settings` keeps the default Gemini
    model locally until Phase 4.
  - Label ties in Insights use Kotlin string order, not `localeCompare`.
- **Reviewer checks on the phone**
  - None needed yet. Phase 3 is still pure `core` code.

## Phase 2 handed back (2026-12-15)

- **What was ported**
  - `src/lib/money.ts` -> `core/money/Money.kt` (Currency enum, formatting, parsing, minor units).
  - `src/lib/format.ts` -> `core/format/DailyLogFormat.kt` (Daily Log, item tokens, ordering).
  - `src/lib/totals.ts` -> `core/totals/Totals.kt` (computed, points, receipt, day totals, sanity check).
  - `src/lib/dates.ts` -> `core/totals/Dates.kt` (`java.time`, display dates, times, pass end).
  - `src/lib/ranges.ts` -> `core/totals/Ranges.kt`, `src/lib/calendar.ts` -> `core/totals/Calendar.kt`.
  - `src/lib/homeDays.ts` -> `core/totals/HomeDays.kt`, `src/lib/monthView.ts` -> `core/totals/MonthView.kt`.
  - `src/lib/categories.ts` -> `core/items/Categories.kt`.
  - `src/lib/normalize.ts` -> `core/receipt/Normalize.kt`, with the Gemini data shapes in
    `core/receipt/ReceiptSchema.kt` and the plain model in `core/model/Receipt.kt`.
  - Golden expected strings in `core/src/test/resources/golden/golden1.txt` to `golden3.txt`,
    byte-for-byte equal to `__tests__/fixtures/golden.ts` (checked with a temporary Jest test).
- **Tests**
  - Kotlin: 85 passing tests (84 new Phase 2 tests plus the Phase 1 skeleton test).
  - TypeScript Phase 2 files: 141 assertions. Ported all of them except the 4 assertions in
    `currency.test.ts` that need `validateReceipt` / `validateDraft`; those belong to Phase 3.
  - Also ported the pure `checkStoreAlias` (2 tests) and `checkCategoryName` (2 tests) cases from
    `lists.test.ts`, which cover `normalize.ts` and `categories.ts`.
  - Money loops cover the same 58 assertion cases (format, round trip, 26 valid parses, 12 rejects).
- **Commands run and result**
  - `cd kotlin-app && ./gradlew :core:test :app:testDebugUnitTest :app:lintDebug assembleDebug ktlintCheck`:
    `BUILD SUCCESSFUL`.
  - `./gradlew ktlintCheck`: passes after `ktlintFormat`.
  - `npx tsc --noEmit`: passes.
  - `npx jest --runInBand`: `44 passed`, `586 passed`.
- **Known gaps, guesses, differences**
  - Money is `Long` only, as required. The TypeScript case `formatAmount(581.006)` is not
    applicable because Kotlin never holds non-integer money; it is tested as `581`.
  - Dates use `java.time.LocalDate` instead of JS `Date`. `isoFromDate` takes a `LocalDate`, and the
    caller supplies the local date. `passEndFor` was also ported and got 4 extra assertions.
  - `normalizeReceipt` is fed an already-validated `GeminiReceipt` in the test. Reading raw Gemini
    JSON, coercion and rejection is Phase 3 (`receiptSchema`).
  - `groupDays` is not generic in Kotlin because `ReceiptData` is final. `HomeDay` holds
    `ReceiptData`; the TS extra-fields generic has no Kotlin equivalent yet.
  - The kg quantity uses `String.format(Locale.ROOT, "%.3f", ...)`, matching `toFixed(3)` for the
    tested values. Thousands grouping is hand-written, not locale-based.
  - `formatRange` keeps the en dash U+2013 and the Daily Log keeps U+00D7 and U+2212.
  - The SPEC §6 fixture check reads `docs/SPEC.md` through the `repoRoot` system property set by
    `core/build.gradle.kts`.
- **Reviewer checks on the phone**
  - None needed yet. Phase 2 is pure `core` code and has no UI.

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

## Test mapping (Phase 4)

| TypeScript test | Kotlin test |
|---|---|
| `__tests__/gemini.test.ts` | `core/src/test/.../llm/GeminiTest.kt` |
| `__tests__/geminiReceipt.test.ts` | `core/src/test/.../llm/GeminiReceiptTest.kt` |
| `__tests__/openrouter.test.ts` | `core/src/test/.../llm/OpenRouterTest.kt` |
| `__tests__/llmProviders.test.ts` | `core/src/test/.../llm/LlmProvidersTest.kt` |

Shared MockWebServer/recording transport helpers live in
`core/src/test/.../llm/LlmTestSupport.kt`.

## Open questions

1. Confirm the AGP/Kotlin/Gradle trio and `targetSdk = 37` (minor 0) against the phones. The
   compile side needs 37.2 only because of the Compose artifacts.
2. Confirm the provisional Room/KSP/DataStore/Navigation versions before Phase 5, when they are
   first resolved.
3. Decide whether the final UI wants the Android 12 system splash to use `core-splashscreen` for a
   closer match to the Expo splash. Phase 1 keeps it dependency-free.
4. The fixture files are hand-written from the schemas. They can be regenerated from the
   TypeScript tests later if the wire format changes.
