# Assiduous Financial Plan Assessment

A full-stack foundation for a financial planning application. The frontend and
backend are separate applications; financial workflows and AI features are not
implemented yet.

## Prerequisites

- Node.js 20.19+ (or 22.12+) and npm
- Java 21
- Maven 3.9+
- Docker with Docker Compose

## Local setup

1. Copy `.env.example` to `.env` and adjust the local database password if
   needed.
2. Start PostgreSQL from the repository root:

   ```powershell
   docker compose up -d postgres
   ```

3. Start the backend from `backend/`:

   ```powershell
   mvn spring-boot:run
   ```

   The backend loads database settings from the root `.env` file and serves
   `http://localhost:8080`. Verify it at
   `http://localhost:8080/api/v1/health`.

4. In a separate terminal, install and start the frontend from `frontend/`:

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
Docker. For a local database, start PostgreSQL with Docker Compose before
running the application.
