# LumiShelf Android — QA Evidence & Test Matrix

**Application ID:** `com.lumishelf.app`  
**Target profile:** Android 13 / ColorOS 13.0  
**Min SDK:** 26 · **Target SDK:** 34 · **Compile SDK:** 35  
**Backend:** `https://lumishelf-api.wasmer.app`  
**Supabase:** `https://uvojfwiexmqtrsarlbyb.supabase.co`

> Evidence status: source and unit-test files are included. A successful Gradle build, generated APK, emulator/device execution, and live-production test are **not claimed**. Run the steps below and attach actual screenshots/logs before capstone submission.

## Backend contract verified from the supplied `backend/server.js`

| Feature | Request / response contract | Android integration |
|---|---|---|
| Catalog | `GET /api/books?limit=&offset=&q=&category=` → JSON array of books, with `categories(name,slug)` relation. Backend caps page size at 100. | Fetches 100-book pages until a short page; search by title/author and category filtering. |
| Categories | `GET /api/categories` → JSON array. | Reads `id`, `name`, `slug`. |
| Quota | `GET /api/user/quota` or `/api/usage` → `{used,limit,remaining,role,mode}`. | Reads live quota; `limit` nullable for admins. |
| Download | `POST /api/books/:id/download` → `{title,download_url,used,limit,remaining,role}`. Quota-exceeded response is `403`; missing guest device header is `400`; rate limiter can return `429`. | Parses `download_url`; enqueues DownloadManager to `Downloads/LumiShelf/`. |
| Favorites | Authenticated `GET /api/favorites` → book array; `POST /api/favorites/:bookId` → `{saved:true}`; `DELETE` → `{saved:false}`. | Syncs with the shared account when logged in. |
| Reader | `GET /api/books/:id/read` → `{id,title,author,category,content,fallbackMirrorUrl}`. | DTO/API method included; dedicated reader screen remains a follow-up enhancement. |
| Lumi AI | `POST /api/ai/chat` body `{message,history:[{role,text}]}`; success `{reply,toolsUsed,libraryUpdated,authRequired,awaitingConfirmation}`. | Uses the same request/response fields. Catalog title mentions in AI replies become openable book cards. |
| Supabase Auth | Signup `POST /auth/v1/signup`; password login `POST /auth/v1/token?grant_type=password`; logout `POST /auth/v1/logout`, with `apikey`. | Uses the supplied publishable key and persists access/refresh tokens, user ID and email. |

## Backend gaps / findings

- `/api/books` clamps `limit` to **100**. Requesting 250 in one call will not retrieve 250. Android paginates.
- The inspected source has **no** `GET /api/user/downloads` or equivalent endpoint. “Downloaded Files” is consequently local to this Android installation, not cross-device synced history.
- Favorites require an authenticated Supabase user; guest favorites cannot be stored via these routes.
- The uploaded `server.js` contains two `app.listen()` calls at the bottom. Remove the duplicate in a separate backend maintenance change before redeploying.
- Backend quota identity uses `x-device-id`; the app adds it to all requests addressed to the LumiShelf API host. Supabase Auth requests are sent to the Supabase host and do not receive that backend-only header.
- The backend counts a download when it inserts the download row and returns the `download_url`. Android then starts DownloadManager. A later network/file-transfer failure does not automatically roll back that backend count.

## 11-capstone-requirement QA matrix

