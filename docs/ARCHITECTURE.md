# SyriaJobs Finder — Architecture, Data Model, API and Roadmap

## 1. Overview

```
 ┌───────────────────────── GitHub (free) ──────────────────────────┐
 │                                                                   │
 │  Collect jobs workflow (every 15 min)          Build APK workflow │
 │  ┌──────────────────────────────────┐           (on every push)   │
 │  │ connectors  → extract → classify │           tests → APK →     │
 │  │ (ReliefWeb,   (AR/EN    (taxonomy│           emulator test →   │
 │  │  Telegram,     rules +   + dedupe│           GitHub Release    │
 │  │  RSS, HTML)    opt. LLM, + status│                             │
 │  │                OCR)              │                             │
 │  └───────────────┬──────────────────┘                             │
 │                  ▼                                                │
 │      `data` branch:  meta.json · jobs.json · d/<id>.json          │
 │                      stats.json · state.json                      │
 └──────────────────┬────────────────────────────────────────────────┘
                    │ HTTPS (raw.githubusercontent.com, jsDelivr mirror)
                    ▼
   Android app (Kotlin, Compose, Room cache, WorkManager)
   search · filters · categories · sources · details · local notifications
```

* **Centralized collection.** Phones never crawl sources. The collector runs on GitHub Actions on a schedule, independent of whether the app is open, and publishes one static JSON feed.
* **No server to pay for or maintain.** The feed is static files; GitHub serves them over HTTPS with gzip and ETags. A jsDelivr CDN mirror is used automatically if GitHub is unreachable.
* **Search on the device.** The app downloads the compact job list once (cached in Room) and performs all search, synonym expansion, fuzzy matching and filtering locally. This makes search instant, works offline and keeps data use low.
* **No accounts anywhere in the app.** Notification topics are stored on the phone and matched locally after each background sync, so no push token or user identifier exists.

## 2. Components

| Part | Path | Technology |
|---|---|---|
| Android app | `app/` | Kotlin, Jetpack Compose, Material 3, MVVM, Retrofit + OkHttp, Room, DataStore, WorkManager |
| Collection engine | `collector/sjf/` | Python 3.12, requests, BeautifulSoup/lxml, feedparser, rapidfuzz, pypdf, tesseract (OCR) |
| Shared taxonomy | `shared/taxonomy.json` | Categories, AR/EN keywords, synonyms, governorates, cities, neighbour countries, organization lists — used by both collector and app |
| Source admin | `collector/sources.yml` | Add/remove sources and intervals without code changes |
| Manual corrections | `collector/overrides.yml` | Fix fields, hide ads, force/deny duplicate merges |
| Admin analytics | Actions run summary + `stats.json` | Totals, by category/source/location, active/expired, duplicate rate, success rate, errors |
| User reports | GitHub Issues (label `report`) | Opened pre-filled from the app |

### Collector pipeline (`sjf/main.py`)

1. Load `sources.yml`, `overrides.yml` and the previous `state.json` from the `data` branch.
2. For every enabled source whose interval has elapsed, run its connector:
   * `reliefweb` — official API v2 when `RELIEFWEB_APPNAME` is set, otherwise the public RSS feed of Syria jobs.
   * `telegram` — Telegram's public web preview `t.me/s/<channel>` for public channels only; incremental by post id; photos read with OCR when `ocr: true`.
   * `rss` — any vacancy feed.
   * `html` — listing page + CSS selectors, optional detail pages and PDFs; obeys robots.txt.
   * `facebook`, `linkedin` — placeholders; never scraped (no authorized public API).
3. **Extraction** (`extract.py`): job-ad detection, title, organization, location, governorate, deadline (Arabic & English date formats, Arabic-Indic digits, Arabic month names), employment type, remote/hybrid/on-site, experience, education, languages, salary, application link, and description sections. Values are only taken from structured fields or matched in the text — missing values stay empty ("Not specified").
4. **Optional LLM** (`enrich.py`): when `ANTHROPIC_API_KEY` is set, unstructured posts are sent to the model for field extraction; every returned value is verified to occur literally in the ad, otherwise it is dropped.
5. **Classification** (`taxonomy.py`): multi-label categories, organization type (UN / INGO / local NGO / government / private / international org / agency).
6. **Duplicates** (`dedupe.py`): same application URL, or fuzzy title + organization + place + deadline. Confident matches merge into one listing (the most reliable source becomes the main record; all other links are kept). Uncertain matches stay separate and are flagged `possible_dup` for review.
7. **Status** (`status.py`): New, Active, Closing Soon, Closing Today, Expired, Deadline Unknown, Source Unavailable. A job is never expired because its source is unreachable; only the published deadline expires it.
8. **Retention**: expired jobs kept 21 days after the deadline; undated jobs 45 days after discovery.
9. **Publish** to the `data` branch (single force-pushed commit, so the repo does not grow).

## 3. Data model

The live system stores data as JSON documents (below). `docs/schema.sql` gives the equivalent PostgreSQL schema for a future hosted backend (FastAPI + PostgreSQL + pgvector) — the JSON contract stays the same, so the app would not change.

