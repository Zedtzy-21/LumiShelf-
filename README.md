# LumiShelf

![Web](https://img.shields.io/badge/Web-React%20%2B%20Vite-0B0F1E?style=flat-square)
![Android](https://img.shields.io/badge/Android-Kotlin%20%2B%20Compose-2563EB?style=flat-square)
![API](https://img.shields.io/badge/API-Node.js%20%2B%20Express-16A34A?style=flat-square)
![Database](https://img.shields.io/badge/Database-Supabase%20%2B%20PostgreSQL-059669?style=flat-square)
![AI](https://img.shields.io/badge/AI-Google%20Gemini-D97706?style=flat-square)

**LumiShelf is a reader-first digital library for discovering public-domain literature.** Its React web app and Kotlin Android app share an Express API and Supabase database. Readers can explore the catalog, preview Chapter 1, keep a synced library, and ask Lumi AI for recommendations grounded in catalog data.

**Live web app:** [lumishelf-web.wasmer.app](https://lumishelf-web.wasmer.app)

## Highlights

### For readers
- Search, filter by genre, and sort the live catalog by popularity, publication date, or title.
- Preview Chapter 1 in an adjustable, theme-aware reading view and resume the last opened title.
- Save favorites to a personal library that syncs to a signed-in account.
- Get catalog-grounded recommendations and confirm before saving a suggested book.
- Browse as a guest; account sign-in unlocks cross-device favorites and reading progress.

### For administrators
- Create, edit, and remove catalog entries through authenticated admin tools.
- Manage book descriptions, optional publication years, popularity, and edition links.
- Role checks and download quotas are enforced by the API; direct database access is protected by RLS.

## Architecture

```text
 React / Vite Web App              Kotlin / Compose Android
         |                                      |
         +--------------- HTTPS ----------------+
                            |
                 Node.js / Express API
                 - JWT verification and RBAC
                 - Catalog, favorites, and reading progress
                 - Rate limits and CORS policy
                 - Chapter preview and Lumi AI
                    /                 \
       Supabase Auth + PostgreSQL     Gemini API
       (RLS-protected catalog/data)   (catalog-grounded AI)
```

## Technology

| Area | Stack |
| --- | --- |
| Web | React, Vite, Tailwind CSS, Lucide, Supabase JS |
| Android | Kotlin, Jetpack Compose, Retrofit, OkHttp |
| API | Node.js, Express, Supabase JS, Google GenAI SDK |
| Data and identity | Supabase PostgreSQL, Supabase Auth, Row-Level Security |
| Deployment | Wasmer, Docker / Docker Compose |

## Repository layout

```text
web/                         React and Vite application
  src/App.jsx                Catalog, reader, AI chat, and admin UI
backend/server.js            Shared REST API
backend/migrations/          API-related database migrations
supabase/migrations/         Supabase SQL migrations
android/                     Kotlin Android application
```

## Local development

### Requirements
- Node.js 20 or newer and npm
- A Supabase project with the LumiShelf schema
- A Gemini API key for Lumi AI (optional for non-AI API routes)

### Environment

Create `backend/.env` locally:

```env
PORT=3001
SUPABASE_URL=https://YOUR_PROJECT_ID.supabase.co
SUPABASE_SERVICE_ROLE_KEY=YOUR_SERVER_ONLY_SERVICE_ROLE_KEY
GEMINI_API_KEY=YOUR_GEMINI_API_KEY
ADMIN_EMAILS=admin@example.com
FRONTEND_URL=http://localhost:5173
```

Set the production API URL in Wasmer build variables or `web/.env`:

```env
VITE_API_URL=https://lumishelf-api.wasmer.app
```

For local development, create `web/.env.development.local`:

```env
VITE_API_URL=http://localhost:3001
VITE_SUPABASE_URL=https://YOUR_PROJECT_ID.supabase.co
VITE_SUPABASE_ANON_KEY=YOUR_SUPABASE_PUBLISHABLE_OR_ANON_KEY
```

Never expose the service-role key or Gemini key in the web app, and do not commit real `.env` files.

### Apply database migrations

Apply migrations in order using the Supabase SQL Editor or your migration workflow:

1. [`backend/migrations/20261202_book_publication_metadata.sql`](./backend/migrations/20261202_book_publication_metadata.sql) adds optional publication metadata and descriptions.
2. [`supabase/migrations/20261203_rls_and_reading_progress.sql`](./supabase/migrations/20261203_rls_and_reading_progress.sql) enables row-level policies and creates the user-scoped reading progress table.

The admin RLS policy recognizes `profiles.role = 'admin'` and the authenticated JWT `app_metadata.role = 'admin'`. The API also supports the server-side `ADMIN_EMAILS` allowlist for API-mediated admin actions.

### Start the applications

In separate terminals:

```powershell
cd backend
npm install
npm start
```

```powershell
cd web
npm install
npm run dev
```

The API listens on port `5000` by default; Vite runs on port `5173`.

### Checks

```powershell
cd backend
node --check server.js
cd ..\web
npm run lint
npm run build
```

## Deployment

1. Apply the database migrations to the production Supabase project.
2. Configure backend secrets (`SUPABASE_URL`, `SUPABASE_SERVICE_ROLE_KEY`, `GEMINI_API_KEY`) and `FRONTEND_URL` in the deployment platform; keep the service-role key server-only.
3. Configure the web build with `VITE_API_URL`, `VITE_SUPABASE_URL`, and `VITE_SUPABASE_ANON_KEY`.
4. Deploy the API and web client to their Wasmer services. Set `FRONTEND_URL` to the exact deployed web origin; the API additionally allows LumiShelf Wasmer origins and local Vite development.
5. Verify `GET /api/health`, catalog loading, sign-in, favorites, reader progress, and admin authorization after deployment.

The backend also supports Docker Compose for local or container-based deployments (`docker compose up --build`).
