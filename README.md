<div align="center">

<img src="docs/logo.png" alt="Snap Spend logo" width="120" />

# Snap Spend

**An Android expense tracker that reads your receipts.**

Scan a receipt, let AI read every item, check it and save it.

![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)
![Android](https://img.shields.io/badge/Android-7.0%2B-34A853?logo=android&logoColor=white)
[![Release](https://img.shields.io/github/v/release/Ridzzz0Alam/snapspend?color=FACC15)](https://github.com/Ridzzz0Alam/snapspend/releases/latest)

<img src="docs/media/banner.png" alt="Snap Spend screens: analytics, a day's expenses, Home, the cards and Home in light mode" width="100%" />

**[Download the latest APK](https://github.com/Ridzzz0Alam/snapspend/releases/latest)** &nbsp; | &nbsp; **[Watch the demo video](docs/media/demo.mp4)**

</div>

## Demo

<div align="center">

<a href="docs/media/demo.mp4"><img src="docs/media/demo.gif" alt="A tour of Snap Spend: Home, an expense, cards, analytics, Daily Log and notifications" width="280" /></a>

</div>

## Features

- **Scan receipts:** AI reads the store, items, sizes and prices.
- **Google Wallet:** payments come in by themselves, with a reminder when the receipt is missing.
- **Cards:** each has its own balance, in Ft, EUR or USD.
- **Analytics:** spending by category and store.
- **Daily Log:** your days as plain text to copy or share.
- **Items:** find anything you ever bought and what it cost.
- **Your data:** saved on the phone, with backup, Excel export and optional sync.

## Screenshots

> Taken on a OnePlus 7 with made-up expenses.

| Home | A day | An expense | Home (light) |
|:---:|:---:|:---:|:---:|
| <img src="docs/media/home.png" width="200" /> | <img src="docs/media/day.png" width="200" /> | <img src="docs/media/expense.png" width="200" /> | <img src="docs/media/home-light.png" width="200" /> |

| Analytics | By category | Daily Log | Items |
|:---:|:---:|:---:|:---:|
| <img src="docs/media/analytics.png" width="200" /> | <img src="docs/media/categories.png" width="200" /> | <img src="docs/media/daily-log.png" width="200" /> | <img src="docs/media/items.png" width="200" /> |

| Cards | All cards | Missing receipts | Add |
|:---:|:---:|:---:|:---:|
| <img src="docs/media/cards.png" width="200" /> | <img src="docs/media/all-cards.png" width="200" /> | <img src="docs/media/notifications.png" width="200" /> | <img src="docs/media/add.png" width="200" /> |

## Install

1. On the phone, download the APK from the [latest release](https://github.com/Ridzzz0Alam/snapspend/releases/latest). It needs Android 7.0 or newer and a 64-bit ARM phone.
2. Open it and allow the install when Android asks. Updates install over the old version and keep your data.
3. To scan receipts, add your own Gemini API key from [Google AI Studio](https://aistudio.google.com) in **Settings → LLM API**.

For Google Wallet payments, turn on notification access in **Settings → Google Wallet**.

Back up now and then in **Settings → Backup & export**. Receipt photos aren't part of the backup file.

## How it works

```mermaid
flowchart LR
    receipt["Receipt photo"] --> ai["AI model"]
    ai --> check["You check it"]
    wallet["Google Wallet<br/>payment"] --> db
    check --> db[("Saved on<br/>the phone")]
    db --> views["Home, Analytics,<br/>Daily Log, Items"]
    db <-.->|"optional sync"| server["Cloudflare Worker<br/>Neon Postgres, R2"]
```

Sync only accepts the owner's Google account. To use it yourself, host your own copy of `server/`.

## Tech stack

| Area | Choice |
|---|---|
| App | Kotlin, Jetpack Compose, Room, DataStore, WorkManager |
| Receipts | ML Kit document scanner, Gemini or another AI provider |
| Sync server | TypeScript on Cloudflare Workers, Neon Postgres, R2 |
| Tests | JUnit, Robolectric, Vitest |

## More

[Changelog](CHANGELOG.md) | [Development](docs/DEVELOPMENT.md) | [Specification](docs/SPEC.md) | [Decisions](docs/DECISIONS.md)

Made by **[Ridzzz0Alam](https://github.com/Ridzzz0Alam)**.
