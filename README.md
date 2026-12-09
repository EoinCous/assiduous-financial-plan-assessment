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
- Docker Desktop with the WSL2 backend and Docker Compose (for the containerized backend and local PostgreSQL)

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
process documents asynchronously. Scanned PDFs use the local OCRmyPDF and
Tesseract runtime; install and configure it in the backend environment as
described in [`docs/ocr-setup.md`](docs/ocr-setup.md).

Only organisation `OWNER` and `ADMIN` members can permanently delete a
document. The authenticated endpoint is
`DELETE /api/v1/documents/{documentId}`; the tenant is derived from the stored
document, not from client input. Deletion first marks the document
`DELETION_PENDING`, cancels outstanding ingestion jobs, and queues durable
cleanup. The worker removes every version from private Storage, then deletes
the document's PostgreSQL facts, evidence, review history, parsing data, jobs,
and versions in a transaction. If Storage cleanup fails, the document remains
pending with a safe error code and cleanup retries with backoff; repeating the
DELETE request is safe and can bring a retry forward. Upload capabilities are
allowed to expire before Storage cleanup begins. The Documents tab displays
pending cleanup and prevents duplicate submissions. A minimal `DELETED`
tombstone is retained for idempotent retries. See
[`docs/phase-2-implementation-plan.md`](docs/phase-2-implementation-plan.md#document-deletion-api-and-lifecycle)
for the API response and lifecycle details.

The API serves `http://localhost:8080`. Verify it at
`http://localhost:8080/api/v1/health`.

## Docker development (backend and local PostgreSQL)

Docker Compose runs the backend in Linux with Java 21, OCRmyPDF, Tesseract and
the English OCR language data. The backend container uses the Compose
PostgreSQL service for application data. This choice is explicit in the
Compose service configuration and uses `LOCAL_DB_*`; it does not change the
existing `DB_*` settings used when running the backend directly on the host.
Supabase Auth JWT verification and Supabase Storage continue to use their
separate Supabase configuration and credentials.
The inspected setup and configuration rationale are in
[`docs/docker-implementation-plan.md`](docs/docker-implementation-plan.md).

Copy `.env.example` to the root `.env` if you have not already done so, then
set `LOCAL_DB_PASSWORD` to a unique local development password. Configure the
Supabase JWT issuer, audience and algorithm, and set the JWKS URL for
asymmetric signing (or the server-only JWT secret for HS256). Set
`SUPABASE_URL` and `SUPABASE_SERVICE_ROLE_KEY` for Storage. The service-role
key, JWT secret, and Gemini API key are runtime-only backend settings; never
use a `VITE_` prefix or pass secrets as Docker build arguments. Gemini remains
disabled until explicitly configured.

Build and start both services from the repository root:

```powershell
docker compose build backend
docker compose up -d
docker compose ps
```

The backend listens on port `8080` in the container and is published on
`BACKEND_HOST_PORT` (default `8080`). PostgreSQL is published only on
localhost at `LOCAL_DB_HOST_PORT` (default `5432`). Both services have health
checks; the backend waits for PostgreSQL to become healthy and checks the
database-backed Actuator readiness endpoint. Flyway applies the existing
migrations at backend startup.

Inspect service logs or follow the backend logs:

```powershell
docker compose logs --tail=100 backend postgres
docker compose logs -f backend
```

Stop the services and preserve the PostgreSQL data volume:

```powershell
docker compose down
```

To deliberately discard the local database and start with an empty volume:

```powershell
docker compose down --volumes
```

The second command permanently removes the Compose PostgreSQL data volume.
Flyway recreates the schema on the next backend start.

Verify OCR tools and the English language data inside the running backend:

```powershell
docker compose exec backend sh -c 'command -v ocrmypdf && ocrmypdf --version && tesseract --version && tesseract --list-langs | grep -Fx eng'
```

To run the backend directly on the host instead, keep `DB_*` set to the
intended PostgreSQL endpoint. For a host-run backend connecting to Compose
PostgreSQL, set `DB_HOST=localhost`, `DB_PORT` to `LOCAL_DB_HOST_PORT`,
`DB_NAME=LOCAL_DB_NAME`, `DB_USERNAME=LOCAL_DB_USERNAME`,
`DB_PASSWORD=LOCAL_DB_PASSWORD`, and `DB_SSL_MODE=disable`. For a host-run
backend connecting to Supabase PostgreSQL, retain the Supabase `DB_*` values
and `DB_SSL_MODE=require`. Neither option changes the Compose backend's
explicit local database configuration.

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
