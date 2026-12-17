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

## Phase 5 review: PASSED with fixes (2026-12-16)

Checked by the reviewer:
- All checks pass: `./gradlew :core:test :app:testDebugUnitTest :app:lintDebug assembleDebug
  assembleRelease ktlintCheck` (339 core + 109 app tests), `npx tsc --noEmit`, `npx jest` (586/586).
- Room entities match `src/db/schema.ts` column for column (names, nullability, `currency`
  default, indices, cascades). No destructive-migration fallback. All 11 kv keys and the
  `<provider>_model` keys match the old app's `getItemSync` keys.
- Every DB test of `repository`, `lists`, `balanceDb`, `wallet`, `backup`, `sync`, `photoSync` and
  `nonShop` has a Kotlin counterpart (the pure ones were ported in Phases 2-3). `listItems`,
  `listByDateRange`, `listRecent` and `listStores` build the same SQL as the drizzle queries
  (filters, order, NULL time handling, search after the query).
- **Import on the OnePlus (preview build).** The owner's Nov 28 phone database
  (`~/snapspend-phone-backup-2026-11-28`), upgraded with the old app's own migrations 0004-0010,
  plus a Wallet no-receipt expense, a transfer, a pass, an EUR and a deleted USD expense, kg
  quantities, Hungarian text, balance entries, sync state, photo uploads and 600 bulk expenses
  (607 receipts, 4805 items) was put at `files/SQLite/snapspend.db`. After launch every row of all
  8 tables equals the source (pulled the Room file and compared with sqlite3); the only changes are
  the photo paths moved to the preview package's folder (expected: different package) and the 8
  non-shop categories added once by the startup step, as the old app did. Money columns stay
  INTEGER, quantities REAL. The developer screen showed 606 live expenses and all counts; the
  one-time notice appeared once; Load / Clear sample data added 6 and removed exactly those. The
  raw Nov 28 schema (before migrations 0004-0010) also imports. A kv file carried app colour,
  provider, model, retention, hide balance and sync account; unknown keys and a stray API key were
  not copied. A corrupt database shows "Could not move your expenses. Nothing was changed.", writes
  no marker, keeps the file, and Send details opens the share sheet with the reason.
- Not checked: a copy of the owner's **current** database. The real app is a release build, so
  `run-as` can't read it; `adb backup` needs a tap on the phone. Do it with the owner at Phase 10.

Fixed by the reviewer:
- **Photo paths rewritten for the same app.** The importer compared stored paths with
  `filesDir.canonicalPath`. expo stored `file:///data/user/0/<pkg>/files/...`; where
  `/data/user/0` links to `/data/data` the canonical path differs, so every photo path of the real
  app would have been rewritten. Paths under the absolute or the canonical files dir are now kept
  (`ReviewPhase5Test`).
- Import failures now carry the exception message (`SQLiteDatabaseCorruptException: file is not a
  database ...`), not only its class name, so "Send details" says what went wrong.
- Developer screen says "Sample expenses ... real expenses" (expense, not receipt, for saved
  spending).

## Phase 6 review: PASSED with fixes (2026-12-16)

Checked by the reviewer:
- All checks pass: `./gradlew :core:test :app:testDebugUnitTest :app:lintDebug assembleDebug
  assembleRelease ktlintCheck` (456 tests; lint 0 errors, 25 warnings, the same launcher-icon and
  style ones as before), `npx tsc --noEmit`, `npx jest` (586/586).
- **Numbers on the OnePlus (preview build)** with the Phase 5 test database imported: Home month
  total, Today, "52 expenses on 23 days, also 12.99 EUR", Transfers, every day total and "% of
  month" equal a TypeScript run of the old Home code on the same database. The Daily Log text for
  "This week" and "This month" (EUR and GRAND TOTAL lines) is byte-identical to the TS
  `formatDailyLog`.
- **Looks, measured against the real old app** on the same phone with uiautomator bounds, dark and
  light: header, month row, stat cards, summary line, the Days sheet, Transfers row, day rows (203 px
  apart in both), Daily Log chips, range card, switch row and log box are now within 1-3 px. The
  only difference left is text about 2-3% narrower: the Inter files are byte-identical, but
  Compose draws glyphs at sub-pixel positions while React Native's TextView rounds each one.
- Not on Home yet, as planned: the bell badge (needs Wallet notices) and the sync dot (sync phase).

Fixed by the reviewer:
- **Icons were different.** The port used Compose's filled Material icons and a paper plane for
  transfers. The old app drew outlined Material Symbols through expo-symbols. The same font
  (`MaterialSymbols_400Regular.ttf`) and its name table (`symbols.json`, now
  `assets/material_symbols.json`) are bundled, and a `MaterialSymbol(name)` composable draws them,
  so every icon is the old one, `send_money` included. `material-icons-extended` is removed
  (`ReviewPhase6Test` checks every name used is in the table).
- **Text boxes were shorter than React Native's**, so everything below drifted (day rows ~20%
  taller, cards' text 8 px low, the Days sheet 11 px high). Compose trims line height above the
  first line and below the last; React Native keeps the full line box with the glyphs centred,
  and keeps font padding when no line height is set. `SnapText` and the stat value now do the same.
- Day rows: the minimum height was inside the padding (RN `minHeight` includes it), and Compose's
  `border` takes no layout space where RN's does. Both fixed.
- The open day body: its divider now spans the card and it fades in (180 ms), as before.
- "+" button was 13 dp too high: RN `marginTop: -26` on a centred item moves it up by half.
- Switches: React Native's `Switch` is Android's compact switch (34 x 14 dp track, 20 dp thumb);
  Material 3's is larger. `NativeSwitch` draws the compact one (Daily Log and Settings rows).
- The balance eye button had 4 dp padding that made the card's top row taller. It now has a 12 dp
  touch area that takes no layout space, like `hitSlop={12}`.
- "Today" was fixed when the screen was created and used Europe/Budapest. It is read again on every
  resume, in the phone's zone like the old `new Date()`, so a new day appears without restarting.
- Daily Log "Copied" now resets when the range changes, as in the old screen.

## Phase 7 review: PASSED with fixes (2026-12-16)

Checked by the reviewer:
- All checks pass: `./gradlew :core:test :app:testDebugUnitTest :app:lintDebug assembleDebug
  assembleRelease ktlintCheck` (468 tests; lint 0 errors), `npx tsc --noEmit`, `npx jest` (586/586).
- Code read against the TypeScript: `receiptImages.ts` (EXIF matrices are the standard ones, the
  long edge still ends at 1600 px, JPEG 70), `saveReceipt.ts`, `useScanQueue.ts`,
  `useLlmSettings.ts` (`resolveApiKey` the same), the Review save flow and Wallet matching.
