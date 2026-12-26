# Snap Spend — Build Progress

Work top to bottom. Only the first phase with unchecked items is in scope.
Tick `[x]` as you finish each item, commit, and add a "How to verify" note when a phase is complete.

## HANDOFF — read this first (2026-12-26, 2.6.0 released)

**Where we stopped:** version **2.6.0** (versionCode 13, D149 to D151: offline notice and page, new notifications as a card at the top, smaller buttons) is on `main` and released as `v2026.12.26`, the same APK as on the OnePlus. Not seen on a phone yet: the offline card and page while really offline, and the notification card with a real new payment.

**Since the release: 2.7.0 (versionCode 14), pushed and on the OnePlus, not released.** The release will be `v2.7.0`, named like all releases since D166; the old date tags below are listed there. Store logos (D152, D155, D160, D163), the receipt reminder (D153), the new daily total (D154), Analytics (D156), banknote lines (D157), days by week as calendar pages (D158, D159), the bell (D161) and the notifications page as tickets (D162).
- **The owner's way of working:** install and commit each change; push and release once, when they call it a day. Then: check the 2.7.0 entry in `ReleaseNotes.kt`, update this handoff, push, and publish the release with the same APK as on the phone.
- **Not seen for real yet:** the receipt reminder after a real Wallet payment without a receipt; the offline card and page while really offline; a notification ticket for a payment that may be counted twice.
- **29 bugs fixed (D164, 2026-12-26).** How to verify: Settings, Data, Excel export (extra sheets for EUR and USD and for transfers); Sync, sign out and in again; edit an expense by hand with one item of 0.792 kg, it keeps its weight.
- **Done 2026-12-26 with the owner's yes:** the Worker with the request limits is deployed, and `receipts_view` is recreated in Neon.
- **No logo yet:** Non Stop Family. "Crown Express": ask the owner if it is Asia Mart.

