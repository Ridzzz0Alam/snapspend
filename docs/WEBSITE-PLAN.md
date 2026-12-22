# Snap Spend Website: Plan

A private finance dashboard in the browser, showing the expenses you save on your phone.
You sign in with the same Google account, and it looks like the app.

Written 2026-12-22. Nothing is built yet.

## 1. How it works

```
Phone app  -- sync (exists) -->  Cloudflare Worker  -->  Neon database + R2 photos
                                        ^
Website    -- Google sign-in, read -----+
```

- The phone doesn't connect to the website directly. Both use the sync server you already have.
- You save an expense on the phone, the phone syncs, and the website shows it. An open page checks for news
  every 30 seconds and when you return to the tab.
- The phone can be off: the website shows everything up to its last sync.
- **The Android app needs no changes** for version 1.

### Already there

| Piece | Where |
|---|---|
| All receipts, items, balances, cards, categories and store names | Neon, table `sync_docs` |
| Receipt photos | R2, `GET /v1/photos/...` |
| Google sign-in check, limited to your email (`ALLOWED_EMAILS`) | `server/src/auth.ts` |
| Google "Web" client ID | already used by the Worker |
| Document formats in TypeScript (zod) | `server/src/shared/` |
| Money, totals, Insights, Daily Log, calendar and theme code in TypeScript, with tests | git history, `4f514e5^`, in `src/lib/` and `__tests__/` |

The last row is from the old React Native app, so much of the website's logic can be restored instead of rewritten.
It must be compared with today's Kotlin code first. Balances per card (D130 to D145) are newer and must be ported.

## 2. Scope

**Version 1: view only.** The website can't change or delete anything, so a mistake there can't damage your data.

**Later, if you want it (phase 7):** add and edit expenses, and add money, from the website.

**Not planned:** receipt scanning, Google Wallet import, AI keys, bank connections, other users.

## 3. Screens

The names and content match the app. A computer gets a menu on the left and several columns; a phone-sized window
gets the app's bottom tabs.

| Page | Content |
|---|---|
| **Sign in** | App name, icon, Google button |
| **Home (dashboard)** | Main balance card, month switcher, month and today totals, Top Categories, day list, spending chart, cards |
| **Expense** | Opens beside the list: items, discounts and charges, totals, note, receipt photo with zoom |
| **Cards** | Card stack, balance per card, breakdown, money records |
| **Daily Log** | Date range, exact text from SPEC §6, Copy, Grand total switch |
| **Insights** | Total expenses, Spending mix (pie or bar), by store, category and card, Most bought |
| **Items** | Table with search, filters, sorting and filtered total; price history per item |
| **Transfers** | Per month, separate from spending |
| **Settings** | Account, last update, light / dark / system, Excel download, sign out |

Home on a computer:

```
+-----------+--------------------------------------------------+
| Snap Spend|  Main balance            |  Spending mix         |
|           |  123,456 Ft              |  (chart)              |
| Home      |  < Dec 2026 >            |                       |
| Daily Log +--------------------------+-----------------------+
| Insights  |  This month | Today      |  Top Categories       |
| Items     +--------------------------+-----------------------+
| Cards     |  Days                    |  Selected expense     |
| Transfers |  22/12/2026     5,244 Ft |  items, total, photo  |
| Settings  |  21/12/2026     3,100 Ft |                       |
+-----------+--------------------------------------------------+
```

### Look

- Copy the values from `Themes.kt` and `Colors.kt`; no new colours.

| | Light | Dark |
|---|---|---|
| Page | `#F7F5EE` | `#090908` |
| Card | `#FFFFFF` | `#141311` |
| Text | `#15130F` | `#F7F4EC` |
| Main button | `#15130F` | `#FACC15` |
| Balance card | `#F5B800` to `#DC9900` | `#231F16` to `#14120D`, gold rim |

- Fonts: Inter, and Google Sans Code for the Daily Log. Icons: Material Symbols. All served by our own site.
- The same category icons and store badges as the app.
- Same wording as the app, "expense" for saved spending, and no em dashes.
- Keyboard use, visible focus, and readable at 200% zoom.

## 4. Technology

| Part | Choice | Why |
|---|---|---|
| Website | TypeScript, React, Vite, in a new folder `web/` | A private dashboard needs no server-rendered pages |
| Routing | React Router | Links and the Back button work per page |
| Styling | CSS variables and CSS modules | The app's palette carries over directly |
| Charts | Own SVG components | Match the app's charts |
| Data checks | zod, from `server/src/shared/` | One format for phone, server and website |
| Tests | Vitest and Playwright | Vitest is already used in `server/` |
| Hosting | The existing Cloudflare Worker, as static assets | One address, one deploy, no cross-site access needed |

The address would be `https://snapspend-sync.snapspend-sync.workers.dev`. An own domain can come later.

```
web/
  src/api/         sign-in, loading and updating
  src/lib/         money, totals, insights, balance, daily log (pure, tested)
  src/components/  cards, charts, lists, dialogs
  src/pages/       one per screen
  src/theme/       colours, fonts
  test/
```

## 5. Server changes

New routes in `server/`; the phone's routes stay the same.

| Route | Does |
|---|---|
| `POST /v1/web/login` | Checks the Google sign-in and email, sets the session cookie |
| `GET /v1/web/me` | Says who is signed in |
| `GET /v1/web/changes?cursor=N` | Documents after `N`, at most 200 per call |
| `GET /v1/web/photos/<id>/page-N.jpg` | A receipt photo |
| `POST /v1/web/logout` | Ends this session |