- **End to end on the OnePlus without a real key.** A fake OpenAI-compatible server on the PC
  (reached through `adb reverse`) stood in for Ollama; the preview build used only for this test
  allowed plain HTTP to 127.0.0.1 (not committed). Checked: gallery import, queue card, Review,
  Save, the jump to the saved day with the highlight, the failed card ("The model had a server
  problem. Try again shortly."), Retry, the duplicate warning, "Read again?" and "Discard
  receipt?" after an edit, Discard deleting the temp files, Wallet attach ("Attach to the Google
  Wallet payment?", payment time 18:05 kept, one row, photo under the payment's id), the detail
  screen, the full-screen viewer.
- A photo stored sideways with EXIF orientation 6 came out upright, 800 x 1600, without the tag.
- The saved receipt, items and adjustments equal the old TypeScript `readReceipt` ->
  `normalizeReceipt` -> `draftFromExtracted` -> `validateDraft` on the same answer and the same
  categories and aliases, field for field; the stored raw answer is byte-identical.
- Same as the old app, so left alone: "Retry with Gemini" whatever the provider, and Back from
  Review not asking (only Retry and Discard ask).
- Not checked: the ML Kit scanner with a real camera page, a real AI provider, a rotated photo from
  the camera itself, and attaching from a Wallet expense's own screen.

Fixed by the reviewer:
- **INTERNET was not declared.** It reached the app only through a library's manifest. Declared
  in the app's own manifest (`ReviewPhase7Test`).
- **Button labels were cut off** ("RETRY WITH GE..."). The old Button shrinks its label to fit
  (`adjustsFontSizeToFit`); `SnapText(autoShrink = true)` uses Compose's `TextAutoSize`, and every
  kit button has it.
- **A zoomed photo covered Close** in the full-screen viewer. The bar is above the page again
  (old `zIndex: 1`), and double-tap zoom animates over 300 ms like `withTiming`.
- Left for later: lint now has 46 warnings (was 25), mostly `ExifInterface` (androidx is
  recommended over the platform class) and KTX style hints. None is an error.

## Phase 8 review: PASSED with fixes (2026-12-16)

Checked by the reviewer:
- All checks pass: `./gradlew :core:test :app:testDebugUnitTest :app:lintDebug assembleDebug
  assembleRelease ktlintCheck` (475 tests; lint 0 errors, 55 warnings), `npx tsc --noEmit`,
  `npx jest` (586/586).
- The old native modules were already Kotlin. `WalletQueue`, `WalletNotificationService`,
  `DailyTotalScheduler` and `DailyTotalReceiver` are the same code (formatting only); the
  notifier's SQL is unchanged and only opens Room's file instead of `files/SQLite/snapspend.db`.
  Alarm action, SharedPreferences name, channel and queue file are unchanged.
- **Insights numbers on the OnePlus** (Phase 5 test database): Dec 2026 total 1,126,187.00 Ft, 34
  expenses, the 12 monthly totals, by store, by category, by card and the ten most bought items
  (count, average, unit, total) equal the old TypeScript `insights.ts` on the same database.
- Insights compared with the real old app on the same phone: total card, 12-month chart and the
  Spending mix card now line up (the card below the chart lands on the same pixel).
- Not checked: a real Google Wallet payment (granting notification access is the owner's step),
  the 23:30 notification, Merge / Keep both with real duplicates, From Cloud with a signed-in
  server, and the Items, Balance and Transfers screens against the old app side by side.

Fixed by the reviewer:
- **Notification access would have been lost on the switch.** Android keeps the grant per
  component name; the listener had moved from `com.snapspend.walletlistener.WalletNotificationService`
  to `com.snapspend.app.wallet...`, and the Wallet settings screen checks by package, so it would
  still have said "granted" while nothing was captured. The listener and `DailyTotalReceiver`
  (which the old app's alarms name) keep their old class names (`ReviewPhase8Test`).
- Insights total card: the old `marginTop: 2` on the amount and the line under it.
- Bar charts: gifted-charts `height` is the plot area (labels below it), rules dashed (4 / 8),
  room above the top label; the bars were 22 dp short. Line chart rules dashed too.
- Spending mix donut: gifted `radius={78} innerRadius={52}`; the ring was 91 / 65.

## Phase 9 review: PASSED with fixes (2026-12-16)

Checked by the reviewer:
- All checks pass: `./gradlew :core:test :app:testDebugUnitTest :app:lintDebug assembleDebug
  assembleRelease ktlintCheck` (495 tests; lint 0 errors, 62 warnings), `npx tsc --noEmit`,
  `npx jest` (586/586).
- `SyncApi`, `SyncService` and `PhotoRetention` follow `syncApi.ts`, `syncService.ts` and
  `photoRetention.ts` step by step (same keys, messages, 4 s / 30 s / 2 min timings, photos before
  and after the data, 401 signs the phone out). The 15 min WorkManager job is in CONVERT.md.
- **Backup, both directions** (Phase 5 test database on the OnePlus): the JSON backup made on the
  phone parses with the old `parseBackup` to the same backup as the old `buildBackup` of the same
  database. The only differences: photo paths name the preview package, and the 8 non-shop
  categories the old app also adds at start (`lists.ts`). An old-app backup goes through the new
  `parseBackup` + `encodeBackup` unchanged.
- **Excel export**: every zip entry of the phone's .xlsx equals the old `buildXlsx` output for the
  same data (only the zip packing differs).
- **Photo retention** on the phone: with two photo expenses dated October, "1 month" warned
  "2 receipts dated before 16/11/2026", deleted only those files, cleared their paths, left
  `updatedAt` alone and kept the December expense's two pages.
- Settings, Categories, Store names, LLM API, Receipt photos, Backup & export and Daily total
  compared with the real old app on the same phone (dark), and the new ones in light mode.
- Not checked: Google sign-in, real two-phone sync, devices and photo transfer (the preview
  can't use the OAuth client; check at the switch), LLM keys with real keys, Excel/backup saved
  through the share sheet to Drive, Android 13 notification permission on the S23.

Fixed by the reviewer (shared components, so earlier phases' screens change too):
- **Stack screen header.** Every old stack screen used the native header: a 56 dp toolbar, the
  "Navigate up" button at the edge and the title at 72 dp in Inter Medium 20 sp. `TopBar` with a
  back arrow drew a 24 sp bold title instead (since Phase 7). Now pixel-identical.
- **Text fields never showed focus**: `FormField` tracked focus on an interaction source the text
  field never got, so the blue border and ring never appeared. The ring also took 2 dp of padding
  (old `margin: -2`), moving every field and everything under it.
- **Disabled and pressed buttons**: the fade was applied after the fill, so a disabled button kept
  its full colour (Categories ADD looked active). It now goes first, one draw at a time like RN
  (`rnOpacity`), so the label colour matches too. `IconButton` now fades to 0.3 when pressed or
  disabled (Categories first "up").
- `NativeSwitch` measures 47 x 27 dp like the platform switch (was 48 x 48, rows 8 dp taller);
  settings rows have the old 56 dp minimum; Categories rows 56 dp with hairlines above and below;
  Settings home: the 4 dp above SMART FEATURES and the 2 dp under each tile icon.

## Phase 10 review: code PASSED with fixes, switch NOT done (2026-12-17)

DeepSeek did step 3 and part of step 1, then its run ended before it wrote a hand-back, so this
section covers both. Nothing was installed over the real app and no React Native code was deleted.

Done by DeepSeek, checked by the reviewer:
- `zod` 4.6.7 in `server/package.json` and its lock file (same version as the root). Server
  typecheck passes and the Worker bundles (`wrangler deploy --dry-run`, nothing deployed).
- Home stat cards: large amounts were cut off ("1,777,253.00 F"). They use `SnapText` auto-shrink now.
- Full-width buttons that were as narrow as their label: Add expense photo button, "+ Add item",
  "+ Add discount / charge", the three Wallet payment buttons, Cancel and Delete receipt.
- "Saved ..." on the edit screen follows the old `toLocaleString()` ("12/16/2026, 11:30:45 PM").

Fixed by the reviewer:
- **Button heights.** The old screens override the 48 dp button height in places and Kotlin ignored
  it. `SnapButton` has a `height` parameter now: 44 dp (Edit expense, Save changes, Add money, Set
  balance), 46 dp (Add expense Save), 52 dp (Review Save, balance entry Save).

Checks: `./gradlew :core:test :app:testDebugUnitTest :app:lintDebug assembleDebug assembleRelease
ktlintCheck`, `npx tsc --noEmit`, `npx jest` (586/586), server typecheck: all pass. On the OnePlus
(preview, dark): Home cards, Wallet payment detail and the edit screen. The edit screen's text
positions equal the old app's within 1 px. The 46 and 52 dp buttons, Add money / Set balance and
light mode were not looked at on the phone after this change.

Parity on the owner's real data (2026-12-17, JSON backup with 57 expenses, deleted ones included):
the old TypeScript and the Kotlin code ran on the same backup, each through its own database layer,
and 467 result lines were compared.
- Identical: Daily Log text (whole period, every week since 31 August, every day), Home days and
  month totals, main balance, transfers, Insights per store, category, card and month, Items in every sort
  order, searches, price history, store and category lists, payments waiting for a receipt.
- The Kotlin JSON backup is byte-identical to the phone's, and every entry in the Kotlin .xlsx equals
  the phone's own Excel export.
- Legacy import: an old-format database (the old migrations, filled from the backup) imported with
  all row counts right and the same results. Photo paths are rewritten to the app's folder.
- One difference: two products that tie in "Most bought" (places 71 and 72, the screen shows 10)
  swap places. The desktop JVM's `Collator` ignores spaces; not checked on Android.
- Not covered: the phone's real database file, settings, photo files. The data has no EUR expenses.

Google sign-in in the preview (2026-12-17): it failed on the S23 with "[28444] Developer console is not
set up correctly", because only `com.snapspend.app` had an Android OAuth client. Added the client
"Snap Spend Android (preview)" for `com.snapspend.app.preview` (same key SHA-1) in project
`snapspend-516122`. A signed-in preview syncs the owner's real data: never sign in on a preview that
holds test data (the OnePlus one does). Remove this client after the switch.

Sync checked on the S23 preview (2026-12-17), server to Kotlin app: after Google sign-in all 57 expenses
(deleted ones included), items, balance, categories and store names equal the owner's JSON backup;
only the local photo paths differ. 30 of 32 photo pages downloaded and all decode. The two missing
(Tesco 25/11, Aldi 27/11) were never on the server. Kotlin app to server is not checked yet.

Still open before the switch:
- `adb backup` gives an empty file on Android 12 for this app, so the phone's own database file can't
  be pulled. The legacy import runs on it for the first time at the switch. The owner's JSON backup
  (2026-12-17) is on the PC.
- Google sign-in, two-phone sync, photo transfer, real AI keys and real receipts (after the switch).
- Steps 2, 4 and 5 (install over, delete the React Native app, S23): each needs the owner's yes.

## Phase 9 handed back (2026-12-16)

- What was ported (TS -> Kotlin):
  - `src/lib/syncApi.ts` -> `core/.../sync/SyncApi.kt`, `SyncHttp.kt` (HTTP client,
    strict response validation, `requestProblem` id/updatedAt checks, devices/revoke/logout,
    photo upload/download, `formatLastSynced`). Tests in `SyncApiTest.kt`.
  - `src/sync/syncService.ts` -> `app/.../sync/SyncService.kt` (Credential Manager Google sign-in,
    token/account in SecretStore/DataStore, 4 s change debounce, 30 s foreground timer, photo sync
    with 2 min not-on-server retry, devices/revoke/sign-out) and `SyncWorker.kt` (15 min WorkManager
    periodic job, scheduled after startup). Removed Phase 8's `ServerPhotoFetch.kt`; `PhotoCache`
    now calls `SyncService.fetchServerPhoto`. `HomeHero` sync dot/accessibility and Home
    pull-to-refresh wired to the same service.
  - `src/hooks/useLlmSettings.ts` + `src/lib/llmProviders.ts` fetch -> `data/LlmSettings.kt`
    extensions (`ProviderScreenState`, masked key) and `core/.../llm/LlmProviders.kt`
    (`fetchOllamaModels`); `app/settings/llm.tsx` -> `ui/screens/settings/LlmSettingsScreen.kt`
    (provider, model, key masked + replace/remove, Ollama server, OpenRouter/Ollama live models,
    test key, encrypted key never shown in full).
  - `app/(tabs)/settings.tsx` -> `SettingsHomeScreen.kt` (version pill, theme segmented, live
    LLM/Sync/Wallet/Daily-total tiles, Categories/Stores/Photos/Backup, developer row in debug and
    preview builds).
  - `app/settings/{categories,stores,photos,backup,sync,dailyTotal}.tsx` ->
    `ui/screens/settings/{Categories,Stores,PhotosSettings,BackupSettings,SyncSettings,DailyTotalSettings}Screen.kt`.
    DB work in these screens runs on `Dispatchers.IO` (list stores and category usage are async;
    mutations are off the main thread).
  - `src/components/Dropdown.tsx` -> `ui/components/Dropdown.kt`; `src/hooks/useNow.ts` ->
    `ui/components/UseNow.kt`; `src/media/exportFiles.ts` -> `media/ExportFiles.kt` (XLSX share,
    JSON backup share, JSON import via system picker + merge + sync); `src/media/photoRetention.ts`
    -> `media/PhotoRetention.kt`; `src/components/HomeHero.tsx` sync pill -> `HomeHero.kt`/`HomeScreen.kt`.
  - Daily total app helpers -> `dailytotal/DailyTotalApp.kt`; Wallet access helpers ->
    `wallet/WalletAccess.kt`; Developer screen -> themed `DevDataScreen.kt` with back bar.
  - `core/.../backup/Backup.kt` gained `encodeBackup`; FileProvider + `res/xml/file_paths.xml` and
    `<queries>` ACTION_SEND for the export share sheet; `buildConfig` enabled for version/DEBUG.
  - Startup retention in `MainActivity`; WorkManager schedule in `MainActivity` after legacy
    import. `SettingsGroup` gained `footerContent` for the LLM key link footer.

- Tests: 14 new in Phase 9 (10 `SyncApiTest`, 1 `fetchOllamaModels`, 1 `encodeBackup`,
  2 `Phase9DataTest` for LLM settings and photo retention). Total Kotlin tests 489
  (358 core + 131 app), 1 existing skipped (`SecretStoreTest.encryptedStore...` under Robolectric
  without AndroidKeyStore). Old TS suite unchanged: 586/586 passing.

- Commands run and result:
  - `./gradlew :core:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
    :app:assembleRelease :app:ktlintCheck :core:ktlintCheck`
    `BUILD SUCCESSFUL in 3m 48s` / `133 actionable tasks: 28 executed, 105 up-to-date`
  - `./gradlew :app:installPreview` -> `Installed on 1 device.` / `BUILD SUCCESSFUL in 27s`
  - `npx tsc --noEmit` (clean) and `npx jest --silent` -> `44 suites passed, 586 tests passed`
  - `adb logcat -b crash` after the final smoke run: empty (earlier Stores main-thread DB crash
    was found on the phone and fixed).

- Known gaps, guesses, differences from TS:
  - D52 dev `.env` Gemini key fallback is still not carried over; keys come only from the
    encrypted Settings store (`ApiKeySource.ENV` labels remain but are unreachable). No native
    `.env` pipeline was added.
  - Settings version pill shows native `v2.0.0` (`versionName` 2.0.0) instead of the old app.json
    `1.0.0`.
  - `SyncService` uses Credential Manager `GetGoogleIdOption` + `clearCredentialState`; email
    falls back to `uniqueId` if Google returns no email (old app used user.email).
  - Share availability is checked through `resolveActivity`; Android 11+ package visibility is
    satisfied by the new ACTION_SEND `<queries>` entry.
  - WorkManager periodic job is 15 min (Android minimum) plus the same on-demand/foreground sync
    triggers as TS; scheduled on app startup rather than in `Application.onCreate` so Robolectric
    tests do not hit uninitialised WorkManager.
  - Developer tools are shown in debug and preview builds, hidden in release (preview's
    `BuildConfig.DEBUG` is false with the custom build type, so the condition includes preview).
  - `SettingsTextField` uses the same deprecated Compose `BasicTextField`/`PasswordVisualTransformation`
    APIs as the existing `Form.kt`; compile warning only.

- Phone checks done on OnePlus 7 (preview build `com.snapspend.app.preview`):
  - Cold start ~981 ms; legacy preview data kept (52 expenses). Settings hub showed
    LLM OpenRouter/no key, Sync off, Wallet off, Daily total 23:30, 21 categories, 3 store names,
    photos 68 KB; WorkManager job visible in jobscheduler.
  - Opened Categories (live item counts now correct after async fix), Store names (aliases and
    suggestions), Receipt photos, Daily total, Sync (signed-out), Backup & export, Google Wallet,
    LLM settings (OpenRouter live model list/search loaded), Developer tools. Excel export wrote
    cache `snapspend-2026-12-16.xlsx` (195,232 bytes) and opened the Android share sheet; Import
    backup opened the system document picker without crash.

- Reviewer must check on the phone:
  - Real Google sign-in, sync, devices/revoke, photo upload/download and two-phone sync with the
    release app (`com.snapspend.app`) and S23/old app; preview cannot use the OAuth client.
  - LLM key save/replace/remove/test with real keys, encrypted storage and masking; OpenRouter
    and Ollama cloud/local model lists and server save on blur.
  - Backup export old<->new both directions (JSON file actually saved/imported), Excel share to
    Sheets/Files, daily total toggle/time/test and Android 13 notification permission.
  - Photo retention warning/delete old photos; dark and light mode on every Settings sub-screen.

## Phase 8 handed back (2026-12-16)

- **What was ported**
  - Native modules moved into the app: `modules/wallet-listener` ->
    `app/wallet/WalletQueue.kt`, `WalletNotificationService.kt` (package
    `com.snapspend.app.wallet`, Expo wrapper removed); `modules/daily-total` ->
    `app/dailytotal/DailyTotalScheduler.kt`, `DailyTotalReceiver.kt`, `DailyTotalNotifier.kt`
    (package `com.snapspend.app.dailytotal`, Expo wrapper removed), with
    `res/raw/snapspend_ka_ching.wav` and `res/drawable/snapspend_ic_receipt.xml` copied. Manifest
    carries POST_NOTIFICATIONS/RECEIVE_BOOT_COMPLETED/exact-alarm permissions, the
    NotificationListenerService, the daily-total receiver, and the `snapspend://` deep link.
    `DailyTotalNotifier` now opens Room's `databases/snapspend-room.db` read-only, keeps the
    HUF-only rule, transfers excluded, pass reminder, balance text and pending Wallet text.
    SharedPreferences name `snapspend_daily_total` is unchanged.
  - `src/wallet/walletService.ts` -> `app/wallet/WalletImportManager.kt`: 3-minute
    `readyWalletLines` wait, 30 s check while foreground, immediate/resume import, queue drop,
    "Check for payments now" (`all`). `SnapSpendRoot` starts/stops it with the resumed lifecycle.
  - `src/wallet/walletReview.ts` -> `app/wallet/WalletReview.kt` (keep-both list in
    `wallet_keep_both`, `listWalletDuplicates`, sequential review alerts) and `NotificationCard`.
  - `src/notifications/shown.ts` -> `app/notifications/ShownNotifications.kt` (same
    `notifications_shown` list, newest 300 via core `rememberShown`).
  - `src/hooks/useNotifications.ts`, `NotificationCard.tsx`, `NotificationPopup.tsx`,
    `app/notifications.tsx` -> `notifications/NotificationsState.kt` (Room + keep-both flow),
    `ui/components/NotificationCard.kt`, `NotificationPopup.kt` (one popup, only on main tabs,
    Skip all, mark shown on open/scan), `ui/screens/notifications/NotificationsScreen.kt`.
  - `app/(tabs)/items.tsx` -> `ui/screens/items/ItemsScreen.kt` + `ItemsViewModel.kt` (search
    English/original, sort chips with directions, date-preset/custom/store/category filter sheet,
    stores/categories live, footer total/count, empty states); `app/item/[key].tsx` ->
    `ItemHistoryScreen.kt` (stats, line chart, purchases list); `CategoryBadge` now draws the
    Material Symbol category icon from core `categoryVisual`.
  - `app/(tabs)/insights.tsx` -> `ui/screens/insights/InsightsScreen.kt` +
    `InsightsViewModel.kt`: month switcher (arrows, swipe), gradient total card, 12-months bar
    chart and selectable day chart with average line, four stat tiles, interactive category
    donut, By store / By category / By card progress bars, Most bought top 10 linking to price
    history. Charts are Compose Canvas (`ui/components/Charts.kt`).
  - `app/balance/index.tsx`, `entry.tsx` -> `ui/screens/balance/BalanceScreens.kt` +
    `BalanceViewModel.kt`: hero card + `HeroBackdrop`, breakdown, Add money / Set balance,
    history with delete confirmation; entry form with forint parsing, date/time pickers and
    future-time guard.
  - `app/transfers.tsx` -> `ui/screens/transfers/TransfersScreen.kt`: month arrows, total/fees
    card, Add transfer, list linking to Expense detail.
  - `app/wallet-match/[id].tsx` -> `WalletMatchScreen.kt` (payment summary, 1 day/1 week/1 month
    ranges, candidates with local photo zoom, Match merge + open merged expense).
    `app/wallet-cloud/[id].tsx` -> `WalletCloudScreen.kt` + `media/PhotoCache.kt` +
    `sync/ServerPhotoFetch.kt` (gallery grouped by month, 3 tiles a row, photo cache in
    `cacheDir/server-photos`, server download capped at 3 parallel, dimmed paid tiles, Use this
    receipt / View photo, pull-to-refresh attempt). `app/settings/wallet.tsx` ->
    `WalletSettingsScreen.kt` (notification access, Check for payments now, App info, Counted
    twice review, Needs receipt list) linked from Settings.
  - `src/media/photoCache.ts`/`useExpensePhotos` -> `rememberExpensePhotos`; Expense detail now
    shows server-cached pages when available. `MainActivity` starts the daily total (schedules,
    asks POST_NOTIFICATIONS once on Android 13+ if enabled), handles `snapspend:///?day=` deep
    links (cold and singleTop), and `SnapSpendRoot` runs foreground Wallet import. Added `OkHttp`
    to the app module for the small photo GET (already in the version catalog/core).
- **Tests**
  - Kotlin: 473 total (346 core + 127 app, 1 skipped under Robolectric). Phase 8 added
    `app/.../Phase8DataTest.kt` (5 tests): DailyTotalNotifier reads Room with computed scanned
    total, manual, transfers excluded, EUR excluded, deleted excluded, passes ending, balance and
    `formatFt`; pending Wallet queue count; WalletImportManager imports a synthetic queued
    payment and drops the handled line; shown-notification ordering/cap; PhotoCache fetch once,
    cache hit and non-JPEG rejection. Core tests from Phase 3 already cover notifications,
    wallet parsing/matching/readiness, photo gallery, balance, transfers, insights, monthView
    and price history.
  - TypeScript: unchanged, 586/586; `npx tsc --noEmit` passes.
- **Commands run and result**
  - `cd kotlin-app && ./gradlew :core:test :app:testDebugUnitTest :app:lintDebug assembleDebug ktlintCheck`:
    `BUILD SUCCESSFUL` (346 core + 127 app tests, 1 skipped; lint 0 errors, 55 warnings).
  - `cd kotlin-app && ./gradlew assembleRelease`: `BUILD SUCCESSFUL`.
  - `cd kotlin-app && ./gradlew installPreview`: installed on the OnePlus (GM1900, Android 12);
    cold start `am start -W` 945 ms. Only the preview package was installed; the real app was
    untouched.
  - `npx tsc --noEmit`: passes. `npx jest --runInBand`: 44 suites, 586 tests passed.
- **Known gaps, guesses, differences**
  - `ServerPhotoFetch` is a small GET `/v1/photos/<key>` with the bearer token from `SecretStore`
    and the Worker URL, enough for From Cloud once signed in. Full sync API/login is Phase 9; in
    the preview app (not signed in) server-only photos show "Not on the server" and local photos
    show normally.
  - Daily total Settings UI (on/off, time, Send a test now, permission warning) is still Phase 9;
    defaults are enabled at 23:30 and the alarm is scheduled at app start. `DailyTotalScheduler`
    and its SharedPreferences are unchanged; the old alarm points at the old class, so the first
    app start reschedules the new receiver (the owner's schedule values survive).
  - `WalletSettingsScreen` is linked from the temporary Settings placeholder; other Settings
    sub-screens remain Phase 9.
  - NotificationListenerService access cannot be granted by automation; the manifest/service
    definition is in place and synthetic `wallet_queue.jsonl` lines were imported via
    WalletImportManager and shown on the phone. Duplicate notifications/`Keep both`/Merge review
    flows were not exercised on the phone with a duplicate fixture; logic is ported from
    `walletReview.ts` and DB merge/find were covered in Phase 5 tests.
  - Charts are custom Compose `Canvas` approximations of gifted-charts: data, formatting, axis
    ticks, colors, selections and labels follow the TS; pixel geometry may differ slightly.
  - `Dropdown.tsx` remains for Phase 9; not used by Phase 8 screens.
- **Reviewer checks on the phone**
  - Preview installed and checked: Insights (12 months bars, Month day bars with average line and
    tiles, donut, top items), Items list/sort/search/footer and price history line chart, Balance
    hero/history/Add money/delete, Transfers month/list, Settings -> Google Wallet screen, bell
    popup with a synthetic queued Wallet payment ("No receipt" clears it and bell badge), empty
    Notifications screen, Match a saved expense and From Cloud screens, and
    `snapspend:///?day=2026-12-16` opening Home on that day. Daily total nextAt was written to
    `shared_prefs/snapspend_daily_total.xml`.
  - Check on the phone: grant notification access in Google Wallet settings and confirm a real
    Wallet payment queues/waits 3 minutes, pops up once, Scan receipt attaches it, No receipt
    works; check the daily total notification at 23:30 / test its tap deep link; check duplicate
    Merge / Keep both cards with a fixture; check From Cloud with a signed-in server photo.
  - Check the real app is still installed and untouched (`com.snapspend.app`).

## Phase 7 handed back (2026-12-16)

- **What was ported**
  - `src/lib/images.ts` -> `core/misc/ImageSizing.kt` (`LONG_EDGE_PX = 1600`, `JPEG_QUALITY = 0.7`,
    `fitLongEdge`, `receiptPageName`), tested from `__tests__/images.test.ts`.
  - `src/media/receiptImages.ts` -> `app/media/ReceiptImages.kt`: `toFileUri`, `compressPage`
    (`BitmapFactory` with `inSampleSize` capped at 2x target, EXIF orientation applied, resize to
    1600 px long edge, JPEG 70 in cache, base64), `saveReceiptImages` to the same
    `filesDir/receipts/<receiptId>/page-N.jpg` paths, `saveDownloadedPhoto`, `readPhotoBytes`,
    `deleteReceiptImages`, `deleteTempFiles`.
  - `src/media/receiptPhotos.ts` -> `app/media/ReceiptPhotos.kt` (`fileExists`, `localPhotoUris`).
  - `src/media/scanner.ts` -> `app/media/ReceiptScanner.kt` + `ui/ReceiptMediaController.kt`:
    ML Kit Document Scanner (full mode, gallery import allowed, page limit 10, JPEG), friendly
    scanner error message, Photo Picker batch (20) and attach (10) modes, single-photo picker in
    Add expense.
  - `src/hooks/useScanQueue.ts` -> `app/sync/ScanQueueManager.kt`: process-wide queue in
    `AppContainer`, compress then read with the ported `ReceiptReader`, retry/remove/temp cleanup,
    uses core `ScanQueue` transitions; `src/hooks/useLlmSettings.ts` reader-config reading ->
    `app/data/LlmSettings.kt` (`ai_provider`, per-provider key in `SecretStore`, per-provider model,
    `ollama_server`).
  - `src/hooks/saveReceipt.ts` -> `app/media/SaveReceipt.kt` (`saveReceipt`, `attachReceipt`,
    `SaveResult`, image copy/rollback, wallet time kept on attach).
  - `src/components/form.tsx` -> `ui/components/Form.kt` (`FormField`, `Banner`, `Segmented`,
    `Picker`); `src/components/ReceiptForm.tsx` -> `ui/components/ReceiptForm.kt` (all fields, item
    rows, adjustments, sanity banner, duplicate warning, Currency, AM/PM TimeField, transfer and
    pass fields, simple form / Transfer / Pass category choices); `StoreAvatar` from Phase 6 is
    reused; `src/components/ZoomableImage.tsx` -> `ui/components/ImageViewer.kt`
    (pinch 1-6x, drag, double-tap, pager, Close, hint) + `LocalImage.kt` file/content bitmap loader.
  - `app/review/[jobId].tsx` -> `ui/screens/review/ReviewScreen.kt`: queue states, error/issues/notes
    banners, page thumbnails, dirty confirmations, Retry/Discard, Save with wallet attach matching
    (exact/near/dates, EUR/USD skipped, attachTo direct), save errors.
  - `app/expense/new.tsx` -> `ui/screens/expense/ExpenseNewScreen.kt`: D116 simple form, initial
    time, mode query, optional photo compression, transfer/pass hints, Save, toast and navigation.
  - `app/receipt/[id].tsx` -> `ui/screens/receipt/ReceiptDetailScreen.kt`: read-only summary/items/
    adjustments/note/photos/zoom, sanity banner, edit form with type switching (Expense/Transfer/
    Pass), store alias on wallet rename, soft delete confirmation, Cancel discard confirmation,
    wallet-only Receipt available / Receipt not available / Edit buttons, attach scan/gallery.
  - `AppContainer.kt`, `HomeLaunch.kt`, `Routes.kt`, `SnapSpendRoot.kt`, `HomeViewModel.kt`,
    `HomeScreen.kt`, `ScanQueueList.kt`: scanner/gallery wiring, review/expense/detail routes, queue
    list UI on Home, `?saved`/highlight behaviour via a consumed `HomeLaunchState` (D89) and day
    open event for D98; `TopBar` gained a back arrow; Material Symbols used throughout.
- **Tests**
  - Kotlin: 466 total (346 core + 120 app, 1 skipped under Robolectric). Phase 7 added
    `core/.../misc/ImageSizingTest.kt` (ports all 5 `images.test.ts` cases), and
    `app/.../Phase7DataTest.kt` (5 tests: save with copied images, wallet attach keeping time,
    local photo filtering, reader config reading provider/model/server/secret, failed image copy
    reports an error and rolls back). `ReviewDraft` core tests from Phase 3 cover the form
    validation; `ReviewPhase6Test` still checks all material symbol names.
  - TypeScript: unchanged, 586/586; `npx tsc --noEmit` passes.
- **Commands run and result**
  - `cd kotlin-app && ./gradlew :core:test :app:testDebugUnitTest :app:lintDebug assembleDebug ktlintCheck`:
    `BUILD SUCCESSFUL` (346 core + 120 app tests, 1 skipped).
  - `cd kotlin-app && ./gradlew assembleRelease`: `BUILD SUCCESSFUL`.
  - `cd kotlin-app && ./gradlew installPreview`: installed on the OnePlus (GM1900, Android 12);
    cold start `am start -W` 982 ms. Only the preview package was installed; the real app was
    not touched.
  - `npx tsc --noEmit`: passes. `npx jest --runInBand`: 44 suites, 586 tests passed.
- **Known gaps, guesses, differences**
  - Added `com.google.android.gms:play-services-mlkit-document-scanner:16.0.0` (latest stable from
    Google Maven). EXIF uses the platform `android.media.ExifInterface` (API 24+), no new EXIF
    dependency. No other dependencies added.
  - **Review screen was not opened on the phone**: the preview app has no LLM key, so a gallery
    import ends in a `NO_KEY` failed job, and only `ready`/`invalid_receipt` jobs open Review. The
    queue, compression, failed card, Retry/Discard, gallery picker, scanner start and Add
    expense/Expense detail were checked on the phone; Review saving/attach matching and the
    Review UI still need a check with a working LLM key (or fixture).
  - Wallet attach matching in Review (`walletCandidatesFor` alerts) and the wallet-only Detail
    buttons "From Cloud" / "Match a saved expense" have no target screens yet: From Cloud and
    Match are titled placeholders (Phase 8); the wallet candidate logic itself is ported and
    compile-checked, not phone-checked with a real payment.
  - `readReaderConfig` reads keys only from the encrypted Settings store; the old dev `.env`
    Gemini fallback (D52) is not carried over (there is no Settings LLM screen until Phase 9).
    API keys are never logged or printed; `ReaderConfig.toString` remains masked.
  - Receipt detail shows local photos only; server-only photos via `photoCache` wait for Phase 9.
    `Dropdown.tsx` is not ported yet (not used by these screens; Phase 9 Settings LLM).
  - Photo picker limits are enforced by launcher (`20` batch, `10` attach); `ML Kit` page limit
    is 10. Scanner output and gallery files are temporary until save, matching the old app.
  - Saved highlight uses a one-shot `HomeLaunchState` consumed by Home instead of Expo query
    params, so the same animation opens the day without replaying on back; `openDay` is ready for
    the daily-total notification in Phase 8.
  - `compressPage` uses `BitmapFactory` + JPEG 70; EXIF rotation was code-reviewed against the
    standard orientation matrix but not tested on a rotated physical photo.
- **Reviewer checks on the phone**
  - Preview installed and checked: Add expense (Item/Category/Store/amount/currency/date/AM-PM
    time, Transfer category switch, save toast, Home jump with day open + amber border + line),
    Add expense photo picker, gallery import -> Home queue card -> failed read message -> Discard,
    ML Kit scanner opens, Expense detail read view, Edit expense (simple form, Saved timestamp),
    Delete confirmation soft-deletes and returns Home, Developer tools counts unchanged.
  - Check with a working LLM key: scan a real Tesco/SPAR/Aldi receipt -> Review -> edit -> Save /
    Retry with Gemini / Discard; attach to a Wallet payment; duplicate warning; sanity banner;
    photos in receipt detail zoom; rotated camera photo orientation; attach receipt to an
    existing Wallet expense from its screen.
  - Check the real app is still installed and untouched (`com.snapspend.app`).

## Phase 6 handed back (2026-12-16)

- **What was ported**
  - `src/constants/fonts.ts` -> `core/misc/Fonts.kt` (`fontForWeight`, `settingsType`, family
    names) and `app/ui/theme/Typography.kt` (Inter 400/500/600/700 + Google Sans Code from
    `res/font`, copied from the same `@expo-google-fonts` packages).
  - `src/lib/themes.ts` palette -> `app/ui/theme/Colors.kt` and `Theme.kt` (`SnapSpendTheme`,
    System/Light/Dark from DataStore `app_color_mode`, status/nav bar icon appearance).
  - `src/components/Themed.tsx` -> `ui/components/Themed.kt` (`SnapText`: settingsType, scaled
    line height, +2% tracking, selectable log). `ui.tsx` -> `KitUi.kt` (buttons, card surface,
    glow, `IconBox`, `GhostButton`, `TopBar`, `IconButton`, status bar shield). `ScalePressable`,
    `Highlight` (`Pop`/`Glow`), `Graphics` (`EmptyStateGraphic`, badges), `Toast`, `AddSheet`,
    `SettingsList`, `dialogs/store.ts` + `DialogHost.tsx` (alerts, calendar with marked days,
    12-hour time picker), `HomeHero`, `ScanQueueList` stub.
  - `app/(tabs)/_layout.tsx` -> `SnapSpendRoot.kt`: custom bottom bar (4 tabs + raised "+", 64dp
    bar plus gesture inset, AddSheet), type-safe Navigation Compose routes in `Routes.kt`, and
    placeholder destinations for screens in later phases. `app/(tabs)/index.tsx` ->
    `ui/screens/home/HomeScreen.kt` + `HomeViewModel.kt` (Room live versions, balance,
    currencies, transfers row, notifications count, day accordion, copy day, calendar jump,
    fresh-day pop/glow and scroll). `app/(tabs)/log.tsx` ->
    `ui/screens/log/DailyLogScreen.kt` + `DailyLogViewModel.kt` (presets, custom range,
    GRAND TOTAL switch, core `formatDailyLog`, copy/share).
  - `src/hooks/useBalance.ts`, `useNotifications.ts`, `useReceiptsVersion.ts`, `useAppTheme.ts`
    behaviours folded into Room `Flow` version queries and the DataStore mode flow.
  - Phase 5's temporary Developer screen is reachable from Settings -> Developer tools; the
    one-time secrets notice is shown as an alert once via `AppContainer.consumeSecretsNotice`.
- **Tests**
  - Kotlin: 454 total (341 core + 113 app, 1 skipped under Robolectric). Phase 6 added
    `FontsTest.kt` (ports all 14 cases of `__tests__/fonts.test.ts` in two methods),
    `ColorsTest.kt` (palette/colour parsing) and `Phase6DataTest.kt` (Room sample data through
    `toReceiptData()` and core `formatDailyLog` equals the golden month text; Home days/totals
    and stores match the old app). No TypeScript tests exist for the Expo UI screens themselves.
  - TypeScript: unchanged, 586/586; `npx tsc --noEmit` passes.
- **Commands run and result**
  - `cd kotlin-app && ./gradlew :core:test :app:testDebugUnitTest :app:lintDebug assembleDebug ktlintCheck`:
    `BUILD SUCCESSFUL` (341 core + 113 app tests, 1 skipped).
  - `cd kotlin-app && ./gradlew assembleRelease`: `BUILD SUCCESSFUL`.
  - `cd kotlin-app && ./gradlew installPreview`: installed on the OnePlus (GM1900, Android 12);
    `am start -W` cold launch 1,149 ms. Preview package only; the owner's real app was untouched.
  - `npx tsc --noEmit`: passes. `npx jest --runInBand`: 44 suites, 586 tests passed.
- **Known gaps, guesses, differences**
  - Added `material-icons-extended` (Compose BOM) for the Material symbol icons, Navigation
    Compose and lifecycle-viewmodel-compose (versions from the existing catalog/BOM), applied
    the Kotlin serialization plugin to `app` for type-safe routes, and added the VIBRATE
    permission for haptics. Ask if `material-icons-extended` should be replaced by a small
    hand-picked icon set later.
  - Intentionally stubbed until their phases: sync state on Home is "not signed in" and pull to
    refresh is absent (Phase 9); `ScanQueueList` renders nothing and AddSheet Scan/From gallery
    just go Home (Phase 7); Home saved/date/day deep-link handling (Phase 7/8); Items, Balance,
    Notifications, Transfers, Expense, Review, Sync and Balance entry destinations are titled
    placeholders; Settings is a minimal Appearance + Developer page (full Settings in Phase 9).
  - Date picker is the ported in-app calendar overlay; Home's marked days query blocks briefly
    on an IO dispatcher inside the dialog callback (same synchronous query as the TS screen).
  - Stat card values shrink to fit with `onTextLayout` overflow stepping, emulating RN
    `adjustsFontSizeToFit` (verified on the OnePlus with large balances).
  - Home and Daily Log "today" use `Europe/Budapest`; other Phase 5 repositories still use the
    system zone.
  - The preview app on the OnePlus uses its own sandbox/data (52 expenses on 23 days at check
    time), not the real app's database.
- **Reviewer checks on the phone**
  - Preview installed and checked on the OnePlus: dark, light and System theme switching;
    Home hero cards, month arrows, transfers row, day rows; Daily Log chips/card/log/copy/share
    buttons; AddSheet; Go to a day calendar with marked days; Settings -> Developer tools
    counts. Check copy day / copy range / share text against the old app for the same data,
    day expand/collapse and month swipe, and bell count if Wallet payments are present.
  - Check the real app is still installed and untouched (`com.snapspend.app`).

## Phase 5 handed back (2026-12-16)

- **What was ported**
  - `src/db/schema.ts` -> `app/data/db/Entities.kt`, `Daos.kt`, `SnapSpendDatabase.kt`: all 8
    tables, snake_case columns, indices, foreign keys (items/adjustments ON DELETE CASCADE),
    `currency` default `HUF`, `snapspend-room.db` version 1, exported schema JSON committed at
    `app/schemas/.../1.json`. Room `Flow` DAO query included for the live receipt count.
  - `src/db/repository.ts` -> `app/data/ReceiptRepository.kt` (create/update/soft delete,
    range filters for transfers and currencies, duplicates, dynamic Items list with exact
    SQLite ordering and accent-insensitive search, stores, recent, photo-retention queries).
  - `src/db/lists.ts` -> `ListsRepository.kt`, `src/db/syncState.ts` -> `SyncStateRepository.kt`.
  - `src/db/balance.ts` -> `BalanceRepository.kt`, `src/db/wallet.ts` ->
    `WalletRepository.kt`, `src/db/photos.ts` -> `PhotosRepository.kt`,
    `src/db/photoSyncRun.ts` -> `PhotoSyncRun.kt`.
  - `src/db/backup.ts` -> `BackupRepository.kt` (build, receipt docs, apply receipt doc, merge
    backup; parse/mergeOutcome stay in `core/backup`), `src/db/sync.ts` ->
    `SyncRepository.kt` (collect outgoing, apply incoming, runSync with injected `SendSync`).
  - `src/db/seed.ts`, `seedData.ts` -> `SampleData.kt`, `SeedData.kt`; `src/db/ids.ts` ->
    `Models.kt` (`newId()` UUID v4). `SeedCallback` creates the initial 13 old-migration
    categories and INTERSPAR alias; startup calls `addNewDefaultCategories` once as the old
    app did.
  - `LegacyImporter.kt` (§4.2): opens `files/SQLite/snapspend.db` read-only, copies all 8 tables
    column by column by name (missing columns use defaults, e.g. `currency` -> `HUF`), clears
    Room tables and inserts in one Room transaction, verifies row counts per table, rolls back
    on failure and leaves the old file untouched, writes `snapspend.db.imported`, never deletes
    the old DB. `image_paths` URIs are rewritten only when the `/files/` root differs from the
    current `filesDir`. Error screen shows "Could not move your expenses. Nothing was changed."
    with a "Send details" share button. On first successful import the notice
    "Please enter your AI key again and sign in to Sync in Settings." is shown once.
  - `LegacyKvImporter.kt` (§4.3): reads `<filesDir>/SQLite/ExpoSQLiteStorage`, table `storage`
    (confirmed from `expo-sqlite/src/Storage.ts`), imports the 11 listed keys plus the six
    per-provider `*_model` keys from `useLlmSettings.ts` into DataStore (`snapspend_prefs` file
    via `AppPreferences`), writes `ExpoSQLiteStorage.imported`. Missing/corrupt files are not
    fatal: defaults stay and failures are retried next launch.
  - `SecretStore.kt` (§4.6): `EncryptedSharedPreferences` (file `snapspend_secrets`) with the
    same key names (`sync_device_token`, `<provider>_api_key`); secrets are not migrated.
  - `AppContainer.kt`, `SnapSpendApp.kt`, `MainActivity.kt`, `ui/DevDataScreen.kt`,
    `ui/LegacyImportErrorScreen.kt`: startup runs the import before any DB read; the temporary
    developer screen (until Phase 6's shell) shows live expense count, all 8 table row counts,
    Load/Clear sample data, and the one-time secrets notice.
- **Tests**
  - Kotlin: 447 total (339 core unchanged + 108 new app tests; 1 app secret-store
    encrypted round-trip test skipped under Robolectric because AndroidKeyStore is absent).
    App tests cover
    repository, lists, balance DB, wallet DB, backup DB merge, sync data layer two-phone scenarios
    (JSON round-trip through the ported server logic in test support), two-phone photo sync and
    repository photo names, non-shop DB, legacy importer fixtures (full 8-table copy, missing
    currency column, migration 0005 backfill, failed-import rollback), kv import, DataStore
    preferences and secret store/key names.
  - TypeScript: unchanged, 586/586.
- **Commands run and result**
  - `cd kotlin-app && ./gradlew :core:test :app:testDebugUnitTest :app:lintDebug assembleDebug
    ktlintCheck`: `BUILD SUCCESSFUL` (339 core + 108 app tests, 1 skipped under Robolectric).
  - `cd kotlin-app && ./gradlew assembleRelease`: `BUILD SUCCESSFUL` (not installed; no adb).
  - `npx tsc --noEmit`: passes.
  - `npx jest --runInBand`: `44 passed`, `586 passed`.
- **Known gaps, guesses, differences**
  - Added Room 2.8.5 (KSP 2.3.15), DataStore Preferences 1.3.0, security-crypto 1.1.0,
    coroutines-android 1.11.0, explicit kotlinx-serialization-json in `app`, Robolectric 4.18.1.
    `androidx.security.crypto` APIs are deprecated but allowed by CONVERT §2; warnings only.
  - Repositories are synchronous top-level functions (as in the TS); app startup/service code
    calls them on `Dispatchers.IO`. Room in tests uses `allowMainThreadQueries`; production does
    not. Room tests use Robolectric SDK 35 (`app/src/test/resources/robolectric.properties`).
  - `listItems` builds the same SQL ordering/filter SQL and runs via `openHelper` for dynamic
    store/category IN lists; search runs through core `matchesSearch` after the query.
  - Entities keep enum columns as `String` (unknown values preserved); typed enums are mapped at
    the repository boundary. `StoredReceipt.toReceiptData()` maps known values for formatting.
  - `LegacyImporter` clears seeded Room rows inside the import transaction so old categories /
    aliases replace defaults rather than conflicting; a fresh DB seeds original 13 categories
    and startup adds the 8 non-shop ones, matching the old migration + startup flow.
  - kv import also carries the per-provider model keys (`gemini_model` etc.) from the old
    kv-store even though §4.3 only lists the 11 main keys (same keys/meanings in the same
    file).
  - EncryptedSharedPreferences round-trip test is skipped under Robolectric (`assumeNoException`
    because Robolectric has no AndroidKeyStore); the wrapper itself and key names are tested
    with a plain SharedPreferences adapter. Phone check of encrypted storage lands with Phase 9
    sign-in/LLM settings.
  - Sync API/HTTP client (`syncApi.ts`, `syncApi.test.ts`) and service scheduling remain Phase 9;
    `sync.test.ts` data layer and two-phone merge are ported here. The TS Worker photo handler
    tests remain in the TypeScript suite; the Kotlin two-phone tests use an in-memory bucket.
  - Old files remain untouched; no phone installs or adb commands were run in this phase.
- **Reviewer checks on the phone**
  - The preview app cannot see the real app's database (separate sandbox). To check the legacy
    import, push a copy of the owner's `SQLite/snapspend.db` (and optionally
    `ExpoSQLiteStorage`) into the preview app's files dir or use a fixture; the developer
    screen should show the same live expense count as the old Developer panel and matching row
    counts for all 8 tables. The legacy marker files must appear beside the old DB/kv files, and
    the old DB must still exist.
  - Check the one-time notice "Please enter your AI key again and sign in to Sync in Settings."
    appears on the first launch after an import (and not on later launches after the marker).
  - Check the "Send details" share sheet opens with the failure detail on a failed fixture
    import (e.g. orphan item fixture) and that nothing was imported.
  - Check Load sample data / Clear sample data on the developer screen changes the live count
    and only removes `[sample data]` rows.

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

## Test mapping (Phase 5)

| TypeScript test | Kotlin test |
|---|---|
| `__tests__/repository.test.ts` | `app/src/test/.../data/RepositoryTest.kt` |
| `__tests__/lists.test.ts` (pure checks were Phase 2) | `app/src/test/.../data/ListsTest.kt` |
| `__tests__/balanceDb.test.ts` | `app/src/test/.../data/BalanceDbTest.kt` |
| `__tests__/wallet.test.ts` (DB sections; parsing/matching were Phase 3) | `app/src/test/.../data/WalletDbTest.kt` |
| `__tests__/backup.test.ts` (DB merge sections; parse rules were Phase 3) | `app/src/test/.../data/BackupDbTest.kt` |
| `__tests__/sync.test.ts` (data layer; `syncApi` Phase 9) | `app/src/test/.../data/SyncDbTest.kt`, `SyncTestSupport.kt` |
| `__tests__/photoSync.test.ts` (DB/repository/two-phone/0005 via importer; pure was Phase 3) | `app/src/test/.../data/PhotoSyncDbTest.kt` |
| `__tests__/nonShop.test.ts` (DB section; pure was Phase 3) | `app/src/test/.../data/NonShopDbTest.kt` |
| Legacy importer / kv / prefs / secrets (new §4.2/§4.3/§4.6 tests) | `app/src/test/.../db/LegacyImporterTest.kt`, `prefs/*Test.kt` |

Fixtures for the legacy importer are built in the tests from the real `src/db/migrations/0000..0010`
SQL read through the `repoRoot` system property; no fixture copies were added.

## Test mapping (Phase 6)

| TypeScript test | Kotlin test |
|---|---|
| `__tests__/fonts.test.ts` | `core/src/test/.../misc/FontsTest.kt` |
| New theme colour parsing | `app/src/test/.../ui/theme/ColorsTest.kt` |
| New Room -> Daily Log / Home day integration | `app/src/test/.../Phase6DataTest.kt` |

The Phase 6 screen layouts have no TypeScript unit tests; their data paths are covered by the
existing core `homeDays`/`format` tests plus the integration test above.

## Test mapping (Phase 7)

| TypeScript test | Kotlin test |
|---|---|
| `__tests__/images.test.ts` | `core/src/test/.../misc/ImageSizingTest.kt` |
| New save/attach/reader-config/photo-path tests | `app/src/test/.../Phase7DataTest.kt` |

`src/lib/reviewDraft.ts` tests were ported in Phase 3 (`ReviewDraftTest`, `NonShopTest`); the
Review/Add expense forms use the same core `validateDraft`/`draftFromExtracted`/`draftFromStored`.

## Test mapping (Phase 8)

| TypeScript / module behaviour | Kotlin test |
|---|---|
| New DailyTotalNotifier Room reads, Wallet queue import, shown-list prefs, PhotoCache | `app/src/test/.../Phase8DataTest.kt` |
| Notifications rules, Wallet parsing/matching/readiness, Photo gallery, Balance, Transfers, Insights, MonthView, PriceHistory (already pure in Phase 3) | existing core tests (`NotificationsTest`, `WalletTest`, `PhotoGalleryTest`, `BalanceTest`, `InsightsTest`, `MonthViewTest`, `PriceHistoryTest`) |

## Open questions

1. Confirm the AGP/Kotlin/Gradle trio and `targetSdk = 37` (minor 0) against the phones. The
   compile side needs 37.2 only because of the Compose artifacts.
2. Confirm the provisional Room/KSP/DataStore/Navigation versions before Phase 5, when they are
   first resolved.
3. Decide whether the final UI wants the Android 12 system splash to use `core-splashscreen` for a
   closer match to the Expo splash. Phase 1 keeps it dependency-free.
4. The fixture files are hand-written from the schemas. They can be regenerated from the
   TypeScript tests later if the wire format changes.