Before that: version **2.5.0** (versionCode 12, D148: version and What's new in Settings) is released as `v2026.12.22.2`. 2.4.0 (D130 to D147) is `v2026.12.22`. How to verify: Settings, tap the version at the top or under About; each version opens and closes.

| Where | State |
|---|---|
| OnePlus, real app | 2.7.0 since 2026-12-26 18:00 with D164, installed in place |
| OnePlus, preview (`com.snapspend.app.preview`, fake data) | 2.5.0 with D149 and D150, without the smaller buttons |
| S23, real app | **still 2.3.2, and signed in to Sync** (last sync 22/12 15:32) |
| Neon | the SQL of D134 is run: `sync_docs` accepts the kind `card`; `receipts_view` has the bigint total (D164) |
| Worker | deployed, version `41e83cfa-31d6-4ac4-8e62-82ba06eaf36f` (2026-12-26, request limits of D164) |

**Cards are used in the real app now** (the owner's choice, 2026-12-22), while the S23 stays on 2.3.2. That version shows the newest "set" entry of any card as the main balance, so its balance can be wrong until its rework.

Revolut, Skrill and Wise had no last 4 digits when last seen, so Paid with can't pick them yet.

**Next, in this order:**
1. **2.4.0 on the S23: on hold.** The owner plans a rework of that version (2026-12-22); leave it until they bring it up. Then: Only the real app, with `adb -s <S23> install -r` (`--user 0`, it has a work profile). Look at Home for waiting scans first: an update drops them. Never uninstall. Room goes from 1 to 4 and can't go back to 2.3.2.
2. **The owner tries the card photo** (preview: Main balance, Show all, open a card, Edit card, Take photo), best with an old card. Ask: was the crop good, was everything private covered, were the last 4 digits right? Then check that no scan is left in the preview's `cache/` (`run-as` works there). If shiny or embossed cards crop badly, build an own camera screen with a card frame.
3. 2.6.0 is released. Every new version needs its entry in `core/misc/ReleaseNotes.kt` (a test checks it).
4. The owner has more changes to discuss; ask what comes first. The Cash wallet and Move money (D135) are for later.

**The owner's wishes:** don't change the app's own UI colours; the colour options are only for a card's picture. Installing on the OnePlus needs no question: new work goes in the preview app first, and once the owner tests in the real app, every further change goes in the real app (cards and calendar are there already). Look at Home for waiting scans before each update. Ask before installing on the S23, deploying, committing, pushing or releasing.

**What 2.4.0 adds:** a balance and currency per card in a stack that starts closed (D130, D131), default card (D132), own order by dragging (D133, D137), add, edit and remove cards (D134), any colour, two colours and text colour, and a card photo (D136).

**Cards (D134 to D136):**
- [x] Add, edit and remove cards. How to verify: Cards, **Add card**, fill it in; open it, **Edit card**, **Remove card**; it is listed under Removed cards, tap to bring it back.
- [x] Own colours. How to verify: **Edit card**, tap the pipette, move the sliders, **Two colours**, Save; the stack shows it. Checked in rendered images, not by the owner.
- [ ] Card photo: built, with unit tests; **not tried with a real card**. How to verify: step 2 above; after Save the photo is on the card in the stack, also after a restart.

- [x] Arrange instead of Rotate (D137): in the real app and the preview on the OnePlus since 22/12. How to verify: Cards, **Arrange**, drag a card up or down, **Done**; the bottom card is in front, also after a restart.

- [x] Spending per day in Home's calendar, each date in a gold line (D138 to D140): in the real app on the OnePlus, approved by the owner. How to verify: Home, tap the month; each date shows its total, the same as that day's card on Home.

- [x] Main balance of all cards together (D142): in the real app on the OnePlus. How to verify: Home shows the sum of the cards.
- [x] Balance details and money records instead of Adjust main balance (D145). How to verify: Home, tap the main balance; below the closed cards are the breakdown and the records of all cards. **Add money** adds a record with the new balance.
- [x] Paid with on expenses added by hand (D143): the field was seen on the OnePlus, no expense saved with it yet. How to verify: +, **Add expense**, pick a card under **Paid with**, save; that card and the main balance go down, the others stay. A card needs its last 4 digits first.

- [x] Drawn green Wise card (D144): in the real app on the OnePlus. The owner's cards are now "Wise card" (green, 5713) and "Wise Virtual" (the yellow built-in one). How to verify: Cards, **Show all**; the green card is drawn, without a photo.

- [x] Notifications page as tickets (D162, 2026-12-26). How to verify: tap the bell with a payment waiting.

- [x] New bell on Home with the number inside the button (D161, 2026-12-26). How to verify: open the app with a notification waiting; the bell is gold and swings once.

- [x] Days by week on Home with dates as calendar pages, and Latest without "Show all" (D158, D159, 2026-12-26). How to verify: Home, scroll to By Date, tap a day; switch to Latest and scroll to the first day of the month.

- [x] Insights renamed to Analytics (D156) and banknote lines instead of the honeycomb (D157, 2026-12-26): in the real app on the OnePlus. How to verify: Home, Analytics; the offline page with airplane mode on.

- [x] Logos of six smaller shops and MÁV (D155, 2026-12-26): in the real app on the OnePlus, seen in Insights. How to verify: Insights, **By store**. Run the checks before `:app:assembleRelease`, not in one Gradle call: lint can read a generated file while the release build rewrites it.

- [x] New look for the daily total notification, logos of McDonald's and the University of Debrecen (D154, 2026-12-26): in the real app on the OnePlus, checked with the test notification. How to verify: Settings, Notifications, Daily total, **Send a test now**, then open the notification up.

- [ ] Android notification for a payment without a receipt (D153, 2026-12-26): in the real app on the OnePlus; the example and its tap were checked, a real payment not yet. How to verify: Settings, Google Wallet, **Show an example**; or pay with Wallet, close the app and wait 10 to 15 minutes.

- [x] Store logos (D152, 2026-12-26): in the real app on the OnePlus, seen in Latest, Notifications, Insights and Google Wallet. How to verify: Home, **Latest**.

- [x] Smaller buttons (D151, 2026-12-26): in the real app on the OnePlus. How to verify: Home, tap the main balance; the buttons are 40 dp high. Save on Add expense is medium wide, in the middle.

- [ ] Notification card at the top and offline page (D150, 2026-12-26): in the real app on the OnePlus. How to verify: tap the offline card; **Go online** and **Internet settings** open Android's settings, and the page turns green once online. A new Wallet payment without a receipt slides in as a card; a tap opens Notifications.

- [ ] Offline notice (D149, 2026-12-26): in the real app on the OnePlus, not tried offline on a phone yet. How to verify: open the app, turn on airplane mode, wait 3 seconds; "You're offline" slides in at the top. Close it, or turn airplane mode off: it goes away and "Back online" shows.

- [x] Card photo from the gallery with a crop frame, colour from the photo, text colour by the balance area, safe saving (D146). How to verify: Cards, **Add card**, **From gallery**, pick a Wallet screenshot, fit the card in the frame, **Next**, **Use photo**; the look takes the card's colour. The picture is still in the gallery.

**Tested only by unit tests or not at all; check on a phone:**
- Review fixes (D141): dragging a card while the stack opens, the name on a photo card and the "Hold a card" hint in Arrange, the calendar in landscape. The spending of 30/11 on December's page was seen on the OnePlus.
- Card stack: Back while holding a card, and two quick drags; how the animations feel.
- Card screens and Set balance stay clear of the navigation bar (also 3-button) and the keyboard; balance text at the largest font size.
- Add money from + without a balance asks for the balance first; the default card in EUR or USD warns that Ft expenses aren't taken off.
- Card entries through the live Worker between two phones; light mode; the S23.

**For the next agent:**
- A test that shows an endless animation hangs (Robolectric never settles): give the screen an `animate = false` as in `OfflineContent`.
- After `adb install -r`, wait a few seconds before opening the app: Android may still be finishing the update and closes it (looks like a crash, isn't one).
- If a test build suddenly can't find top-level functions that exist, the class jar is stale: `./gradlew :app:bundleDebugClassesToCompileJar --rerun :app:bundleDebugClassesToRuntimeJar --rerun`.
- Full checks: `./gradlew ktlintCheck :core:test :app:testDebugUnitTest :app:lintDebug` in `kotlin-app/` takes 2 to 4 minutes; `npm run typecheck` and `npm test` in `server/` take seconds. Last run: 407 core and 178 app tests (1 skipped), none failing; 28 server tests before that.
- `DATABASE_URL` is only a Worker secret and can't be read. SQL goes through the Neon console (project `snapspend`, branch `production`, SQL Editor) in the owner's Chrome.
- The Sync screen lists the S23 three times. The entries last synced 17/12 and 18/12 look like old sign-ins; the owner can sign them out there.

**Leave out of git:** `01.jpg` (the owner's Wallet screenshot) and `.idea/`. Stage files by name.

**Still open from before:** the S23 AI key, slow scans, the Tesco 385 Ft duplicate, a real Google Wallet payment, the read-later Inbox (see the handoffs below).

## HANDOFF — read this first (2026-12-18, after v2026.12.18.2)

**Where we stopped:** version **2.3.2** (versionCode 10) is published as GitHub Release **`v2026.12.18.2`** and is on both phones. It adds the iPhone-style slide between screens (D128: full-width slide in, the screen behind moves a third left, back gesture drags it, tabs switch instantly) and Insights with one chart (D129: the 12 months / Month bar charts are gone; Spending mix has a Pie chart / Bar graph switch). No Worker deploy needed.

**Not checked by the owner yet:** how the slide and the bar graph feel on the S23; light mode of the bar graph.

**Still open:** the S23 needs the AI key and Sync sign-in; slow scans with the phone's key; the Tesco 385 Ft duplicate; a real Google Wallet payment.

## HANDOFF — read this first (2026-12-18, after v2026.12.18)

**Where we stopped:** version **2.3.1** (versionCode 9) is published as GitHub Release **`v2026.12.18`** and is on both phones. The daily total notification was silent: the channel the old app made pointed at a resource number the Kotlin build doesn't have (D126). The sound is now named by file, on a new channel, and it is a cash register "bell and coins" the owner picked (D127, `scripts/make-tone.py`). The preview app is uninstalled from both phones, and the old app's leftovers are deleted from the PC. No Worker deploy needed.

**S23:** has the real app for the first time since the switch, empty until the owner enters the AI key and signs in to Sync. Its work profile (user 150) blocks some adb commands; use `--user 0`.

**Still open:** slow scans with the phone's key, the Tesco 385 Ft duplicate, a real Google Wallet payment, and the phone checks listed below.

## HANDOFF — read this first (2026-12-17, after v2026.12.17.2)

**Where we stopped:** the app is native Kotlin (D119, D120) and version **2.3.0** (versionCode 8) is on the OnePlus and published as GitHub Release **`v2026.12.17.2`**. Today: Retake photo at the bottom of Review receipt and shorter waits (2.1.1, D122, D123), one Home card (2.2.0, D124), then the honey and black look with Top Categories and the Dates / Latest switch on Home (2.3.0, D125). The sync Worker stays TypeScript; it needs no deploy. Everything is on `main`.

**Not checked on the phone yet:** opening a day from a notification while Home shows Latest; the tapped bar in Insights' Month view in dark mode; the Balance and Sync cards in the new colours; a real Google Wallet payment.

**Still open:**
- Slow scans: the cause is not proven. The key saved in the phone app is the suspect, the same model answered in 4 to 11 s with another key. Failed reads are in logcat under the tag `ScanQueue`.
- The Tesco 385 Ft expense is saved twice (dated 04/12/2024 and 04/12/2026). Don't only fix the date, it would count double; deleting one needs the owner's yes.
- Untracked leftovers of the old app on the PC (`.expo/`, `android/`, `modules/`, `expo-env.d.ts`): ask before deleting, and stage files by name.
- The preview app (fake data) is still on the OnePlus.

**Care:** an app update drops scans waiting for review, so look at Home first. A redesign may start from an old copy of a file and undo fixes: compare it with `HEAD`.

## HANDOFF — read this first (2026-12-11, after v2026.12.11.3)

**Where we stopped:** GitHub Release **`v2026.12.11.3`** is published and on the OnePlus: smaller buttons on notification cards (`size="small"` on `Button`) and the Settings text size and weight across the app (D118: 16-17 → 15 medium, 18-22 → 17 semibold, rule `settingsType` in the shared `Text`). No Worker deploy needed. The S23 still needs this release.

**Next:** unchanged from the handoff below. If the owner wants headings, card numbers or page titles smaller still, change `settingsType`.

## HANDOFF — read this first (2026-12-11, after v2026.12.11.2)

**Where we stopped:** GitHub Release **`v2026.12.11.2`** is published and installed on the OnePlus. It has the owner's restyle of Daily Log, Insights, Items and Settings (D115), the new Add expense (D116: Item, Category with Transfer and Pass, optional Store, time filled in, 12-hour AM/PM picker) and expenses in HUF, EUR or USD (D117, migration `0010_currency`). The sync Worker with `currency` is deployed (version 15e32328). The S23 must install this release before it syncs a EUR or USD expense.

**Next:** the owner checks currencies on the phone (add a EUR expense, scan a foreign receipt); later separate EUR and USD balances (owner's plan); then the rest of the restyle (inner screens). Older open items below still apply.

## HANDOFF — read this first (2026-12-11, after v2026.12.11)

**Where we stopped:** the restyle to the Monex UI kit (DECISIONS D115) started. Step 1 is done, checked on the OnePlus, committed, pushed and in GitHub Release **`v2026.12.11`**: kit colours (one look, the Revolut/Wise/Aurora themes and the Appearance screen are gone; System/Light/Dark stays), Inter font, kit buttons and inputs, the bottom bar with Home, Daily Log, a raised "+", Insights, Settings ("+" opens Scan receipt, From gallery, Add expense, Add money; Items has no tab, Home's search opens it), and Home as the kit "Overview" (top bar, month switcher, stat cards, days on a white panel).

**The kit:** the owner's folder `monex-expense-ui/monex-ui/` (untracked, keep it out of git, like `SS01.jpeg`, `uiux.md` and `.vscode/`). Read its `CLAUDE.md`, `SCREENS.md` and the screen `spec.md` files before restyling a screen. Don't use the "monex" name or logo; amounts stay `Ft` with the D31 format.

**Next (one screen at a time, owner checks each on the phone):** Daily Log, Insights (kit "Total Expenses": month card, ring, Spends / Categories tabs, half-donut), Settings, Items, then the inner screens (expense, review, add expense, balance, notifications, popups and calendar). They still have the old blue header band, now in the kit blue.

**Still open from before:** S23 needs the latest release; read-later Inbox (D114 step 2); quick buttons on Add expense; Insights split shopping vs other; reading transfer/ticket screenshots with the LLM; the Tesco 04/12/2024 date (should be 2026-12-04).

## HANDOFF — read this first (2026-12-09, after v2026.12.09.5)

**Where we stopped:** non-shop expenses (DECISIONS D113) were checked by the owner on the OnePlus, committed, pushed and published as GitHub Release **`v2026.12.09.4`**, together with the owner's status bar padding change (`useHeroTopPadding`). The S23 still needs this release (install from GitHub) before it receives a transfer; the Worker with the new sync schema is already deployed (version 9fbce703). The working tree is clean except the owner's untracked `SS01.jpeg`, `uiux.md` and `.vscode/`; leave them out of git.

**What D113 added:** 8 new categories; an Expense / Transfer / Pass switch on Add expense and on Edit (entries without items); transfers (recipient, sent, fee, received + currency, migration `0009_non_shop`) lower the balance but stay out of spending, Daily Log and Insights, with a Transfers screen from Home; passes with valid days and "Your <pass> ends tomorrow." in the 23:30 notification (Kotlin). Tests `__tests__/nonShop.test.ts`.

**Also released in `v2026.12.09.5`:** From Cloud (D114), a fourth way to add the receipt under "Receipt available" on a Wallet payment: pick a receipt photo synced from either phone, which merges the payment into that expense; photos not on the phone load from R2 into the cache.

**Seen in the owner's data (not changed):** a Tesco expense saved as 04/12/2024 whose receipt prints `26/12/04` (= 2026-12-04, year misread); Aldi 27/11 and Tesco 25/11 list a photo the server doesn't have (maybe still on the S23). The S23 still needs `v2026.12.09.4` / `.5`.

**Next:** the read-later Inbox (D114 step 2, needs a Worker deploy); quick buttons for frequent expenses on Add expense; Insights split shopping vs other spending; reading transfer/ticket screenshots with the LLM. Older open checks below still apply.

## HANDOFF — read this first (2026-12-09, evening)

**Where we stopped:** everything is committed, pushed and in GitHub Release **`v2026.12.09.3`** (UI refresh on the remaining screens, System/Light/Dark colour mode, press animation and light vibration), which is also on the OnePlus. Next: non-shop expenses with quick buttons on Add expense, then price change on Review and a monthly budget (discussed 2026-12-09, owner to decide). The working tree is clean except the owner's untracked `SS01.jpeg` (design reference), `uiux.md` (UI templates) and `.vscode/`; leave them out of git.

**Done on 2026-12-09:**
- D108: Google Wallet payments wait 3 minutes in the queue before they become expenses, so a receipt scanned right after paying links to the payment. Settings → Google Wallet → Check for payments now skips the wait.
- D109: bell on Home with a red count and a notification box (`app/notifications.tsx`); the Home Wallet banners are gone.
- D110: Receipt not available goes back with a toast.
- D111: new notifications pop up once, all in one scrollable popup with Skip all, only on the main tabs; per phone (`notifications_shown` kv-store).
- D112: tab bar leaves room for the gesture bar.
- Owner's UI refresh: themes + Appearance screen, store avatars, redesigned Settings, Items, Daily Log, pill tab icons, toasts.

**Open checks for the owner:**
- A real Wallet payment followed by a scan within 3 minutes: one linked expense, no merge popup.
- The popup and box buttons on a real payment (Scan receipt, No receipt): the card goes, the bell count drops.
- Install `v2026.12.09.3` on the S23 (still on `eb4ce71`) and give it notification + Wallet access.
- Still open from before: first real 23:30 notification with sound; SPAR 24/11 question; OpenRouter / LLM API real-key check.

**Toasts:** one toast only, the owner's `src/components/Toast.tsx` (`showToast(message, tone)`); the D110 one was merged into it.

**Phone:** OnePlus re-paired 2026-12-09 (Android drops wireless debugging trust after about a week); connect with `adb connect adb-a6f5ca55-BZCx5H._adb-tls-connect._tcp` when the IP:port form fails.

## DONE 2026-12-09

- UI refresh carried to the other screens (owner's work), the Google Wallet 3-minute wait (D108) and the bell with the notification box (D109) are committed, pushed and in GitHub Release `v2026.12.09`, which is also on the OnePlus. The S23 still needs it (install from GitHub). No Worker deploy needed (sync document unchanged).
- Owner to check on the phone: a real Wallet payment plus a scan within 3 minutes gives one linked expense; the notification box buttons (No receipt, Scan receipt) remove their card and lower the bell count.

## HANDOFF (2026-12-01, evening)

**Where we stopped:** Main balance (D105, D106) is finished and on the OnePlus. Then the **UI refresh** started (D107): the new Home (colour band, balance, month pill, round buttons) is in GitHub Release `v2026.12.01.4` and on the OnePlus. Next time: carry that style to the other screens, one at a time, with the owner checking each on the phone (Backlog "UI refresh").

**Done on 2026-12-01 (all pushed):**
- In-app popups, calendar and time picker (D97); daily total notification at 23:30 with a ka-ching sound, stepped alarm for OxygenOS (D98); Home scrolls to the picked day.
- Photo retention 1 month / 3 months (D99).
- Wallet: Receipt available / Receipt not available / Edit expense, duplicate check with Merge / Keep both, Match a saved expense with receipt photos (D100, D103). The two Kohinoor duplicates on 30/11 were merged; the vending machine payment is marked Receipt not available. Worker deployed for `walletNoReceipt`.
- Wording "expenses" (D101); no separator dots, colons or symbol arrows (D102).
- No Scan tab: Scan receipt, From gallery, Add expense and the scan queue are on Home; "This week" stays inside the month (D104).
- APK on GitHub Releases (repo is now **private**; README "Install on a phone").

**Open checks for the owner:**
- The first real 23:30 notification (with sound) tonight; then tick "Daily total at 23:30" in the Backlog.
- Install `v2026.12.01.4` on the S23 (GitHub, signed in) and give it notification + Wallet access.
- SPAR 24/11 date: checked 2026-12-01 and **left as 24/11**. The receipt photo says 2026.11.24 14:25 and the linked Wallet payment is 24/11 14:25 (card 3588, 1,957 Ft); nothing is saved on 26/11. Ask the owner whether they meant another SPAR expense (29/11 or 30/11) or a 26/11 purchase that was never saved, before changing anything.
- Earlier items still open: OpenRouter / LLM API real-key check.

**Phone state:** OnePlus 7 has the release build of `v2026.12.01.4` (new Home). S23 still has the old build `eb4ce71` until the owner installs `v2026.12.01.4` from GitHub.

**Next ideas** (Backlog, "Owner's ideas for later"): second account in EUR with a toggle on Home (owner asked, then chose one balance for now), expenses that aren't shop purchases, "payment without a receipt" notification with the Wallet listener writing straight to the database, CI/CD, Docker.

**Owner's working preferences**
- At the end of every phase, give the owner a list of files **added / changed** in that phase (e.g. `git diff --stat <commit before phase>..HEAD`), grouped, with a one-line note per file. Point out which files are worth reviewing and which are generated.
- Ask the owner to test on the phone before ticking UI items; tick and commit once confirmed.
- Once the owner confirms a change on the phone: commit, push, and publish a new GitHub Release (`docs/DEVELOPMENT.md` "Publish a release", tag `v2.7.0`, title "Version 2.7.0", D165) so the S23 can install it. Deploy the Worker first if the sync document or the Neon schema changed.
- Commits are conventional and small, pushed to `origin main`, with **no AI attribution**.

**State checks**
- `npx tsc --noEmit`, `npx eslint app src __tests__ server/src modules/wallet-listener/src`, `cd server && npx tsc --noEmit` and `npx jest` (526 tests) all pass.
- The working tree is clean and pushed.
- Native rebuild needed only when `modules/` or a native package changes (then `CI=1 npx expo prebuild --platform android --no-install` first). Release APK: `cd android && ./gradlew :app:assembleRelease` → `android/app/build/outputs/apk/release/app-release.apk`.
- Phones over wireless adb: ports change; find them with `adb mdns services` (OnePlus `adb-a6f5ca55…`, S23 `adb-R5CW90MH32E…`). uiautomator dumps + `input tap` at element bounds work well; check `mCurrentFocus` is Snap Spend before tapping.

**Machine setup (Linux dev PC, DECISIONS D51)**
- JDK 17: `export JAVA_HOME=~/.sdkman/candidates/java/17.0.10-tem PATH=$JAVA_HOME/bin:$PATH`. The default `java` is 25 and breaks Gradle.
- Android SDK: `export ANDROID_HOME=~/Android/Sdk`. `adb` is **not on PATH**; use `~/Android/Sdk/platform-tools/adb`.
- Native rebuild, only when a native module is added or changed, ~7 min:
  1. `CI=1 npx expo prebuild --platform android --no-install`
  2. `cd android && ./gradlew :app:assembleDebug`
  3. `adb -s <ip:port> install -r android/app/build/outputs/apk/debug/app-debug.apk`

  `npx expo run:android` also works, but it can't tell apart the phone's two adb entries (IP and mDNS).
- JS-only changes: `npx expo start --dev-client` with `adb reverse tcp:8081 tcp:8081`, then open `exp+snap-spend://expo-development-client/?url=http%3A%2F%2F127.0.0.1%3A8081` via `adb shell am start -a android.intent.action.VIEW -d <url> com.snapspend.app`. Metro reads `.env` only at start-up.

**Phone (OnePlus 7, Android 12)**
- Already **paired** with this PC over Wireless debugging. The port changes whenever Wireless debugging restarts: find it with `adb mdns services` (`_adb-tls-connect`), then `adb connect <ip:port>`. If nothing is listed, ask the owner to switch Wireless debugging on again.
- Before sending any `input tap` / `keyevent`, check `adb shell dumpsys window | grep mCurrentFocus` shows `com.snapspend.app`. Once, keystrokes landed in another app (Skrill) the owner had opened.
- The Back key on a screen without a modal closes the app.
- The scan queue lives in memory (D59): installing or reloading clears unsaved queue items, so take a screenshot first.
- After `adb install`, the first `am start` sometimes leaves the launcher in front; run it again.

**Gemini**
- The key is in `.env` (`EXPO_PUBLIC_GEMINI_API_KEY`, gitignored, dev builds only, D52) or in Settings.
- Default model `gemini-3.8-flash` (D48). It sometimes returns 503 "high demand" or times out; `gemini-3.6-flash` was a reliable fallback (D61).
- `docs/SPEC.md` §5 (prompt) and §6 (Daily Log, comma thousands since D57) are contracts with byte-exact tests.

---

## BLOCKED
_(empty — write blockers here)_

---

## Phase 0 — Project setup
- [x] `npx create-expo-app@latest snap-spend --template` (TypeScript, Expo Router tabs) in this folder
- [x] TypeScript strict, ESLint + Prettier, path alias `@/` → `src/`
- [x] `app.json`: name "Snap Spend", slug `snap-spend`, android.package `com.snapspend.app`, orientation portrait
- [x] Install expo-dev-client; `npx expo run:android` builds and launches on a device (OnePlus 7, Android 12, 2026-11-26)
- [x] Jest (`jest-expo`) configured with one passing sample test
- [x] `.gitignore` covers `.env*`, `*.keystore`, `android/`, `ios/` (prebuild output) unless decided otherwise in DECISIONS.md
- [x] Create `docs/DECISIONS.md`
- How to verify:
  1. One-time machine setup: JDK 17, plus the Android SDK in `%LOCALAPPDATA%\Android\Sdk` with platform-tools, `platforms/android-37.0`, `build-tools;37.0.0`, `ndk;27.1.12297006` and `cmake/3.31.6` (DECISIONS D33, D35).
  2. Phone: Developer options → Wireless debugging (same Wi-Fi as the PC). The first time only, `adb pair <ip>:<pairing-port> <code>`. Then `adb connect <ip>:<port>`, using the port from the main Wireless debugging screen, which changes each time it's toggled.
  3. In PowerShell: `$env:JAVA_HOME="C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot"; $env:ANDROID_HOME="$env:LOCALAPPDATA\Android\Sdk"; npx expo run:android`. The first build takes about 10–20 minutes; cached rebuilds take a few minutes.
  4. The app installs, opens and shows the template "Tab One" screen. For JS-only work afterwards, `npx expo start --dev-client` is enough (no rebuild needed).
  5. `npx tsc --noEmit` and `npx jest` pass.

## Phase 1 — Pure logic + golden tests (no UI)
- [x] `src/lib/money.ts`: `formatFt(n)` with `.` thousands separators; `parseHuf(str)` for "1 059", "1.059", "1059 Ft"
- [x] `src/lib/format.ts`: `formatDailyLog(receipts, { grandTotal })` per SPEC §6
- [x] Golden tests 1, 2 and 3 from SPEC §6 pass byte for byte
- [x] `src/lib/totals.ts`: computedTotal, day totals, sanity-check diff
- [x] `src/lib/receiptSchema.ts`: zod schema mirroring SPEC §5 + tests with valid/invalid fixtures
- [x] `src/lib/normalize.ts`: normalizedKey + store alias application, tested
- How to verify: run `npx tsc --noEmit` and `npx jest`. Both pass. `__tests__/format.test.ts` checks golden tests 1–3 byte for byte, and also checks that the fixture strings match the blocks in `docs/SPEC.md` §6 exactly. No UI in this phase. Started before Phase 0's device item was done (DECISIONS D22).

## Phase 2 — Database
- [x] drizzle schema per SPEC §4, migrations via drizzle-kit, run on app start
- [x] Repository functions: createReceiptWithItems (transaction), updateReceipt, deleteReceipt, listByDateRange, listItems(filters, sort)
- [x] Seed script (dev only) that loads the golden-test data so screens have something to show
- How to verify:
  1. `npx tsc --noEmit` and `npx jest` pass. `__tests__/repository.test.ts` runs the real migrations on an in-memory SQLite (sql.js). It covers create/update/delete, cascades, rollback, date-range and item listing, and runs the golden receipts through the database → `formatDailyLog` → byte-for-byte SPEC §6 output.
  2. On the phone (checked on the OnePlus 7, 2026-11-26): open the app; it starts normally, so the migrations ran. Go to **Tab Two** → "Receipts stored: 0" → **Load sample data** → the count goes to 6 straight away (live query) and the Daily Log for 02/11–13/11/2026 appears → **Clear sample data** → back to 0.
  3. Adding expo-sqlite/expo-crypto needed one native rebuild (`npx expo run:android`, 1m 27s cached). After changing `src/db/schema.ts`, run `npm run db:generate` and commit the new migration.

## Phase 3 — Settings + Gemini client
- [x] (Sync prep, DECISIONS D44) Soft delete: `receipts.deletedAt` + migration; `deleteReceipt` sets it; every list/total query skips deleted rows; tests updated
- [x] Settings screen: API key in expo-secure-store (masked), model name, "Test key" button (tiny text-only request)
- [x] `src/lib/gemini.ts`: build request, fetch with timeout + one retry, parse → zod → typed result; errors as typed results not throws
- [x] Unit tests with mocked fetch: success, malformed JSON, 400, 429, timeout
- How to verify:
  1. `npx tsc --noEmit` and `npx jest` pass (208 tests). Main files: `__tests__/gemini.test.ts` (Test key, error mapping), `__tests__/geminiReceipt.test.ts` (request shape, retry on 429/5xx, no retry on 400/network/timeout, malformed JSON, schema failures, blocked/empty/truncated answers, key never in errors), `__tests__/receiptPrompt.test.ts` (prompt and responseSchema match SPEC §5 exactly) and `__tests__/repository.test.ts` (soft delete).
  2. On the phone (OnePlus 7, 2026-11-28): the native rebuild for `expo-secure-store` installs and launches. The **Settings** tab shows the key field, model `gemini-3.8-flash` and **Test key**. A fake key gives "The Gemini API key was rejected" plus Google's HTTP 400 reason; the real key gives "✓ Key works with gemini-3.8-flash". Save / Replace / Remove work, and a `.env` key (dev builds only, D52) is shown with its own note.
  3. Real receipt check, done from the PC with the `.env` key: a drawn SPAR receipt sent through `extractReceipt` came back fully correct (4 items including 0.792 kg bananas, card 4821, Repont 100 as `points`). The scan screen in Phase 4 is the on-phone end-to-end test.
  4. Soft delete: the phone's database shows migration `0001_soft_delete` applied (`receipts.deleted_at` exists).

## Phase 4 — Scan → Review → Save
- [x] Scanner via react-native-document-scanner-plugin (multi-page) + gallery fallback via expo-image-picker (multi-select = batch queue)
- [x] Compress with expo-image-manipulator; save **the compressed copy** (not the original) in app storage (D45)
- [x] Review screen with editable rows, adjustments, category picker, sanity-check banner, duplicate warning
- [x] Save in a single transaction; Retry and Discard work
- [x] Manual "Add expense" form (kind manual / total_only)
- How to verify:
  1. `npx tsc --noEmit` and `npx jest` pass (258 tests). Main files: `__tests__/scanQueue.test.ts` (queue steps, one job at a time, retry from the right step), `__tests__/reviewDraft.test.ts` (Gemini answer → editable form → validated input, field errors, live sanity check, manual entries), `__tests__/images.test.ts`, `__tests__/dates.test.ts`, and `__tests__/repository.test.ts` (`findDuplicates`, preset receipt id, receipt category).
  2. Native rebuild needed once for the scanner, image picker, image manipulator and file system (`npx expo run:android`, or prebuild + `./gradlew :app:assembleDebug` + `adb install`). The app has no camera or microphone permission.
  3. On the phone (OnePlus 7, 2026-11-28):
     - **Scan tab → Scan receipt** on a real TESCO receipt, then Review and Save. It appears in the Daily Log on Tab Two.
     - **Import from gallery** with several photos: each becomes its own queued receipt. A saved ALDI receipt had 6 items, including 1.312 kg bananas, and its items matched the printed total.
     - **Retry with Gemini** and **Discard** work, and **Add expense** works. Its save uses the same `saveReceipt` code as Review, but no manual entry had been saved on the phone by 2026-11-28.
     - Each saved receipt has one compressed `files/receipts/<id>/page-1.jpg` (~120–170 KB, D45).
  4. The S23 Ultra end-to-end scan (originally planned here) is still to do; it's covered by the Phase 8 two-phone smoke test.

## Phase 5 — Daily Log screen
- [x] Range presets + custom picker
- [x] Monospace selectable output from `formatDailyLog`
- [x] Copy (expo-clipboard) and Share buttons, GRAND TOTAL toggle
- How to verify:
  1. `npx tsc --noEmit` and `npx jest` pass (268 tests). `__tests__/ranges.test.ts` covers the presets (week from Monday, across month, year and leap-year boundaries), backwards custom ranges, the GRAND TOTAL default and range labels. The log text itself is covered by the SPEC §6 golden tests.
  2. Native rebuild needed once for `expo-clipboard` and `@react-native-community/datetimepicker`.
  3. On the phone (OnePlus 7, 2026-11-28), **Daily Log** tab:
     - **This week** shows both saved receipts, with `GRAND TOTAL - 3,839 Ft` switched on by default.
     - **Today** (no receipts) shows "No receipts in this range" and switches GRAND TOTAL off.
     - **Copy** shows "Copied ✓"; **Share** opens the Android share sheet.
     - **Custom** opens the calendar for From / To and filters correctly; **Last month** shows nothing.
     - The log is in Google Sans Code and can be selected.

## Phase 6 — Items tracker + price history
- [x] FlashList of items, sort + filter + search, filtered-total footer
- [x] Price history screen: line chart of unit price over time, cheapest store, last paid
- How to verify:
  1. `npx tsc --noEmit` and `npx jest` pass (276 tests). `__tests__/priceHistory.test.ts` covers unit price (printed, or total ÷ qty), oldest-first points, last paid, cheapest (newest wins a tie), average, mixed pcs/kg, skipping returns, and the footer sum. `__tests__/repository.test.ts` covers the `normalizedKey` filter and `listStores`, both skipping deleted receipts.
  2. Native rebuild needed once for `@shopify/flash-list`, `react-native-svg`, `expo-linear-gradient` (used by the chart) and `react-native-gifted-charts`.
  3. On the phone (OnePlus 7, 2026-11-28):
     - The **Items** tab lists all 9 real items, newest first, with kg lines as `1.312 kg × 489.00 Ft/kg`, and the footer `9 items · 3,789.00 Ft`.
     - **Search**, **sort** (tap again to flip ↑/↓) and **Filters** (date range, stores, categories, Clear all) all work and update the footer total.
     - Tapping "Beans in sauce 420g" opens **Price history**: Last paid / Cheapest cards, average, times bought, total spent, the chart and the purchase list.
     - The sample-data buttons are now at the bottom of Settings (dev builds only).

## Phase 7 — Home + Insights
- [x] Home: month total, today, recent receipts, scan + add buttons
- [x] Insights: 12-month bars, by store, by category, top items, per-card totals
- [x] Receipt detail screen with zoomable image, edit, delete
- How to verify:
  1. `npx tsc --noEmit` and `npx jest` pass (289 tests). `__tests__/insights.test.ts` covers the 12-month list across a year boundary, monthly totals, by store / category / card, the net "Discounts & charges" row (categories add up to the total), and top items with average price. `__tests__/repository.test.ts` covers `getReceipt` (null when deleted) and `listRecent`. `__tests__/reviewDraft.test.ts` checks that a saved receipt goes through the edit form and back unchanged.
  2. One native rebuild was needed: `react-native-gesture-handler` became a direct dependency at Expo's pinned 3.3.0.
  3. On the phone (OnePlus 7, 2026-11-28):
     - **Home** shows the month total (3,839.00 Ft, 2 receipts), today's total, Scan / Add expense and the last 5 receipts.
     - **Insights** shows the 12-month bars (tap a bar or ‹ ›), and by store, category and card for the month; Fruit & Veg 1,481 = 839 + 642.
     - **Receipt detail** (tap a receipt on Home) shows the photo; the full-screen viewer has pinch zoom, drag and double-tap reset.
     - Editing and saving shows up everywhere. Delete removes the receipt from every screen.

## Phase 8 — Backup, polish, release APK
- [x] Excel (.xlsx) export of items and receipts (owner's choice, replaces CSV, D71), JSON backup export/import (round-trip test); import **merges** by id + `updatedAt` (D44)
- [x] Store alias + category editors in Settings (D73)
- [x] Image retention setting: delete receipt images older than Never / 6 months / 1 year; data stays (D46, D74)
- [x] Dark/light theme, empty states, loading and error states everywhere (D75); Settings redesigned as a grouped list (D76)
- [x] App icon + splash (D77)
- [x] _(Deferred by the owner to the end of Phase 8, after the other items)_ Release signing with a local keystore (kept out of git); `cd android && ./gradlew assembleRelease` produces an APK (check the release bundle has no `EXPO_PUBLIC_GEMINI_API_KEY` value, D52)
- [x] _(Deferred by the owner on 2026-11-28 to do later; Phase 9 may start meanwhile)_ Install and smoke-test on **both** S23 Ultra and OnePlus 7 (Android 12). Done so far: the signed release APK is installed on both (debug app uninstalled on the OnePlus after a JSON backup; raw data copy in `~/snapspend-phone-backup-2026-11-28/`), and the same Gemini key is saved on both with **Test key** passing. Checked on both phones on 2026-11-29 with release build `08038f4` (driven over adb, see note 9): import backup, Daily Log copy/share, Excel export, JSON backup, icon/splash. Scanning: the S23 scanned a SPAR receipt on 2026-11-29 and the owner scanned one on the OnePlus the same day (owner-confirmed: read correctly and synced to the other phone).
- [x] `README.md`: setup, run, build APK, where the key goes, backup instructions
- How to verify (so far):
  1. Excel / backup: `__tests__/xlsx.test.ts` (zip parts, sheet names, header / filter / frozen pane, date serials, escaping), `__tests__/exportWorkbook.test.ts` (both sheets' rows), and `__tests__/backup.test.ts` (round trip incl. Daily Log byte-identical; second import changes nothing; newer wins / older loses; deletes travel; local receipts and aliases kept; bad files rejected).
  2. On the phone (OnePlus 7, 2026-11-28): Settings → Backup & export. **Export to Excel** opens the share sheet. The exported file, pulled from the phone and read with LibreOffice, had all 9 items and 2 receipts correct, and the owner opened it on the phone. **Back up (JSON)** produced a valid v1 backup. **Import backup** of that file worked (owner-verified).
  3. Category and store-name editors (D73): `__tests__/lists.test.ts` (default list and alias, add before Other, move, rename and delete carry over to items and receipts and bump `updatedAt`, "Other" protected, usage counts, alias add/edit/remove, renaming saved receipts, name checks) and `__tests__/backup.test.ts` (categories merged on import, including ones only used by items). On the phone (OnePlus 7, 2026-11-28; owner-verified): Settings → Lists → **Categories** and **Store names** both work, including add, move, rename, delete, renaming saved receipts to a new store name, and the edited lists showing up in the pickers and the Items filter. Migration `0003_categories` ran on the phone with no errors.
  4. Photo retention (D74): `__tests__/retention.test.ts` (cutoff by calendar months across year ends, month-end and leap-year clamping, stricter-or-not, stored-value fallback, size text) and `__tests__/lists.test.ts` (receipts with photos before the cutoff, deleted ones included, cutoff day kept; clearing paths keeps items and `updatedAt`). On the phone (OnePlus 7, 2026-11-28; owner-verified): Settings → **Receipt photos** shows the space used. A test expense dated 01/01/2025 with a photo: choosing **1 year** asked to delete 1 receipt's photos; after confirming, the expense kept its details without the photo and the space shown went down.
  5. Theme, error states and Settings (D75, D76): the phone was switched to light mode and every tab plus the pushed screens were checked; the white bands in Settings were fixed; then the phone was put back in dark mode. A deliberate throw in Insights showed the themed "Something went wrong" page, and **Go to Home** recovered. Settings is now grouped rows (Receipt reading, Lists, Data, Developer) opening their own pages: Gemini, Categories, Store names, Receipt photos, Backup & export, Developer tools. Owner-verified on the OnePlus 7, 2026-11-28: every row opens, Test key works, the photo choice shows ✓, and Export to Excel opens the share sheet.
  6. App icon and splash (D77): images come from `python3 scripts/make-icons.py`. On the phone (OnePlus 7, 2026-11-28; owner-approved): after a native rebuild the launcher shows the rainbow-aperture-and-receipt icon on navy, and a cold start shows the mark on a navy circle.
  7. README: every command and screen label in it was checked against the repo (`package.json` scripts, `.env.example`, Settings → Gemini / Backup & export labels, what `src/db/backup.ts` includes). The release-signing part says what happens until the keystore is set up; update it with the signing item.
  8. Release signing (D79): `./gradlew assembleRelease` builds `app-release.apk` (43 MB). `apksigner verify --print-certs` shows `CN=Snap Spend, O=Personal, C=HU`, SHA-256 `4ad8598b…0fdf`. The `.env` Gemini key appears 0 times in the release JS bundle (`expo export:embed --dev false`) and 0 times anywhere in the APK (`grep -a`). The first release build failed because `react-native-gifted-charts` needs `tslib` without declaring it (debug bundles didn't hit it), so `tslib` is now a dependency.

  9. Two-phone smoke test (2026-11-29, release `08038f4` on both). **Export to Excel** and **Back up now** open the share sheet with `snapspend-2026-11-29.xlsx` / `snapspend-backup-2026-11-29.json` on both. **Import backup:** a one-receipt backup file pushed to Downloads and picked through the system file picker gave "Imported: 1 added" on the OnePlus, then "0 added, 0 updated, 1 already up to date" on a second import, and "1 already up to date" on the S23 (sync had already delivered it); the test receipt was then deleted on the S23 and disappeared on the OnePlus. **Daily Log:** Copy shows "Copied ✓" and Share opens the share sheet on both; both logs matched (GRAND TOTAL 12,644 Ft). **Splash:** cold start on the S23 shows the Snap Spend mark on navy (the OnePlus was checked on 2026-11-28).

## Phase 9 — Two-phone cloud sync (DECISIONS D43)
- [x] Decide whether receipt images sync too (needs file storage, not Neon) (D46): **yes, after data sync, via Cloudflare R2** (D80)
- [x] Choose the sync approach (own small API vs. a ready-made SQLite↔Postgres sync service); check current Expo + drizzle support; record in DECISIONS: **own Cloudflare Worker + Neon** (D80)
- [x] Cloudflare account + Worker skeleton in `server/`; Neon project + schema; credentials only as Worker secrets, never in the APK (D80)
- [x] Sign-in so only the owner's phones can sync: **Sign in with Google** (D82): Google Cloud OAuth clients, Worker `/v1/login` verifies the Google ID token against `ALLOWED_EMAILS` and issues a hashed, revocable device token; Settings → Sync sign in / out / signed-in phones
- [x] Background sync of receipts, items, adjustments, store aliases (incl. soft deletes); last write wins by `updatedAt`
- [x] Sync status in Settings (last synced, errors, "Sync now") (D84)
- [x] Photo sync through Cloudflare R2 (D80, D93), after data sync works
- [x] Test with both phones: add, edit and delete on each and confirm both match, including after being offline
- How to verify (so far):
  1. Server logic: `__tests__/syncServer.test.ts` (push/pull, last write wins incl. ties, deletes, cursor, list docs, duplicates in one request, paging, bad requests) and `__tests__/syncAuth.test.ts` (Google login allowed / other account / unverified / bad token / empty allow-list / bad body; only the token hash stored; list and revoke phones; bearer parsing). `cd server && npx tsc --noEmit` passes.
  2. Live (2026-11-28): Worker `https://snapspend-sync.snapspend-sync.workers.dev` deployed with secrets `DATABASE_URL`, `ALLOWED_EMAILS` and var `GOOGLE_CLIENT_ID`. `GET /v1/health` → 200; `/v1/sync` without a token → 401; `/v1/login` with a bad body → 400, with a fake Google token → 401; unknown route → 404. With a temporary token inserted by hash in Neon: push v100 accepted, older v50 stale, newer v200 replaced it, `/v1/devices` listed the phone, `/v1/logout` revoked it and the next sync got 401. Test rows were deleted afterwards (Neon: 0 docs, 0 tokens).
  4. On the phones (2026-11-28/29): release build installed on both; Google sign-in works on both (owner's account), each lists the other under Signed-in phones; Settings shows "Synced just now". Receipt transfer between the phones is **not yet confirmed** (open bug in the handoff).
  5. Two-phone test (2026-11-29, release build `08038f4` on both, driven over adb): a receipt deleted on the OnePlus (the misdated Tesco 30/10/2020) disappeared on the S23 (Items 30 → 26). **Add:** a manual expense added on the S23 appeared on the OnePlus, and one added on the OnePlus appeared on the S23. **Edit:** 111 → 222 on the S23 reached the OnePlus; 333 → 555 on the OnePlus reached the S23. **Offline:** with Snap Spend's network blocked on the S23 (`cmd connectivity set-package-networking-enabled false` + `set-chain3-enabled true`), an edit to 333 stayed local, Settings showed "Problem: No connection to the sync server.", the OnePlus kept 222; after unblocking, 333 arrived on the OnePlus. **Delete:** deleted on the S23 → gone on the OnePlus, and the reverse. Both Daily Logs matched byte for byte at each step (GRAND TOTAL 13,199 Ft, then 12,644 Ft after removing the test entries).
  6. 30-second check (D92, release `227a0e1` on both, 2026-11-29): with Snap Spend left open in the front on the OnePlus, an expense saved on the S23 showed up there after 37 s and its delete after 30 s, with no app switching. Daily Log back to GRAND TOTAL 12,644 Ft.
  7. Photo sync (D93, 2026-11-29): `__tests__/photoSync.test.ts` (keys and path checks, page order, name merging, upload/download planning incl. deleted receipts and the retention cutoff, the Worker's photo handler: JPEG only, 5 MB limit, bad keys, 404; names kept through edits and old backups; the 0005 migration backfill on a pre-migration database; two phones: A uploads, B downloads, nothing re-uploaded or pushed back, photos not on the server yet are reported and fetched later, per-run limit) and `__tests__/syncApi.test.ts` (photo PUT/GET, 404 → null, 401, errors). Live: R2 enabled on the owner's account (free plan), bucket `snapspend-photos` created, Worker deployed with the `PHOTOS` binding; `/v1/photos/...` without a token → 401. Release build `eb4ce71` installed on the OnePlus: on its first sync it uploaded the photos of its 7 receipts (R2 shows 7 receipt folders); one object fetched back with `wrangler r2 object get` is a valid 606×1600 JPEG (117 KB); Settings shows "Synced just now" with no problem. Then the S23 got the same build: on its first sync it uploaded its own photos and downloaded the OnePlus ones; all 7 OnePlus receipts showed "Receipt page 1" on the S23, and the S23-scanned SPAR 24/11 receipt showed its photo on the OnePlus. **New receipt:** a test expense with a photo saved on the S23 appeared on the OnePlus with its photo; it was then deleted (S23 back to 3,802 Ft today) and the test image removed from the S23.
  3. Google Cloud project `snapspend-516122`: consent screen (External, Testing, owner as test user), Web client and release Android client (D82). Real Google sign-in is checked once the app side exists.

## Backlog (not scheduled)
- [ ] Save Google Wallet tap-to-pay notifications as expenses: save immediately, merge with the receipt when scanned, always ask before merging; "Attach receipt" action and "Needs receipt" filter. Full agreed design in **DECISIONS D78**. Owner wants this **last**, after everything else. Get real Hungarian Wallet notification samples first.
  - Built 2026-11-29 (D94): native listener `modules/wallet-listener`, parser and matching in `src/lib/wallet.ts`, database side in `src/db/wallet.ts`, Settings → Google Wallet, Home banner, Attach receipt, match prompts on Review. Tests: `__tests__/wallet.test.ts` (32: real Tesco sample, Hungarian layout, other currencies, refunds, store names from descriptors and aliases, ±1 day matching, save once even after delete, link to a scanned receipt, never guess between two, attach keeps payment time and link).
  - On the OnePlus (release `a10f12c` + lazy scanner fix): notification access granted over adb (`cmd notification allow_listener`); the live Wallet notification (TESCO 44081 O:NKISZOLG, HUF 958.00) was queued by the listener and linked to the already-scanned Tesco 28/11 receipt (958 Ft), which now shows "Paid with Google Wallet"; nothing was added twice and Needs receipt is empty.
  - Still to see with the next real tap-to-pay: a payment without a receipt appears as a Wallet expense and in Needs receipt, then Attach receipt / the Review prompt merges the scan into it.
- [ ] Other AI providers for receipt reading (OpenRouter / OpenCode → DeepSeek, GLM, Kimi…), selectable in Settings; Gemini stays the default (DECISIONS O3)
  - Built 2026-11-29 (D95): `src/lib/openrouter.ts`, `src/lib/receiptReader.ts`, provider + OpenRouter settings in `src/hooks/useGeminiSettings.ts` and `app/settings/gemini.tsx` (renamed in D96). Tests: `__tests__/openrouter.test.ts` (21). To tick: the owner adds an OpenRouter key and a real receipt is read with a non-Gemini model on the phone.
- [ ] LLM API settings: a drop-down of providers (Gemini, OpenAI, Anthropic, OpenCode Zen, OpenRouter, Ollama), each with its own API key and a drop-down of current models; setting renamed "LLM API" (DECISIONS D96)
  - Built 2026-11-29: `src/lib/llmProviders.ts` (catalogue, checked against the live model lists), `src/lib/chatCompletions.ts` (shared chat-completions client), `src/lib/anthropic.ts` (Messages API), `src/lib/receiptReader.ts` (routing), `src/hooks/useLlmSettings.ts`, `src/components/Dropdown.tsx`, `app/settings/llm.tsx`. Tests: `__tests__/llmProviders.test.ts` (19). To tick: the owner checks the screen on the phone, then a receipt is read through one non-Gemini provider with a real key.

- [ ] **From Cloud and a read-later Inbox** (D114). Step 1, From Cloud inside "Receipt available" on a Wallet payment, is done: checked by the owner on the OnePlus and released in `v2026.12.09.5` (2026-12-09). Step 2: the Inbox (Scan receipt, then Read later; synced; its photos shown in From Cloud and read by the LLM when picked).

### Owner's ideas for later (added 2026-11-29, not started)
- [x] **In-app popups, calendar and time picker** (owner's request 2026-12-01, D97): every Android `Alert` (13 places) is now a centered card (`showAlert`, `src/components/dialogs`), the Android date picker (Home, Daily Log, Items) is an in-app calendar (Monday first, dots on days with expenses on Home, month grid from the title), plus a time picker. `@react-native-community/datetimepicker` removed. Checked on the OnePlus: popup (Import backup, Back closes it), calendar on Home (Nov dots, picking 24/11 opened that day), time picker.
Work on these one at a time, in any order the owner picks. Each needs a short design agreed with the owner before building, then a DECISIONS entry.
- [ ] **Cash wallet** (planned 2026-12-22, D135; the owner likes it, not now). A card named "Cash wallet" in the stack, one per currency, for cash in the pocket. Expenses marked as cash lower it instead of the default card. Comes with **Paid with** on Add expense and **Move money** (for example an ATM withdrawal: lowers the bank card, raises the wallet, isn't spending). Scanned receipts already store `paymentMethod`.
- [x] **"Payment without a receipt" notification.** (built 2026-12-26, D153) When a Google Wallet payment is saved and no receipt is attached (forgotten or not scanned), Snap Spend posts its own Android notification, e.g. "958 Ft at Tesco was paid but has no receipt yet". Tapping it opens the app straight on that payment (the Wallet expense with **Attach receipt** / **From gallery**). To decide: how long to wait before notifying (straight away, or after an hour / end of day), one notification per payment or one summary, and a Settings switch. Needs a notifications library (e.g. `expo-notifications`, native rebuild) and a deep link to the expense; works best together with "Wallet listener writes straight to the database" (handoff idea 4), so it fires without opening the app.
- [ ] **Daily total at 23:30.** Every day at 23:30 a notification with that day's total spend, also when it is 0 Ft (e.g. "Today: 3,000 Ft on 2 receipts" / "Today: 0 Ft"). Tapping it opens Home on today (or the Daily Log). To decide: the exact wording, whether to list stores, and a Settings switch and time. Needs a daily scheduled job that reads the database at 23:30 (a scheduled local notification can't hold the total in advance), e.g. a background task or an exact alarm (Android 12+ exact-alarm permission on the OnePlus).
  - Built 2026-12-01 (D98): native module `modules/daily-total` (exact alarm in steps, because OxygenOS delays exact alarms by up to 1 h; receiver reads the database and posts "Today's total expense is 3,540 Ft"; re-set after reboot/update), sound "ka-ching" (`res/raw/snapspend_ka_ching.wav`, made by `modules/daily-total/tools/make_tone.py`), Settings → Notifications → Daily total (switch, time, Send a test now), tap opens Home on that day (`?day=`). The balance line waits for the Main balance idea.
  - On the OnePlus (release build): test alarms at 15:30 (posted 15:30:11) and 15:45 (three steps, posted 15:45:17) with the app in the background; tapping opened Home on today; total 1,158 Ft matched Home. Reset to 23:30.
  - To tick: the owner gets the real 23:30 notification (with the ka-ching) tonight.
- [x] **Main balance.** Built 2026-12-01 (D105, D106): balance on top of Home, Set balance / Add money, synced and in backups; Neon constraint updated and Worker deployed the same day. Enter the current account balance; every expense lowers it, so the app shows what is left alongside what was spent. To decide: one balance or several (card / cash), adding income or top-ups (salary, transfers), correcting it to match the bank, whether Wallet payments and manual expenses both count, and where it shows (Home card, Insights). Data model change: money stays integer forints; must sync between the phones (syncProtocol) and be in backups.
  - Built 2026-12-01 (D105): one balance in Ft, Set balance / Add money, Home card, 23:30 notification line, synced and backed up. Not installed yet: see the handoff steps. A second EUR account with a Home toggle is for later.
- [ ] **UI refresh.** Make the app look more modern and appealing: colours and theme, Home cards, charts, spacing, icons, animations, empty states. Start from screenshots of every screen and agree a direction with the owner first (keep SPEC §7 accessibility, no em dashes in app text).
  - Started 2026-12-01 (D107): the owner chose a banking-app style (screenshot `SS01.jpeg`, kept out of git). **Home done:** colour band with the balance, month pill, four round buttons (`src/components/HomeHero.tsx`), in release `v2026.12.01.4`. **Next:** carry the style to Daily Log, Items, Insights, Settings, the expense and balance screens, and the tab bar; show the owner each one on the OnePlus first.
- [x] **Latest APK on GitHub.** Publish each release APK on GitHub (a GitHub Release per version, with the APK attached), so the owner can download and install it on any phone without a cable or adb. To decide: build it locally and upload with `gh release create`, or build it in GitHub Actions (then the release keystore and its passwords become repository secrets). Note: the repo's visibility decides who can download it; the APK contains no API keys (keys are entered in Settings; the `.env` key is dev-builds only, D52), but check again before publishing.
  - Done 2026-12-01: built here (`cd android && ./gradlew :app:assembleRelease`) and published with `gh release create v<date> <apk> --target main`; first release `v2026.12.01` (https://github.com/Ridzzz0Alam/snapspend/releases). The owner made the repo private the same day, so downloading needs a signed-in GitHub account with access (README "Install on a phone"); the APK holds no keys (checked: the `.env` Gemini key is not in the release bundle, D52). Building in GitHub Actions instead stays with the CI/CD idea.
- [ ] **Docker.** A Docker image with the full Android build setup (JDK 17, Android SDK, Node) so the APK can be built the same way on any machine or in CI, without the manual setup in the handoff (D51). The phone app itself can't run in Docker; the sync Worker already runs on Cloudflare. To decide: whether the Worker also gets a local Docker setup for testing.
- [ ] **CI/CD (for a possible Play Store release later).** GitHub Actions: on every push run `tsc`, ESLint and Jest; on a version tag build a signed release (APK for GitHub, AAB for the Play Store) and attach it to a GitHub Release; later, upload to a Play Store internal-testing track. Before a store release: app id, privacy policy, Google sign-in release client for the Play signing key, store listing. Ties in with the two items above.
- [ ] **Expenses that aren't shop purchases.** Besides receipts from shops, record other spending: online purchases (Google Play, API credits and subscriptions such as Gemini or OpenRouter), transport (student bus and train passes, single tickets), money sent home (remittances), and more (rent, bills, fees). Today "Add expense" only takes a store name, an amount and one of the 13 grocery-style categories (`src/lib/categories.ts`, with "Phone & Top-ups" as the only non-shop one). To decide with the owner:
  - **Categories to add**, e.g. Transport & Passes, Online & Subscriptions, Remittances & Transfers, Rent & Bills, Education, Fees. Existing categories and old receipts stay as they are.
  - **What to ask for each type**, e.g. who received the money for a remittance, the transfer fee and exchange rate, or a pass's valid-from and valid-to dates. Also whether a monthly pass or subscription repeats automatically.
  - **Remittances in the totals:** count them as spending in the day and month totals, or show them separately, so groceries vs. money sent home stays clear. This ties in with "Main balance" above.
  - **The Daily Log:** how these lines look (SPEC §6 is a byte-exact contract, so any new line format needs new golden tests first).
  - **Insights:** a split between shopping and other spending.
  - **Receipts by photo:** whether a photo or screenshot can be read (a Google Play email, a MÁV/Volán ticket, a transfer confirmation), with the LLM prompt (SPEC §5) learning these kinds.
  - Also check how Google Wallet payments for online purchases and transport look in the notification, so they get the right category automatically.
  - Built 2026-12-09 (D113): eight new categories; Add expense switch Expense / Transfer / Pass; transfers (recipient, sent, fee, received + currency) lower the balance but stay out of spending, Daily Log and Insights, with a Transfers screen from Home; passes with valid days and a 23:30 reminder the evening before they end. Migration `0009_non_shop`, tests `__tests__/nonShop.test.ts`. Checked by the owner on the OnePlus and released in `v2026.12.09.4`; the Worker is deployed. Still open from the list above: what a transfer looks like in Google Wallet, reading transfer/ticket screenshots with the LLM, an Insights split.
