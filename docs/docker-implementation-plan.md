# Docker implementation plan

## Existing project

- The repository is a split frontend/backend application. The backend is in
  `backend/` (Spring Boot); the Vite frontend is in `frontend/`.
- The backend uses Maven (`backend/pom.xml`), Spring Boot 3.5.6 and Java 21.
- The Spring Boot HTTP port is `8080` (`SERVER_PORT`, default `8080`).
- Backend configuration is in `backend/src/main/resources/application.yml`.
  It reads database, CORS, Supabase, Gemini and OCR settings from environment
  variables and optionally imports `../.env` for local host development.
- PostgreSQL is the application's JDBC/JPA database. The existing
  `DB_HOST`, `DB_PORT`, `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD` and
  `DB_SSL_MODE` settings support a Supabase PostgreSQL connection. Flyway is
  enabled at startup and Hibernate validates the schema.
- Existing Flyway migrations are V1 through V7:
  `V1__create_organisations.sql`, `V2__add_organisation_membership.sql`,
  `V3__add_workflows_and_stages.sql`, `V4__add_documents_and_versions.sql`,
  `V5__durable_document_processing.sql`,
  `V6__document_parsing_and_source_anchors.sql`, and
  `V7__extracted_facts_and_review_history.sql`.
- Supabase Auth is separate from application persistence: the backend
  validates Supabase JWTs using the configured issuer, audience, algorithm and
  JWKS URI or server-side HS256 secret. Supabase Storage is accessed through
  the backend using `SUPABASE_URL`, `SUPABASE_SERVICE_ROLE_KEY` and
  `SUPABASE_STORAGE_BUCKET`.
- The OCR adapter invokes the executable specified by
  `DOCUMENT_OCR_COMMAND` (default `ocrmypdf`), passing the configured
  `DOCUMENT_OCR_LANGUAGES` (default `eng`). In Linux Docker the executable
  will be `/usr/bin/ocrmypdf`; Tesseract must be available on `PATH` with its
  English language data installed.
- `GET /api/v1/health` is the existing public application health endpoint.
  Actuator readiness is also exposed at `/actuator/health/readiness` and
  includes the database health indicator. CORS is restricted to the exact
  origins in `CORS_ALLOWED_ORIGINS` (currently documented as
  `http://localhost:5173`); API CORS allows the existing API methods and
  required bearer-token/content headers.
- Root `.gitignore` already excludes `.env` and other `.env.*` files while
  allowing `.env.example`.

## Proposed setup

1. Add `backend/Dockerfile` with a Maven/Java 21 build stage and a smaller
   Java 21 Linux runtime stage. Install OCRmyPDF, Tesseract and the English
   trained data using the runtime distribution's package manager, which also
   installs OCRmyPDF's required system dependencies. Run the application as a
   dedicated non-root user and configure the Linux OCR executable path.
2. Add a root `.dockerignore` that excludes credentials, Git/IDE state,
   generated builds, frontend dependencies, temporary documents, logs and
   test output.
3. Extend the existing Compose setup with a backend service and retain a
   PostgreSQL service with a named data volume and health check. The Compose
   backend will explicitly use the Compose PostgreSQL service for application
   data, with separate `LOCAL_DB_*` settings; it will not silently repoint or
   rewrite the existing `DB_*` Supabase connection settings used when running
   the backend directly on the host. Supabase Auth and Storage remain
   configured independently and continue to use Supabase credentials.
4. Keep secrets in the ignored root `.env`, passed to the backend at runtime
   through Compose `env_file`; do not bake them into build arguments or image
   layers. Keep the committed `.env.example` placeholders-only and
   server-side.
5. Update the README with Docker Desktop, build/run, logs, shutdown, data
   persistence/reset, credentials and OCR verification instructions.

## Verification

- Build the image with Docker Compose and confirm the runtime contains
  `ocrmypdf`, `tesseract` and the `eng` language data.
- Start PostgreSQL and backend; verify both health checks, the backend's
  database connection and Flyway startup.
- Run backend authentication and tenant-isolation tests.
- Inspect the Docker build context/image configuration to ensure `.env`,
  Git metadata and local build output are not included.

