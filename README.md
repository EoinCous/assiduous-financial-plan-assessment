# Assiduous Financial Plan Assessment

A full-stack foundation for a financial planning application. The frontend and
backend are separate applications; financial workflows and AI features are not
implemented yet.

## Prerequisites

- Node.js 20.19+ (or 22.12+) and npm
- Java 21
- Maven 3.9+
- Docker with Docker Compose (only if running PostgreSQL locally)

## Backend setup

From the repository root, copy `.env.example` to `.env`. This file is ignored
by Git; keep database credentials out of committed files.

Choose one database option and set the matching `DB_*` values in `.env`.

### Local PostgreSQL with Docker

Keep the example `DB_*` settings, choose a local-only `DB_PASSWORD`, and start
PostgreSQL from the repository root:

```powershell
docker compose up -d postgres
```

The local database uses `DB_SSL_MODE=disable`.

### Supabase PostgreSQL

In your Supabase project's **Connect** panel, choose a PostgreSQL connection
and copy its host, port, database name, username, and password into the
matching `DB_*` entries in the root `.env` file. Set:

```dotenv
DB_SSL_MODE=require
```

Use the connection details Supabase provides. If a direct connection is
unavailable on your network, use the Supabase session pooler details instead.
Keep the `.env` file private and use a development database while getting
started.

The backend runs Flyway migrations at startup, including the initial
organisations table migration.

### Run the backend

From `backend/`, start Spring Boot:

```powershell
mvn spring-boot:run
```

The backend loads database settings from the root `.env` file and serves
`http://localhost:8080`. Verify it at
`http://localhost:8080/api/v1/health`.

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