| # | Requirement | Test procedure | Expected result | Evidence |
|---:|---|---|---|---|
| 1 | Android platform compatibility | Install on Android 13 / ColorOS 13; launch, rotate, background and reopen. | App launches on API 26+; target API 34. | Device info + launch screenshot. |
| 2 | 200+ shared catalog books | Open Catalog; wait for pagination; compare displayed total with `/api/stats`. | Pages load beyond the 100-item server cap. | Catalog count + stats response. |
| 3 | Search and category filter | Search title/author; choose category chip; clear filter. | Matching catalog books are displayed. | Search and category screenshots. |
| 4 | Guest mode and five-download quota | Continue as Guest; inspect quota; perform five successful downloads; try a sixth. | Persistent `x-device-id`; 5-download quota; sixth attempt receives 403 and upgrade prompt. | Before/after quota + limit dialog. |
| 5 | Secure registration/login/logout | Register a test account; verify email if enabled; sign in; logout. | Supabase session stored; logout clears auth but retains device UUID. | Redacted screenshots; never capture passwords/tokens. |
| 6 | Registered 10-download quota | Sign in with a test account; download up to 10; try the next. | Backend reports limit 10; Android handles 403 clearly. | Quota screenshots + sanitized Logcat. |
| 7 | Book details and authorized download | Open a book with a valid authorized `download_url`; tap Download. | Details display; DownloadManager notification appears; file lands in `Downloads/LumiShelf/`. | Detail + notification + file-manager screenshots. |
| 8 | Cross-platform Favorites | Favorite on Android; refresh Web My Library; remove on Web; refresh Android. | Shared favorite state matches on both platforms. | Paired Web and Android screenshots. |
| 9 | My Library / downloaded files | Download a title; open My Library. | Local download record appears; file is accessible in Downloads/LumiShelf. | My Library + file-manager screenshots. |
| 10 | Embedded Lumi AI | Ask for catalog recommendations/comparisons; request save while authenticated. | `reply` displays; `libraryUpdated` refreshes favorites; mentioned catalog titles are openable. | Chat transcript + Favorites screenshot. |
| 11 | Sync and automated QA | Use Sync Now; logout/relaunch; run unit tests. | Catalog/quota/favorites refresh; guest UUID remains stable; tests pass. | Account screen + JUnit report. |

## Automated tests included

`app/src/test/java/com/lumishelf/app/data/remote/ApiContractTest.kt`

- Persistent UUID survives `SessionStore.clearAuth()` and appears on backend requests.
- Bearer header appears when authenticated and is omitted after logout/guest mode.
- Backend-only device header is not attached to Supabase host requests.
- Guest quota 5 and registered quota 10 parse correctly.
- Download response extracts the exact `download_url` field.
- Favorites/book payloads and AI response payload parse without crashing.
- Repository exposes backend HTTP 403 and 429 responses as explicit quota/rate-limit errors.

## Build and install

1. Open the `android` folder in Android Studio (Hedgehog or newer) and sync Gradle.
2. Install Android SDK Platform 35 and Build Tools in SDK Manager. The app targets API 34 and compiles against API 35.
3. If the project has no Gradle wrapper yet, run `gradle wrapper --gradle-version 8.9` once from the Android project root, or let Android Studio generate/sync the wrapper. Keep the generated `gradlew`, `gradlew.bat`, and `gradle/wrapper/` files in the project.
4. Run tests: `./gradlew testDebugUnitTest` (PowerShell: `./gradlew.bat testDebugUnitTest`).
5. Build debug APK: `./gradlew assembleDebug`.
6. APK path: `app/build/outputs/apk/debug/app-debug.apk`.
7. For a release APK, use Android Studio **Build → Generate Signed Bundle / APK** or configure signing from local, untracked properties. Never commit keystore/passwords.
8. Install: `adb install -r app/build/outputs/apk/debug/app-debug.apk`.
9. On the ColorOS 13 device, verify notifications, public Downloads path, quota, logout/relaunch UUID persistence, favorites sync, and Lumi AI.

## Honest implementation boundaries

- The Supabase publishable key is included for client Auth REST requests; never put a Supabase service-role key in Android.
- No `WRITE_EXTERNAL_STORAGE` permission is requested. DownloadManager is used for public Downloads storage.
- Download history is local because no backend history-read route was present in the supplied source.
- The source bundle is not a signed release APK and has not been built against an installed Android SDK in this environment.