### `jobs.json` — listing cards
```json
{ "schema": 1, "generated_at": "2026-11-28T00:15:00+00:00",
  "jobs": [ {
    "id": "3f2a9c0d1b7e4a", "title": "MEAL Officer", "org": "Norwegian Refugee Council",
    "org_type": "ingo", "cats": ["meal"], "location": "Damascus, Syria", "gov": "damascus",
    "city": "Damascus", "country": "syria", "scope": "syria", "work_mode": "onsite",
    "emp_type": "full_time", "exp_level": "3-5", "exp_years": 3, "langs": ["ar","en"],
    "published": "2026-11-27T08:00:00Z", "first_seen": "2026-11-27T08:15:00+00:00",
    "deadline": "2026-12-03", "source": "reliefweb", "source_name": "ReliefWeb (UN OCHA)",
    "source_kind": "reliefweb", "reliability": "official",
    "url": "https://reliefweb.int/job/...", "apply_url": "https://...",
    "snippet": "…", "links": [{"source":"tg_syrjob","source_name":"Telegram · …","url":"https://t.me/..."}],
    "status": "new" } ] }
```
Empty fields are omitted. `status` is also recomputed on the phone from the deadline.

### `d/<id>.json` — details
`description, responsibilities, qualifications, education, experience, skills, langs, salary, how_to_apply, full_text_allowed`

### `meta.json` — sources
`generated_at, count, sources[] {id, name, type, reliability, url, enabled, note, count, last_ok, ok}`

### `stats.json` — analytics
`total_listings, collected_today, by_category, by_source, by_governorate, by_status, active, expired, duplicate_rate, uncertain_duplicates, collection_success_rate, source_errors`

### On the phone (Room)
`jobs(id, json, sortTime)`, `details(id, json, fetchedAt)`, `sources(id, json, position)`; DataStore for settings, topics and last sync.

## 4. Public API

Base URL: `https://raw.githubusercontent.com/alihadid96/SyriaJobsFinder/data/` (mirror: `https://cdn.jsdelivr.net/gh/alihadid96/SyriaJobsFinder@data/`). No authentication.

| Method | Path | Returns |
|---|---|---|
| GET | `/meta.json` | feed time, counts, sources (cheap freshness check) |
| GET | `/jobs.json` | all current listings |
| GET | `/d/{id}.json` | details of one listing |
| GET | `/stats.json` | analytics |

The admin side has no public API: administration happens through GitHub (repository write access is the authentication and role control).

## 5. Search

* Arabic normalization identical on both sides (diacritics, alef/ya/ta-marbuta forms, Arabic-Indic digits).
* Each query word is expanded with the synonym groups (`accountant ↔ محاسب`, `MEAL ↔ M&E ↔ رصد وتقييم`, `حلب ↔ Aleppo ↔ Azaz…`) and mapped to categories through their keywords, so "MEAL" finds Accountability / Assessment / Learning officers and "محاسب" finds Accountant, Senior Accountant and Finance Assistant.
* Multi-word phrases (e.g. "case worker", "ريف دمشق") are recognised as one term.
* Misspellings: when exact matching finds fewer than five results, title words within edit distance 1–2 are accepted.
* Ranking: title match > category match > other text; open jobs first; then newest.

## 6. Security, legal and privacy

* Only public content: public Telegram channel previews, ReliefWeb (official API/RSS), RSS feeds, websites allowed by robots.txt. No logins, no private groups, no CAPTCHA bypassing, polite delays, no retry storms on HTTP 429.
* Facebook and LinkedIn stay disabled until an authorized integration is approved.
* `store_full_text: false` per source keeps only metadata + link where redistribution is not allowed.
* The app sends no personal data; settings and topics live on the device.
* "Source type" describes the publisher channel and never claims a specific ad is verified.

## 7. Deployment

1. Repository: `alihadid96/SyriaJobsFinder` (public — public repos get unlimited free Actions minutes).
2. Workflows run automatically: **Collect jobs** (every 15 min, plus on collector changes) and **Build APK** (on every push to `main`; creates a GitHub Release with the APK).
3. Optional secrets (Settings → Secrets and variables → Actions):
   * `RELIEFWEB_APPNAME` — approved appname from https://apidoc.reliefweb.int (richer UN/NGO data).
   * `ANTHROPIC_API_KEY` — enables LLM extraction for unstructured Telegram posts (`SJF_LLM_MODEL`, `SJF_LLM_BUDGET` optional).
4. To add a source: edit `collector/sources.yml` on GitHub → commit. To fix a listing: edit `collector/overrides.yml`.
5. To run locally: `cd collector && pip install -r requirements.txt && python -m sjf.main --out /tmp/feed --force`.

## 8. Roadmap

| Phase | Scope | State |
|---|---|---|
| 1 | Android interface, search, feed API, data model | Done |
| 2 | Telegram collection, UN/NGO via ReliefWeb, generic RSS/HTML connectors | Done; Job.sy / Careers.sy need site permission and selectors |
| 3 | AI extraction (rules + optional verified LLM), AR/EN classification; Facebook/LinkedIn | Done; Facebook/LinkedIn waiting for authorized APIs |
| 4 | Advanced filters, duplicates, expiration, search tuning | Done |
| 5 | Notifications (on-device), offline cache, admin (sources.yml, overrides.yml, stats, issues), QA (unit + emulator tests) | Done |
| Next | Hosted FastAPI + PostgreSQL backend (schema.sql) if traffic or real-time push is needed; Firebase topic push; semantic search with multilingual embeddings | Planned |
