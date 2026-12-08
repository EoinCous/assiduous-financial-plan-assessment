# Supabase Storage setup

This configures private Storage for backend-authorised company document
uploads. The browser receives a short-lived, object-specific upload token from
the application and uses the existing Supabase client SDK to upload directly.
The Supabase service-role key remains backend-only.

## Required configuration

Set these values in the root backend `.env` file or deployment secret store:

```dotenv
SUPABASE_URL=https://YOUR_PROJECT_REF.supabase.co
SUPABASE_SERVICE_ROLE_KEY=YOUR_SERVER_ONLY_SERVICE_ROLE_KEY
SUPABASE_STORAGE_BUCKET=company-documents
DOCUMENT_MAX_FILE_SIZE_BYTES=26214400
DOCUMENT_MAX_UNCOMPRESSED_SIZE_BYTES=104857600
DOCUMENT_MAX_ARCHIVE_ENTRIES=1000
DOCUMENT_SIGNED_URL_EXPIRY_SECONDS=300
```

The 25 MiB maximum file size is a provisional operational default because no
product limit has been approved yet. Change it only after confirming the
product limit, and apply the exact same value to the bucket and backend.
`DOCUMENT_SIGNED_URL_EXPIRY_SECONDS` controls signed download URLs. Supabase
signed upload tokens currently have a provider-defined lifetime of two hours;
the application returns that actual expiry and cannot shorten it through the
signed-upload endpoint. An issued capability may remain usable until expiry
after a user's membership or role changes. Treat the token as a bearer
capability and do not log or persist it.

Never set the service-role key in a `VITE_*` variable, expose it in browser
configuration, or paste it into logs or screenshots. The frontend only uses
the existing Supabase URL and public publishable key.

## Create or reconcile the private bucket

Run this SQL in the Supabase SQL Editor for the intended project. It is
idempotent and keeps the bucket private:

```sql
insert into storage.buckets (
    id,
    name,
    public,
    file_size_limit,
    allowed_mime_types
)
values (
    'company-documents',
    'company-documents',
    false,
    26214400,
    array[
        'application/pdf',
        'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
        'text/csv',
        'application/vnd.openxmlformats-officedocument.wordprocessingml.document'
    ]::text[]
)
on conflict (id) do update
set name = excluded.name,
    public = false,
    file_size_limit = excluded.file_size_limit,
    allowed_mime_types = excluded.allowed_mime_types;
```

When changing `DOCUMENT_MAX_FILE_SIZE_BYTES`, update `file_size_limit` in this
SQL to the same byte count. The backend checks bucket privacy, size and MIME
configuration before issuing any signed upload or download capability. Missing
or mismatched bucket configuration fails with a safe `503` readiness response;
the application does not create the bucket implicitly.

Do not add public `SELECT`, `INSERT`, `UPDATE` or `DELETE` policies for
`anon`/`authenticated` on `storage.objects`. The API uses the server
credential to issue a signed capability only after organisation membership
and role authorization. Signed URLs are temporary bearer capabilities and may
remain valid until expiry if authorization is later revoked. Removing the
object or rotating the storage credential is the practical containment
measure; individual signed URLs are not a reliable revocation mechanism.

## Browser origin

Add each exact frontend origin (for example `http://localhost:5173` and the
approved production origin) to the Supabase project's allowed API/CORS origins.
Do not use a wildcard in the Spring API CORS allowlist. Storage upload is made
through Supabase's supported `uploadToSignedUrl` SDK method; the browser never
receives the service-role credential.

## Local and hosted verification

1. Apply Flyway migrations by starting the backend against the intended
   Supabase PostgreSQL project.
2. Set the required backend environment variables and start the API.
3. Use an authenticated user with `OWNER`, `ADMIN` or `ANALYST` membership to
   call `POST /api/v1/organisations/{organisationId}/documents/upload-requests`
   with an `Idempotency-Key` and JSON fields `displayName`,
   `originalFilename`, `declaredMimeType`, and `fileSizeBytes`.
4. In a local browser test using the application's configured Supabase client,
   call:

   ```ts
   await supabaseClient.storage
     .from("company-documents")
     .uploadToSignedUrl(objectPath, uploadToken, file, {
       contentType: file.type,
       upsert: false,
     });
   ```

   `objectPath` and `uploadToken` are returned by the authenticated API. Do not
   print either value.
5. Call
   `POST /api/v1/organisations/{organisationId}/documents/{documentId}/versions/{versionId}/complete`
   with the same bearer token. Confirm status becomes `QUEUED`, server-reported
   size and SHA-256 are correct, and a repeated confirmation returns the same
   version without another job.
6. Confirm the authenticated download endpoint issues a short-lived URL for a
   member, and that an unrelated organisation member cannot obtain one.
7. Confirm unauthenticated access, unsupported/oversized files, and a private
   bucket with mismatched MIME or size settings are rejected. Make the bucket
   absent or misconfigured only in a non-production test project.
8. Inspect `storage.buckets` and verify `public = false`, the configured size
   and MIME restrictions, and that no public object policies grant access.

Automated CI uses the in-memory/mock `DocumentStorage` and must not require
Supabase credentials. This procedure is a separate, manually gated check
against an isolated non-production project.