- `sync_tokens` gains `scope` (`phone` or `web`, default `phone`) and `expires_at` (empty for phones). This SQL runs
  once in Neon **before** the deploy; the phones' sign-ins keep working.
- A web session works only on `/v1/web/` routes, so it can't call `/v1/sync` and write. The reverse also holds.
- `changes` leaves out `rawGeminiJson`, which the website doesn't need.
- `wrangler.jsonc` serves `web/dist` as a single-page app, with `/v1/*` always going to the Worker.

## 6. Security

This page shows your finances on a public address, so these are required:

- Only emails in `ALLOWED_EMAILS` get in, checked on the server.
- The session is an `HttpOnly`, `Secure`, `SameSite=Strict` cookie that page scripts can't read. Only its hash is
  stored. It ends after 30 days.
- `POST` routes also check that the request comes from our own site.
- A strict Content Security Policy that allows only our site and Google sign-in; no analytics, no outside scripts.
- Expenses stay in the page's memory and are not written to the browser's storage. Signing out clears them.
- Private answers are sent with `no-store`, and search engines are told not to index the site.
- The website appears in the phone's list of signed-in devices as, for example, "Website, Chrome on Linux", and can
  be signed out from there.
- The database address stays a Worker secret and never reaches the browser.

**You do once:** add the website address and `http://localhost:5173` to the Web client's authorised JavaScript
origins in Google Cloud. Local development also needs `http://localhost`.

## 7. Rules the numbers must follow

The website must show the same totals as the phone:

- Money is a whole number: forints for HUF, cents for EUR and USD. Never converted or added together.
- A scanned expense counts its items minus discounts plus charges; other kinds count the printed total.
- Points are shown but don't lower the total.
- Transfers lower a balance but aren't spending.
- Deleted expenses are left out.
- Older documents can miss fields: no currency means HUF, no card on a balance entry means Erste.
- An expense belongs to the card with its last 4 digits, otherwise to the default card at that time.
- Days and balance times use `Europe/Budapest`, also when the browser is elsewhere.
- Insights, Items and the Excel file cover HUF only, as in the app; Home and Daily Log show every currency.

**How we prove it:** shared test files with made-up expenses are run by both the Kotlin and the TypeScript tests, and
must give the same results. The three Daily Log golden tests from SPEC §6 must match byte for byte.

**Will differ from the phone:** card photos and your own card order stay on the phone, so the website shows drawn
cards in the standard order. Changes not yet synced don't show.

## 8. Phases

One at a time; each ends with passing tests and your check.

**Phase 0: Agree and prepare**
- [ ] Answer the questions in section 10
- [ ] Commit or set aside the changes now open in the repo
- [ ] Record the website in `docs/DECISIONS.md` and `docs/SPEC.md`; add `web/` to `CLAUDE.md`

**Phase 1: Server**
- [ ] Web login, session, changes, photo and logout routes
- [ ] SQL for `scope` and `expires_at`
- [ ] Tests: wrong email, expired session, web session refused on `/v1/sync`, phone sign-in unchanged
- Done when: all server tests pass locally, old ones included

**Phase 2: Website base**
- [ ] `web/` project, theme, fonts, icons, menu, light and dark
- [ ] Google sign-in, loading all data, updating every 30 seconds, sign out
- [ ] Clear messages for offline, signed out and no data
- Done when: you sign in locally and see your latest expense

**Phase 3: Logic**
- [ ] Restore money, dates, totals, Insights, calendar and Daily Log code, compared with the Kotlin code
- [ ] Port card balances, main balance and money records
- [ ] Shared tests and golden tests
- Done when: both languages give the same results

**Phase 4: Dashboard**
- [ ] Home, expense details with photo, Cards
- Done when: balance, month total and today's total match your phone

**Phase 5: The other pages**
- [ ] Daily Log, Insights, Items with price history, Transfers, Settings, Excel download

**Phase 6: Check and go live**
- [ ] Security check of section 6, keyboard and small-window check
- [ ] Try it with 5,000 made-up items; add paging or a table that draws only visible rows if it is slow
- [ ] Run the SQL, then deploy, **after you say yes**
- [ ] Check that phone sync still works, and compare one full month with the phone
- Going back: deploy the previous Worker version. The added columns can stay.

**Phase 7: Editing (optional, own decision)**
- [ ] Add and edit expenses, add money, change categories
- [ ] Newest change wins, as between phones; an edit based on an outdated version is refused with a message
- [ ] Only then does a web session get permission to write

## 9. Risks

| Risk | Answer |
|---|---|
| Totals differ between website and phone | Shared tests; compare a real month before going live |
| The deploy breaks phone sync | Phone routes unchanged; old tests must pass; previous version ready |
| Someone finds the address | They see only the sign-in page |
| The document format changes in the app | Website and server share the same zod files and deploy together |
| The S23 on 2.3.2 shows another balance | Known; the website follows the newer 2.4.0 rules |

## 10. Questions for you

1. **View only first?** Recommended: yes, editing later as phase 7.
2. **Address:** the free `workers.dev` address (recommended to start), or your own domain?
3. **Stay signed in for 30 days?** Recommended for your own computer; shorter if you use shared ones.
4. **Receipt photos on the website?** Recommended: yes. They can show private details, but only after sign-in.
