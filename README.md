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
at startup. Configure `SUPABASE_JWT_ISSUER`, `SUPABASE_JWT_AUDIENCE` and
`SUPABASE_JWT_ALGORITHM` from the selected Supabase project's Auth/JWT
configuration. For asymmetric `ES256` or `RS256` signing, configure
`SUPABASE_JWKS_URI` to that project's JWKS endpoint. For legacy `HS256`, leave
the JWKS URL blank and provide `SUPABASE_JWT_SECRET` as a server-only secret.
The backend pins the configured algorithm and rejects tokens with invalid
signatures, issuer, audience, expiration, not-before time, or user subject.
Prefer asymmetric signing where available; do not assume the JWKS endpoint
can validate HS256.

Set `CORS_ALLOWED_ORIGINS` to a comma-separated allowlist of exact frontend
origins. The API uses stateless bearer-token authentication; health probes are
public and other `/api/v1/**` endpoints require a valid access token.
The backend separately checks PostgreSQL organisation membership and role;
JWT authentication alone does not grant organisation access. An authenticated
user can create an organisation with `POST /api/v1/organisations` and list only
their own memberships with `GET /api/v1/me/organisations`. The initial roles
are `OWNER`, `ADMIN`, `ANALYST` and `VIEWER`; roles and owner assignment are
never accepted from client input.
`GEMINI_API_KEY` remains a reserved, unused placeholder; do not add a real key
until that integration is implemented. Workflow and stage states are persisted
and transition-validated, but there is no workflow execution or AI processing.
Document files use the private `company-documents` Supabase Storage bucket.
Configure `SUPABASE_URL` and `SUPABASE_SERVICE_ROLE_KEY` in the backend `.env`
only; never put the service-role key in a `VITE_` variable. The backend checks
that the bucket exists, is private, and has the configured size/MIME limits
before issuing an object-specific signed upload or download capability. See
[`docs/supabase-storage-setup.md`](docs/supabase-storage-setup.md) for
reproducible bucket setup and a gated live verification procedure. The frontend
uses the Supabase SDK signed-upload method; it never receives the privileged
key. Document metadata, immutable version keys, validation, hashes and queued
ingestion records are persisted through Flyway. Parser and extraction workers
are not implemented yet.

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
Authentication also requires `VITE_SUPABASE_URL` and
`VITE_SUPABASE_PUBLISHABLE_KEY` from the Supabase project. The anon/publishable key is
public client configuration; never put a Supabase service-role key or other
server secret in a `VITE_` variable.

## Verification

Run the frontend lint, type-check, tests and production build:

```powershell
cd frontend
npm run lint
npm run typecheck
npm test
npm run build
```

Run the backend unit and integration tests:

```powershell
cd backend
mvn test
```

The backend integration test uses an in-memory database and does not require
Docker or a Supabase connection.
