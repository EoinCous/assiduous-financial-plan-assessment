# Assiduous Financial Plan Assessment

A full-stack foundation for a financial planning application. The frontend and
backend are separate applications; financial workflows and AI features are not
implemented yet.

Product decisions and the planned QA approach are documented in
[`docs/product-decisions.md`](docs/product-decisions.md) and
[`docs/testing-strategy.md`](docs/testing-strategy.md).

## Prerequisites

- Node.js 20.19+ (or 22.12+) and npm
- Java 21
- Maven 3.9+
- Docker with Docker Compose (only if running PostgreSQL locally)

## Backend setup

From the repository root, copy `.env.example` to `.env`. This file is ignored
by Git. It contains placeholders only: replace them with your own settings and
never commit or share the resulting `.env`.

### Supabase PostgreSQL

In your Supabase project's **Connect** panel, copy the PostgreSQL host, port,
database name, username, and database password into the matching `DB_*`
entries in `.env`. Use the session pooler details if a direct connection is
unavailable on your network. For Supabase, set:

```dotenv
DB_SSL_MODE=require
```

Run Maven from `backend/`, so the backend can load the root `.env` file:

```powershell
mvn spring-boot:run
```

The backend connects to PostgreSQL using JDBC and applies Flyway migrations
at startup. The current scaffold does not yet implement Supabase Auth,
Supabase Storage, or Gemini requests. `GEMINI_API_KEY` is a reserved,
unused placeholder; do not add a real key until the integration is implemented.

The API serves `http://localhost:8080`. Verify it at
`http://localhost:8080/api/v1/health`.

### Optional local PostgreSQL

Supabase is the intended database; a local database is not required. If you
choose to use Docker Compose for isolated local database work, set
`DB_HOST=localhost`, `DB_SSL_MODE=disable`, and appropriate local database
values in `.env`, then run this from the repository root:

```powershell
docker compose up -d postgres
```

## Frontend setup

In a separate terminal, install and start the frontend from `frontend/`:

```powershell
npm install
Copy-Item .env.example .env
npm run dev
```

The Vite development server is available at `http://localhost:5173`. The
frontend health indicator checks the backend using `VITE_API_BASE_URL`;
configure it in `frontend/.env` to point to a different API origin.

## Verification

Run the frontend type-check and production build:

```powershell
cd frontend
npm run build
```

Run the backend unit and integration tests:

```powershell
cd backend
mvn test
```

The backend integration test uses an in-memory database and does not require
Docker or a Supabase connection.
