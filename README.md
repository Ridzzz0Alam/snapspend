<div align="center">

<img src="docs/logo.png" alt="Snap Spend logo" width="120" />

# Snap Spend

**A native Android expense tracker that reads your paper receipts with AI.**

Scan a receipt and let AI pull out every item. Check the result and save it in seconds.

![Kotlin](https://img.shields.io/badge/Kotlin-2.4-7F52FF?logo=kotlin&logoColor=white)
![Jetpack Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4?logo=jetpackcompose&logoColor=white)
![Android](https://img.shields.io/badge/Android-7.0%2B-34A853?logo=android&logoColor=white)
[![Release](https://img.shields.io/github/v/release/Ridzzz0Alam/snapspend?color=FACC15)](https://github.com/Ridzzz0Alam/snapspend/releases/latest)

<img src="docs/media/banner.png" alt="Snap Spend screens showing analytics, daily expenses, Home and cards in dark and light mode" width="100%" />

**[Download the latest APK](https://github.com/Ridzzz0Alam/snapspend/releases/latest)** &nbsp; | &nbsp; **[Watch the demo video](docs/media/demo.mp4)**

</div>

## What is Snap Spend

Snap Spend is a personal Android app for tracking everyday spending without typing out every line from a receipt. Point your camera at a grocery or shop receipt and the app crops it and sends it to an AI model of your choice. Every product with its size and price comes back translated to English and ready to review.

All your data stays on your phone and works offline. There is no account required and no tracking. It was built around daily shopping in Hungary (HUF) and also handles expenses and cards in EUR and USD.

## Demo

<div align="center">

<a href="docs/media/demo.mp4"><img src="docs/media/demo.gif" alt="Walkthrough of Snap Spend showing Home, an expense, cards, analytics, Daily Log and notifications" width="280" /></a>

</div>

## Features

### AI receipt scanning
Capture single or multi-page receipts with the ML Kit document scanner or pick several photos from your gallery to scan in a batch. The AI reads the store and date plus every line item with its size and price. Hungarian product names are translated into plain English while discounts and bottle deposits stay separate. Before anything is saved you see a review screen that checks the math against the printed total and warns about duplicates.

### Flexible AI providers
Google Gemini is built in as the default with an automatic fallback model when a request is slow or busy. You can also connect OpenAI, Anthropic, OpenCode Zen, OpenRouter or Ollama (cloud or local) from Settings.

### Google Wallet auto-import
Enable notification access to log tap-to-pay payments from Google Wallet automatically in HUF, EUR or USD. Scanning the paper receipt links it to the matching payment. If a payment has no receipt after 10 minutes you get a reminder even when the app is closed.

### Cards and balances
Give each card its own balance and currency and see everything combined in one main balance on Home. You can add or reorder cards and inspect a full history of money added and spent. Cards can be styled with bank designs, custom colors or a photo with private details covered.

### Manual expenses, transfers and passes
Log quick cash buys or card slips that do not list individual items. Record money transfers separately so they lower your balance without inflating your monthly spending. Save transport passes with valid dates and get a reminder the evening before they expire.

### Analytics and price history
Track spending across the past 12 months or day by day within a single month. View totals by category, store or card and browse your most bought products. Search any item by its English or original receipt name and tap it to see its price history and cheapest store.

### Daily Log and nightly summary
Turn any date range into a clean plain text Daily Log ready to copy or share with one tap. Turn on the optional daily notification to see today's stores, your monthly spend and your remaining balance at your chosen time.

### Local storage, exports and optional sync
Your data lives on your phone and works offline in light or dark mode. You can export to Excel (`.xlsx`) with dedicated sheets for Items, Receipts, EUR/USD expenses and transfers or save a JSON backup anytime. Old receipt photos can be auto-deleted on a schedule without touching your saved receipts. Optional multi-device sync lets you link multiple phones using your own Cloudflare Worker.

## Screenshots

All screenshots were taken on a OnePlus 7 using sample data.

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

1. Download the APK from the [latest release](https://github.com/Ridzzz0Alam/snapspend/releases/latest) on your phone. It requires Android 7.0 or newer and a 64-bit ARM device.
2. Open the downloaded file and allow the install when Android prompts you. Future updates install over the existing app and keep all your data.
3. Open **Settings > LLM API** and add an API key to enable receipt scanning. You can get a free Gemini key from [Google AI Studio](https://aistudio.google.com).

To import tap-to-pay purchases turn on notification access under **Settings > Google Wallet**.

To back up your data open **Settings > Backup & export**. Receipt photos are not included in JSON backup files.

## How it works

```mermaid
flowchart LR
    receipt["Receipt photo"] --> ai["AI model"]
    ai --> check["You check it"]
    wallet["Google Wallet<br/>payment"] --> db
    check --> db[("Saved on<br/>the phone")]
    db --> views["Home, Analytics<br/>Daily Log, Items"]
    db <-.->|"optional sync"| server["Cloudflare Worker<br/>Neon Postgres + R2"]
```

Cloud sync is restricted to the owner's Google account. If you want sync across your own devices you can deploy your own copy of the `server/` directory.

## Project structure

```text
kotlin-app/core/   Pure Kotlin logic for money, Daily Log, AI clients, totals, sync and exports
kotlin-app/app/    Android app built with Jetpack Compose, Room, DataStore and WorkManager
server/            Optional TypeScript sync API for Cloudflare Workers, Neon Postgres and R2
scripts/           Helper scripts for generating app icons and notification sounds
docs/              Product spec, architecture decisions and development guide
```

## Tech stack

| Area | Built with |
|---|---|
| Android app | Kotlin, Jetpack Compose, Room, DataStore, WorkManager |
| Receipt capture | ML Kit document scanner with Gemini or another AI provider |
| Sync server | TypeScript on Cloudflare Workers, Neon Postgres, Cloudflare R2 |
| Testing | JUnit, Robolectric, Vitest |

## Build from source

You need JDK 17 and the Android SDK (platform 37). Node 24 is only needed if you work on the sync server.

Install a preview build alongside the main app on a connected phone.

```sh
cd kotlin-app && ./gradlew :app:installPreview
```

Run the Android tests and lint checks.

```sh
cd kotlin-app && ./gradlew :core:test :app:testDebugUnitTest :app:lintDebug ktlintCheck
```

Run the sync server checks.

```sh
cd server && npm install && npm run typecheck && npm test
```

See [Development](docs/DEVELOPMENT.md) for signing, wireless debugging and release steps.

## More docs

[Changelog](CHANGELOG.md) | [Development](docs/DEVELOPMENT.md) | [Specification](docs/SPEC.md) | [Decisions](docs/DECISIONS.md)

Made by **[Ridzzz0Alam](https://github.com/Ridzzz0Alam)**.
