# LumiShelf - Cross-Platform Digital E-Library & AI Research Assistant

![Web](https://img.shields.io/badge/Web-React%20%2B%20Vite%20%2B%20Tailwind-0B0F1E?style=flat-square)
![Android](https://img.shields.io/badge/Android-Kotlin%20%2B%20Jetpack%20Compose-2563EB?style=flat-square)
![Backend](https://img.shields.io/badge/Backend-Node.js%20%2B%20Express%205-16A34A?style=flat-square)
![Database](https://img.shields.io/badge/Database-Supabase%20PostgreSQL-059669?style=flat-square)
![AI](https://img.shields.io/badge/AI-Google%20Gemini%20Function%20Calling-D97706?style=flat-square)
![DevOps](https://img.shields.io/badge/DevOps-Docker%20%7C%20GitHub%20Actions%20%7C%20Wasmer-7C3AED?style=flat-square)

**LumiShelf** is a full-stack digital e-library available on both the **Web** and **Android**. Built around a single centralized **Node.js/Express REST API** and **Supabase PostgreSQL** database, LumiShelf lets readers browse 260+ classic books, read Chapter 1 directly in-app, sync their saved library across devices, and ask **Lumi AI** (powered by **Google Gemini**) for real-time, catalog-grounded book recommendations.

**Live Web App:** https://lumishelf-web.wasmer.app
## Authorgit commit -m "docs: update README.md"
   Built by **Lina, Lauren Sidney M.** - [GitHub](https://github.com/Zedtzy-21) • [LinkedIn](https://linkedin.com/in/sidney-lina-039b29282)
---

## Why I Built LumiShelf (Engineering Highlights)

* **Single Source of Truth Across Web & Mobile:** Both the React web app and the native Kotlin Android app connect to the same cloud backend and PostgreSQL database—updates made in the Admin Dashboard appear immediately on Android without rebuilding the APK.
* **Hallucination-Free AI Assistant:** Instead of letting the AI invent fake book titles, **Lumi AI** uses **Google Gemini Function Calling** (`search_books`, `get_book_details`, `save_favorite`) to query our live PostgreSQL database before answering.
* **Backend-Enforced Security & Quotas:** API keys (`GEMINI_API_KEY`, `SUPABASE_SERVICE_ROLE_KEY`) remain strictly on the server, while download limits (**5** for Guests, **10** for Registered Readers, **Unlimited** for Admins) are enforced server-side.
* **Resilient Multi-Mirror Reader:** Automatically rotates across public-domain Project Gutenberg mirrors, strips licensing headers, and caches extracted chapter text in PostgreSQL for fast subsequent reads.

---

## System Architecture

```text
+-----------------------------------+     +-----------------------------------+
|        WEB CLIENT (React)         |     |     ANDROID APP (Kotlin/Compose)  |
|   Vite • Tailwind CSS • Wasmer    |     |  Jetpack Compose • Retrofit • Coil|
+-----------------+-----------------+     +-----------------+-----------------+
                  |                                         |
                  +--------------------+--------------------+
                                       | HTTPS / JSON REST API
                                       | Headers: Authorization | x-device-id
                                       v
                  +-----------------------------------------+
                  |      SHARED BACKEND (Node.js/Express)   |
                  |  • JWT & Device UUID Auth Middleware    |
                  |  • Server-Side Download Quota Guard     |
                  |  • Multi-Mirror Chapter Text Extractor  |
                  |  • Lumi AI Function-Calling Orchestrator|
                  +--------------------+--------------------+
                                       |
                 +---------------------+---------------------+
                 |                                           |
                 v                                           v
+---------------------------------+         +---------------------------------+
|   SUPABASE (PostgreSQL & Auth)  |         |   EXTERNAL CLOUD INTEGRATIONS   |
|  • books & categories (260+)    |         |  • Google Gemini AI API         |
|  • favorites (Cloud Sync)       |         |    (Grounded Catalog Search)    |
|  • download_logs (Quota Audit)  |         |  • Project Gutenberg & PGLAF    |
|  • Row-Level Security (RLS)     |         |    Public Domain Mirrors        |
+---------------------------------+         +---------------------------------+
```

---

## Tech Stack

| Layer | Technologies |
| :--- | :--- |
| **Web Frontend** | React 19, Vite, Tailwind CSS, Lucide Icons, Supabase JS Client |
| **Android Mobile** | Kotlin, Jetpack Compose (Material 3), Retrofit 2, OkHttp 4, Coil, DataStore, Android `DownloadManager` |
| **Backend API** | Node.js, Express 5, `@supabase/supabase-js`, `@google/genai`, CORS, Dotenv |
| **Database & Auth** | Supabase PostgreSQL, Supabase Auth (JWT), Row-Level Security (RLS) |
| **DevOps & Testing** | Docker, Docker Compose, GitHub Actions CI, Wasmer Edge, JUnit + MockWebServer |

---

## Project Structure

```text
LumiShelf/
├── web/                                      # React + Vite Web Application
│   ├── src/
│   │   ├── components/                       # BookCoverThumbnail, ReaderModal, LumiChat
│   │   ├── services/api.js                   # Centralized REST client (JWT & x-device-id)
│   │   └── App.jsx                           # Main catalog, Admin CRUD, Dark/Light themes
│   └── package.json
├── backend/                                  # Shared Node.js + Express REST API
│   ├── server.js                             # REST routes, quota guard, Gemini AI tools
│   ├── Dockerfile                            # Production container definition
│   └── package.json
├── android/                                  # Native Android App (Kotlin + Jetpack Compose)
│   └── app/
│       ├── build.gradle.kts                  # Dependencies & Android SDK configuration
│       └── src/
│           ├── main/
│           │   ├── AndroidManifest.xml       # App permissions & LumiShelf launcher icon
│           │   ├── java/com/lumishelf/app/
│           │   │   ├── data/local/           # DataStore SessionStore, ThemeStore, DeviceId
│           │   │   ├── data/remote/          # LumiApi, ApiModels, DownloadCoordinator
│           │   │   └── ui/screens/           # LumiShelfApp.kt (Compose UI, Reader, AI)
│           │   └── res/                      # Drawables, mipmaps, adaptive theme values
│           └── test/java/com/lumishelf/app/
│               └── data/remote/ApiContractTest.kt  # JUnit + MockWebServer API tests
├── .github/workflows/                        # Automated CI build & test workflows
├── docker-compose.yml                        # Multi-container orchestration
└── README.md
```

---

## Role-Based Access Control (3 User Tiers)

All permissions and download quotas are enforced on the backend API:

| Role | How User Is Identified | Download Limit | Features Unlocked |
| :--- | :--- | :--- | :--- |
| **Guest** | Anonymous `x-device-id` UUID | **5 Downloads** | Browse 260+ books, read Chapter 1 in-app, chat with Lumi AI, download up to 5 books |
| **Registered Reader** | Supabase Auth `Bearer <JWT>` | **10 Downloads** | All Guest features + **10-book quota** + **Cloud Favorites Sync** across Web & Android |
| **Administrator** | Verified Admin Email + `Bearer <JWT>` | **Unlimited** | All Reader features + **Unlimited downloads** + **Admin Catalog CRUD** (Add, Edit, Delete) |

---

## RESTful API Endpoints

| Method | Endpoint | Auth / Headers | What It Does |
| :--- | :--- | :--- | :--- |
| `GET` | `/api/health` | Public | Checks API server and PostgreSQL database status |
| `GET` | `/api/books` | Public | Fetches the book catalog with category metadata and search filters |
| `GET` | `/api/categories` | Public | Lists all literary categories |
| `GET` | `/api/books/:id/read` | Public | Fetches, cleans, caches, and returns Chapter 1 preview text |
| `POST` | `/api/books/:id/download` | `x-device-id` or `Bearer <JWT>` | Checks quota (`5` / `10` / `∞`), logs download, and returns file URL (`403` at limit) |
| `GET` | `/api/quota` | `x-device-id` or `Bearer <JWT>` | Returns current download usage and tier limit |
| `GET` | `/api/favorites` | `Bearer <JWT>` | Loads cloud-synced favorite books for the signed-in user |
| `POST` | `/api/favorites` | `Bearer <JWT>` | Saves a book to the user's cloud Favorites |
| `DELETE` | `/api/favorites/:bookId` | `Bearer <JWT>` | Removes a book from the user's cloud Favorites |
| `POST` | `/api/ai/chat` | `x-device-id` or `Bearer <JWT>` | Runs Google Gemini grounded tool-calling and returns AI recommendations |
| `POST/PUT/DELETE` | `/api/admin/books` | `Bearer <Admin JWT>` | Admin-only endpoints to create, update, or delete books |

---

## Getting Started (Local Setup, Docker & Android APK)

### 1. Environment Variables
Create local `.env` files using the templates below (never commit real API keys to GitHub):

**`backend/.env`**
```env
PORT=3001
SUPABASE_URL=https://your-project-id.supabase.co
SUPABASE_SERVICE_ROLE_KEY=your-supabase-service-role-key
GEMINI_API_KEY=your-google-gemini-api-key
ADMIN_EMAILS=admin@example.com
```

**`web/.env`**
```env
VITE_API_URL=http://localhost:3001
VITE_SUPABASE_URL=https://your-project-id.supabase.co
VITE_SUPABASE_ANON_KEY=your-supabase-anon-key
```

### 2. Run Backend & Web Locally
```bash
# Terminal 1 — Start Backend API
cd backend
npm install
npm start

# Terminal 2 — Start React Web App
cd web
npm install
npm run dev
```

### 3. Run with Docker
```bash
docker compose up --build
```

### 4. Build & Install the Android APK
```bash
cd android
./gradlew assembleDebug
```
* Installable APK output: `android/app/build/outputs/apk/debug/app-debug.apk`
* Supports **Android 8.0 (API 26)** through **Android 16 (API 36)** with both Dark Mode and High-Contrast Light Mode.

---

## Software QA & Automated Testing

| Test ID | Area Tested | Verification Scenario | Result |
| :--- | :--- | :--- | :--- |
| **QA-01** | API & Database Health | `GET /api/health` and `GET /api/books` live requests | **Passed** (`200 OK`, 260+ books) |
| **QA-02** | Guest Quota Enforcement | Trigger 6 downloads using the same `x-device-id` header | **Passed** (1–5 succeed; 6th returns `403`) |
| **QA-03** | Reader Tier Upgrade | Sign in with Supabase JWT and check `/api/quota` | **Passed** (Limit upgrades to 10) |
| **QA-04** | Cross-Device Sync | Save a favorite on Web and refresh Library tab on Android | **Passed** (Instant cloud sync) |
| **QA-05** | Admin RBAC & Live Sync | Add/edit book as Admin; block non-admin calls to `/api/admin/*` | **Passed** (Live on Web & Android) |
| **QA-06** | Lumi AI Tool-Calling | Ask Lumi AI to find a book and save it to Favorites | **Passed** (Grounded DB execution) |
| **QA-07** | Android Unit Tests | Run `./gradlew testDebugUnitTest` (`ApiContractTest.kt`) | **Passed** (JUnit + `MockWebServer`) |
| **QA-08** | GitHub Actions CI | Push commits to `main` branch | **Passed** (Green CI checks) |