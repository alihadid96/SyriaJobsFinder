# SyriaJobs Finder · باحث وظائف سوريا

A search-only Android app that brings the latest vacancies relevant to Syrians — UN agencies, international and Syrian NGOs, public Telegram channels and job websites — into one fast, bilingual (Arabic/English) search. No registration, no login, no accounts.

## Install
Download **SyriaJobsFinder.apk** from the latest [release](../../releases/latest) and open it on your phone (allow "install unknown apps" once).

## What's inside
| | |
|---|---|
| `app/` | Android app — Kotlin, Jetpack Compose, Material 3, Room offline cache, WorkManager background sync, Arabic RTL / English |
| `collector/` | Collection engine (Python) — connectors, AR/EN extraction, classification, duplicate detection, deadline status |
| `collector/sources.yml` | **Admin: add or remove sources** (Telegram channels, websites) — edit on GitHub, no code change |
| `collector/overrides.yml` | **Admin: fix a listing**, hide an ad, merge/split duplicates |
| `shared/taxonomy.json` | Categories, Arabic/English keywords, synonyms, governorates — used by both the app and the collector |
| `docs/` | Architecture, data model, API, PostgreSQL schema, roadmap |

## How it runs
* **Collect jobs** workflow — every 15 minutes, collects from all enabled sources and publishes the feed to the `data` branch. Each run's summary page shows the admin analytics (jobs by category/source, errors, success rate).
* **Build APK** workflow — on every app change: unit tests → APK → test on an Android emulator → GitHub Release.
* User reports from the app arrive as GitHub Issues labelled `report`.

## Optional secrets (Settings → Secrets and variables → Actions)
* `RELIEFWEB_APPNAME` — free appname from https://apidoc.reliefweb.int for richer UN/NGO data.
* `ANTHROPIC_API_KEY` — AI extraction for unstructured Telegram posts (values are verified against the ad text; nothing is invented).

See [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md) for the full design.
