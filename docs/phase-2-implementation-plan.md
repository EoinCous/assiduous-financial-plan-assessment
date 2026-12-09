# Phase 2 - Document Intake and Traceable Extraction

## Implementation status

The backend implementation for the first two delivery slices and the frontend
implementation for Slice 3 are in place:

- Private Supabase Storage integration, readiness checks, signed upload and
  download capabilities, tenant-authorised document APIs, immutable document
  versions, server-calculated SHA-256, idempotent completion, and the 20 MiB
  upload limit.
- Persistent processing jobs with leases, bounded retries and recovery;
  PDF, XLSX, CSV and DOCX parsers; immutable source fragments; an OCR adapter
  using OCRmyPDF/Tesseract for scanned PDFs with `OCR_REQUIRED` when disabled;
  validated candidate facts; and auditable fact review.
- Flyway migrations V4-V11 implement document metadata, processing jobs,
  parsing/source anchors, facts/review history, extraction metrics and
  classification, and retained evidence for deduplicated facts.
- The React Documents experience supports organisation-scoped uploads through
  the authenticated Supabase signed-upload client, persisted document status,
  processing polling, secure previews/source evidence, and backend-persisted
  fact review.
- Fact extraction uses parser-generated source fragments in bounded,
  independently retried chunks. Per-version progress, accepted/rejected fact
  counts, rejection reasons and partial-processing status are persisted and
  shown in the Documents interface. Reprocessing reuses unchanged parser
  fragments and deduplicates facts while retaining additional evidence.
- Document deletion uses the V11 lifecycle and durable cleanup queue. `OWNER`
  and `ADMIN` users can request deletion; Storage cleanup is retried
  independently of the PostgreSQL transaction, and the UI displays pending
  cleanup.

The backend suite (90 tests) passes under the H2 test profile. Frontend tests
(37), lint, typecheck and production build pass. The OCRmyPDF adapter is
covered with a fake process runner; install the OCRmyPDF/Tesseract runtime and
complete the documented scanned-PDF smoke test in the target backend
environment. A live authenticated end-to-end session, production PostgreSQL
migration check and live Supabase Storage verification remain separately
gated checks.

## Purpose and scope

Phase 2 adds document upload, private binary storage, metadata and versioning,
durable processing, format-specific parsing, traceable source anchors,
structured extracted facts and human fact review.

This phase ends when an authorised organisation member can:

1. upload a supported PDF, XLSX, CSV or DOCX file;
2. track persistent processing status and recover from worker failures;
3. retrieve only an organisation-owned original file;
4. review extracted facts and open valid parser-generated source evidence;
5. accept, reject or correct facts while preserving the extraction and audit
   history; and
6. continue only through the existing workflow model.

Out of scope: financial driver modelling, historical statement construction,
forecasting, scenario modelling, PowerPoint/Excel financial reporting and
agent orchestration.

## Authoritative inputs and Phase 1 reuse

The following existing decisions and components are mandatory inputs:

- Supported source formats are PDF, XLSX, CSV and DOCX from
  `docs/product-decisions.md`. Do not infer support for other formats.
- Supabase Auth is authoritative for identity. `OrganisationAuthorizationService`
  and `OrganisationPermission` remain the organisation authorisation mechanism.
- Tenant-owned data uses a non-null `organisation_id`, organisation-scoped
  repositories, tenant-aware composite foreign keys and the existing role matrix.
- `DocumentStorage` and `StorageKey` are Phase 1 provider-neutral storage ports.
  They must be extended for object-specific signed upload/download capabilities,
  but must not be replaced with a second storage abstraction.
- API responses retain the existing success envelope and RFC 9457 error
  contract. Correlation IDs remain part of Problem Details and logs.
- `workflows`, `workflow_stages`, `WorkflowApplicationService`,
  `WorkflowTransitionService` and their status enums are reused. Phase 2 does
  not create a parallel workflow execution system.
- The private Supabase bucket name is `company-documents` unless project
  configuration decisions are changed by the owner.
- Regular CI is deterministic and must not require live Supabase, Gemini or
  public network access.

## Core domain model

### Logical documents and versions

Separate the two concepts:

- `documents` is the organisation-owned logical source document.
- `document_versions` is an immutable uploaded binary/revision record.
- One document may have one or more versions.
- Every document and version has a non-null `organisation_id`.
- A version references its document and organisation with a composite foreign
  key. A version cannot belong to a document in another organisation.
- Version metadata is immutable after processing starts. Original metadata
  remains visible while review actions create new audit rows.

Proposed `documents` fields:

- `id`, `organisation_id`
- optional `workflow_id` and `workflow_stage_id`
- display name
- lifecycle status
- creator and timestamps

The workflow foreign keys should use existing `(id, organisation_id)` composite
keys where practical.

Proposed `document_versions` fields:

- `id`, `document_id`, `organisation_id`
- `version_number`
- `original_filename`
- declared content type
- detected content type
- size bytes
- SHA-256 hex
- storage key
- uploader user ID
- processing status
- timestamps
- optional parser/parser-provider/schema versions
- error code and safe public failure detail

Processing statuses should be explicit, for example `PENDING_UPLOAD`,
`UPLOADING`, `VALIDATING`, `QUEUED`, `PROCESSING`, `AWAITING_REVIEW`,
`COMPLETED`, `FAILED`, `DELETED`, and `CANCELLED`. The API must return one
stable status and a safe detail, never parser stack traces or provider payloads.

### Source documents, parse results and source fragments

Parsing and fact extraction are separate stages.

- `document_parse_runs` records a parser implementation, parser version,
  document version, status, timestamps and schema/layout version.
- `document_contents` stores immutable parser output for a successful run,
  including canonical text and format-specific structure.
- `document_source_fragments` stores immutable parser-generated source anchors.
  It must never be populated from AI output alone.
- Extracted facts reference fragment IDs from the same document version.

Minimum anchor fields:

- `organisation_id`, `document_version_id`, `parse_run_id`
- format
- stable fragment key
- fragment type
- ordinal or sequence
- supporting text/evidence quote
- supporting text SHA-256
- format-specific references

Format-specific reference rules:

- PDF: positive 1-based page number and supporting text. Page labels or page
  positions must not be invented.
- XLSX: sheet name and cell/range reference; supporting text is required for
  the referenced range. Formula text and calculated value handling must be
  explicit.
- CSV: row and column references; preserve header and data row semantics.
- DOCX: stable section/paragraph reference and supporting text.

No anchor may use browser filename coordinates, a guessed page or an AI-created
cell/page reference. Unknown or unavailable anchors invalidate the fact and
must not be persisted as extracted evidence.

### Structured extraction

Add an application-owned structured extraction contract. Its first scope should
reflect only facts that Phase 0 explicitly authorises. The document does not
currently define a final fact taxonomy or period/unit mapping, so Phase 2 must
make every fact type and field versioned and validated rather than admitting
arbitrary provider JSON.

Minimum fields for an extracted fact:

- organisation/document/version
- extraction run/schema version
- fact type
- extracted raw value
- normalized value separately
- unit/currency/period where applicable
- confidence
- validation status
- source fragment references
- timestamps

Preserve the provider/model output and parser evidence. The provider may return
fragment IDs only; it may not synthesize coordinates or evidence text.

## Database migrations

Implement forward-only PostgreSQL migrations:

- **V4: document logical and version entities**
  - `documents`, `document_versions`
  - organisation FKs and composite document/version FKs
  - SHA-256 length/check constraints
  - status constraints and indexes
- **V4 initial processing outbox**
  - one unique queued `document_processing_jobs` row per version and job type
  - completion retries cannot enqueue duplicate jobs
- **V5: durable worker state**
  - extend `document_processing_jobs` with claims, leases, retry counters and
    abandoned-job recovery fields
  - `document_parse_runs`
  - statuses, retry counters, lease owner/expiry, timestamps
- **V6: document content and source fragments**
  - `document_contents`
  - `document_source_fragments`
  - format-specific constraints and evidence hash
- **V7: extracted facts and fact review**
  - extraction runs
  - `extracted_facts`
  - original/extracted values and separate corrected/accepted values
  - immutable `fact_review_history`

Use `UUID` keys, UTC timestamps and composite organisation-aware foreign keys.
Do not add large source bytes or provider prompt text to the database.

Potential uniqueness constraints:

- `(organisation_id, document_id, version_number)`
- `(organisation_id, document_id, sha256)` for duplicate versions
- `(organisation_id, document_id, original_filename?)` is not sufficient and
  must not be used for content identity
- `(organisation_id, document_version_id, fragment_key)`
- `(organisation_id, document_version_id, idempotency_key)` for initiation

Database constraints should prevent tenant mismatches across every join.
Delete behavior must retain audit history and derived references as decided by
retention policy; do not use unrestricted cascades that silently remove
provenance.

## Slice 1 - Supabase bucket and storage configuration

### Backend and infrastructure

Backend classes/components:

- extend `DocumentStorage` with object-specific signed upload/download operations
- extend `StorageKey` to contain organisation, document and version IDs
- add `SupabaseDocumentStorage` implementing `DocumentStorage`
- add `SupabaseStorageProperties` and `DocumentUploadProperties`
- add an HTTP/REST adapter for the chosen Supabase Storage API
- add storage health diagnostics that never expose credentials or signed URLs

The storage key format must contain server-generated IDs only, for example:

```text
organisations/{organisationId}/documents/{documentId}/versions/{versionId}/source
```

Never use `originalFilename` in a key.

Database migrations:

- add storage key, hash and version metadata columns in V4

Configuration/secrets:

- `SUPABASE_URL` server-only
- `SUPABASE_SERVICE_ROLE_KEY` or a least-privileged server credential
- `SUPABASE_STORAGE_BUCKET=company-documents`
- signed upload/download expiry
- maximum upload size and allowed content type mapping

Do not put privileged credentials in `VITE_*` variables or log them.
Keep `VITE_SUPABASE_*` limited to public Auth client configuration.

Bucket setup:

1. Create the private `company-documents` bucket.
2. Enable public access as disabled.
3. Configure bucket MIME restrictions for PDF, XLSX, CSV and DOCX MIME values
   only, plus any canonical MIME aliases approved for the formats.
4. Configure a reproducible bucket file-size limit matching the backend
   application limit.
5. Keep the bucket private and disable public list/download operations.
6. Prefer signed upload URLs restricted to the exact object path and short
   upload method/expiry. Do not issue a general bucket capability.
7. Document setup in `README.md` or a dedicated operations section as SQL,
   dashboard or migration-equivalent instructions that can be replayed.

Use a private configuration default and environment override for size limits.
The repository has no approved numeric upload limit; the implementation must
not claim that a value is an accounting or product decision before sign-off.

Signed URL limitations:

- URLs are short-lived and are not permanent access tokens.
- Supabase signed upload tokens currently have a provider-defined lifetime of
  two hours; the Storage API used here does not permit the application to
  shorten that upload-token lifetime. Report the actual expiry and use the
  configured shorter expiry only for signed download URLs.
- A signed URL can continue to work until expiry if the token was disclosed
  before it is invalidated by storage state.
- Revocation is not reliably achievable per URL; deletion/removal of the object
  or credential/key rotation is the operational containment mechanism.
- Never log upload/download URL values or include them in API Problem Details.
- Download URLs are issued only after a fresh organisation permission check.

Security concerns:

- exact object path; no user-controlled key
- private bucket
- server-only privileged credentials
- short expiry
- no cross-tenant URL issuance
- no URL logging

Acceptance criteria:

- a private bucket exists and public access is disabled
- setup is reproducible from documented commands/configuration
- only server-generated organisation/document/version keys are accepted
- restricted MIME and size configuration are observable
- signed URL expiry is enforced

Tests:

- fake storage implementation for backend contract tests
- key format and tenant prefix tests
- signed upload/download expiry and exact-key tests
- signed URL/non-secret log tests
- configuration validation tests

## Slice 2 - Authorised upload initiation and completion

### Backend classes/components

- `DocumentApplicationService`
- `DocumentController`
- `DocumentRepository`
- `DocumentVersionRepository`
- `DocumentUploadRequest/Response`
- `DocumentUploadService`
- `DocumentHashService`
- `FileValidationService`
- `DetectedFileType`
- `DocumentNotFoundException`
- `UnsupportedDocumentException`
- `UploadTooLargeException`

### API contracts

All routes use `/api/v1/organisations/{organisationId}`.

`POST /documents/upload-requests`

- authorise `ANALYSE`
- accept logical document/workflow selector, original filename, declared content
  type and declared size
- accept an optional `Idempotency-Key` header
- validate file size before storage capability issuance
- create document and version metadata in `PENDING_UPLOAD`
- return version ID, object key, signed upload URL, HTTP method/headers, expiry,
  status and correlation ID

`POST /documents/{documentId}/versions/{versionId}/complete`

- authorise `ANALYSE`
- confirm object existence and declared metadata
- retrieve/stream only the authorised object for backend validation
- detect actual MIME and signatures
- calculate SHA-256
- verify size and reject malformed/unsupported content
- persist detected type, size and hash
- reject or mark terminal duplicate handling
- create a processing job transactionally

`GET /documents`

- authorise `VIEW`
- tenant-scoped pagination and optional workflow/status filters

`GET /documents/{documentId}`

- authorise `VIEW`
- return document and version summary

`GET /documents/{documentId}/versions/{versionId}`

- authorise `VIEW`
- include metadata and processing status, but never storage credentials

`GET /documents/{documentId}/versions/{versionId}/download`

- authorise `VIEW`
- return a short-lived signed download URL

Preserve the success envelope and use the existing Problem Details contract.
Cross-tenant or missing IDs should not disclose whether a resource exists.

### Validation rules

Trust no filename extension or browser MIME:

- enforce a normalised frontend size guard
- enforce a backend size guard before and after upload
- enforce storage bucket size
- detect format by signature and magic bytes
- validate container structure
- reject executable/polymorphic or malformed structures
- map only the approved PDF, XLSX, CSV and DOCX MIME types
- reject password-protected, encrypted or unreadable documents visibly
- set resource limits for decompression, entry count, text size and parser time
- do not accept a format whose parser has no implementation

CSV encoding and delimiter detection must be bounded and tested.
XLSX formula/ZIP bombs and PDF page/image dimensions must be bounded.
DOCX unsupported features are not evidence; missing text must be unresolved.

Duplicate and idempotency behavior:

- upload initiation includes an idempotency key persisted with organisation,
  document selector and version
- replaying the same key returns the same initiation result without creating
  a second version
- completion calculates SHA-256 server-side
- reprocessing or completing the same version is idempotent
- a repeated hash within the same logical document is returned as the existing
  completed version and must not enqueue duplicate work
- a hash reused across different logical documents is a distinct version
  only if product workflow semantics require it
- storage object deletion must not leave processing marked successful

Frontend and backend size limits must match. The bucket limit must not be weaker
than the backend limit.

### Tests

- authorisation before upload capability issuance
- cross-tenant initiation/download denial
- frontend and backend size boundaries
- magic-byte/MIME mismatch and extension spoofing
- valid/invalid PDF, XLSX, CSV and DOCX
- malformed ZIP, PDF and container resources
- hash mismatch/recompletion
- duplicate and replay idempotency
- server-only privilege and signed URL secrecy

Acceptance:

- no file is processed without successful type/size/hash validation
- unsupported/malformed files have stable failed states
- public download/storage credentials are never returned
- retries do not duplicate versions or jobs

## Slice 3 - Persistent asynchronous processing

### Backend classes/components

- `DocumentProcessingJob` entity/repository
- `DocumentProcessingJobRepository`
- `DocumentJobClaimService`
- `DocumentProcessingWorker`
- `DocumentProcessingScheduler`
- `DocumentProcessingOrchestrator`
- `ParserRegistry`
- `OcrRegistry`

Use a database-backed job table and bounded worker, not fire-and-forget `@Async`.
Processing survives backend restarts.

Job fields include:

- organisation, document and version IDs
- job type
- status
- attempt count
- max attempts
- worker/lease owner
- lease expires at
- next retry at
- correlation ID
- parser/OCR/extractor versions
- safe public error code/detail
- timestamps

Claim jobs transactionally using PostgreSQL `FOR UPDATE SKIP LOCKED` or an
equivalent short database transaction. Set a lease and attempt before work.
Workers process one bounded job at a time.

Recovery:

- expired leases become eligible again
- abandoned jobs increase attempt count and retry
- a scheduled sweeper recovers stale `PROCESSING` jobs
- retry delay is bounded and exponential
- terminal `FAILED` is visible and safe
- manual retry requires `ANALYSE` permission and creates a new attempt, not a
  fake success
- cancelled jobs stop before parser/extractor side effects

Processing stages should be idempotent by version and run identities:

- `VALIDATE`
- `OCR` if required/available
- `PARSE`
- `EXTRACT`

The orchestrator can persist the stage/run as separate job types or a state
machine over the same job. Do not use a large external broker unless future
architecture explicitly requires it.

Workflow integration:

- processing updates document/version status
- successful parse with facts awaiting review moves the existing document stage
  to `AWAITING_REVIEW` where a workflow is linked
- terminal parser failure sets a visible document failure and workflow
  `NEEDS_CHANGES` or `FAILED` only through existing transition rules
- retries and fact completion remain tenant-scoped

Configuration:

- worker enabled/disabled
- poll interval
- lease duration
- max attempts
- retry delays
- max concurrent jobs
- parser/OCR timeouts

Tests:

- claims are exclusive
- restart/expired lease recovery
- retry backoff and attempt limit
- duplicate completion does not duplicate parse/fact runs
- cancellation
- safe terminal error detail
- worker and job rows tenant constraints

Acceptance:

- kill/restart does not lose or permanently orphan jobs
- abandoned jobs are reclaimed
- no processing is performed only in memory
- a repeat of the same version is idempotent

## Slice 4 - Parser and OCR adapter design

### Parser interfaces

Define format-neutral ports:

```text
DocumentParser
  ParsedDocument parse(DocumentParseInput input)
DocumentParserRegistry
OcrAdapter
  OcrResult ocr(DocumentVersion version, ScanHints hints)
```

Implement format-specific parsers only for formats already approved:

- PDF text parser
- XLSX workbook parser
- CSV parser
- DOCX parser

Optional `TikaMimeDetector` or equivalent may assist MIME detection, but file
signatures and container validation remain independent and authoritative.
Do not add formats silently.

Parser output must include:

- canonical text
- parser-generated ordered fragments
- page/sheet/row/column/paragraph coordinates
- language/encoding metadata
- text and layout limitations
- parser status and warnings

### OCR

`OcrAdapter` is a replaceable implementation. The MVP implementation invokes
OCRmyPDF with Tesseract locally in the backend worker. It returns page text
only for requested source pages, then the worker creates page anchors from
those returned page numbers. OCR availability is a job result, not an assumed
property of PDFs.

- a text PDF may use text layout extraction
- a scanned PDF must use OCR if enabled and available
- OCR intentionally disabled means `OCR_REQUIRED`, never falsely `COMPLETED`
- enabled OCR with a missing or failed runtime produces a visible processing
  failure
- OCR text retains page number and bounded text positions
- OCR command, language packs and runtime versions are backend deployment
  configuration; no external OCR credentials are used
- processing is bounded by the existing OCR timeout plus output size,
  character and single-worker limits

See `docs/ocr-setup.md` for runtime installation, configuration and a smoke
test. Automated tests use a fake command runner and do not require local
Tesseract/OCRmyPDF binaries.

### Parser/OCR dependencies

Proposed libraries are implementation choices subject to compatibility:

- PDF: Apache PDFBox or equivalent
- XLSX/DOCX: Apache POI or equivalent
- CSV: an established streaming parser
- OCR: OCRmyPDF with Tesseract (local runtime)

OCRmyPDF and Tesseract are system/runtime dependencies, not Maven libraries.
Install them in the same execution environment as the backend worker.

Tests:

- per-format representative and malformed fixtures
- text layout and source location fixtures
- scanned PDF extraction through a fake OCRmyPDF command runner
- valid PDF page anchors and OCR output page-count checks
- disabled/missing OCR runtime behavior
- parser timeout/resource exhaustion
- parser/cross-version isolation

Acceptance:

- parser can be replaced behind a stable interface
- every returned fragment has a real parser location
- unsupported/missing OCR has a visible failure
- fixture extraction is deterministic

## Slice 5 - Fact extraction and evidence validation

### Backend classes/components

- `FactExtractor` provider-neutral interface
- mock deterministic extractor for tests
- optional Gemini adapter only after provider/model and residency approval
- `FactExtractionRequest/Result`
- `ExtractionSchemaRegistry`
- `ExtractedFactValidator`
- `SourceEvidenceValidator`
- `ExtractionApplicationService`

The provider-neutral schema must not depend on Gemini or vendor classes.
If Gemini is used, it receives only permitted text/fragments and must reference
parser fragment IDs. Vendor prompts and document instructions are untrusted;
allowlisted tools only.

Before persistence:

1. validate JSON shape and schema version
2. validate fact type, confidence, units/currency/period
3. require evidence unless the fact is an explicitly user-entered fact
4. validate every fragment reference belongs to the same organisation/version
5. validate evidence quote exactly or by a documented canonicalization/hash
6. reject unknown IDs, fabricated locations and unsupported values
7. store the extraction run and provider/model/schema versions

Malformed provider output is `FAILED` or rejected facts, not partial silent data.
Rate limit, timeout and malformed output use bounded retries and safe details.

### Current extraction pipeline and operational metrics

The worker parses the complete supported document, keeps parser-generated
fragment IDs and anchors, then divides the fragments into character-bounded
chunks (default 16,000 characters). Long fragments are sliced without changing
their parser anchor. Chunks are sent independently and sequentially per job;
the existing bounded document worker limits concurrent jobs. Transient Gemini
failures are retried with exponential backoff (default three attempts, 1 second
base delay). A chunk that still fails is counted and the version ends in
`PARTIAL` if other work completed; it is not shown as fully successful.

The version summary/status responses persist and expose total pages, pages
parsed, pages with no direct text, pages processed by OCR, total/processed/
failed chunks, generated/accepted/rejected facts and rejection counts by
reason. The Documents interface shows this progress alongside the status.
Metrics are updated as chunks finish. `pagesWithoutText` describes the
pre-OCR parse, so an OCR-processed page may also be counted there.

The Gemini prompt requests company identity and reporting context, financial
performance, balance-sheet and cash-flow data, costs, company-specific
operational drivers, and management commentary. Forecasts and targets are
classified as management-stated, not historical reported values. Candidate
facts must cite an existing fragment and verbatim quote; the validator also
checks the extracted value appears in that quote. Facts repeated across chunks
or reprocessing runs are deduplicated while distinct source evidence is kept.
Human corrections remain separate from the original extraction.

Defaults can be adjusted with `DOCUMENT_EXTRACTION_CHUNK_CHARACTERS`,
`DOCUMENT_EXTRACTION_CHUNK_RETRY_ATTEMPTS` (1-5), and
`DOCUMENT_EXTRACTION_RETRY_BASE_DELAY_MS`. Chunk size is character-based, not
model-token-based, and should be evaluated for the approved model before
production use.

To reprocess an existing version, use the authenticated Documents UI
**Reprocess** action or call
`POST /api/v1/organisations/{organisationId}/documents/{documentId}/versions/{versionId}/reprocess`
with a user authorised for analysis. This reuses the same uploaded version and
unchanged parser fragments, resets its terminal processing job, and creates no
new document version. Facts are deduplicated and new source evidence is
appended, so this operation is safe to repeat and does not require re-uploading
BLK or Senus. Check the persisted metrics and `PARTIAL` status after processing.
The operation does not guarantee more facts if the document has no parseable
text, OCR is unavailable, or the approved extractor is disabled.

Tests:

- valid structured output
- malformed/truncated JSON
- unknown fragment ID
- cross-document fragment ID
- fabricated page/cell/row/paragraph
- quote mismatch
- unsupported currency/unit/period
- prompt-injection text
- provider timeout/rate limit
- repeat extraction idempotency
- multiple chunks and cross-page facts
- multiple facts in a chunk and narrative facts
- duplicate facts with retained source evidence
- failed chunk, transient retry and partial-document metrics
- extracted value absent from the source quote

Acceptance:

- no fact is persisted without validated evidence
- no source coordinate is invented
- extraction schemas are versioned
- live provider calls are excluded from regular CI

Migrations V8-V10 add persisted processing metrics/`PARTIAL` status,
financial fact category/type, and additional evidence for deduplicated facts.

## Slice 6 - Fact review and audit history

### Backend classes/components

- `ExtractedFact`
- `ExtractedFactRepository`
- `FactReviewHistory`
- `FactReviewRepository`
- `FactReviewService`
- `FactReviewController`

### API contracts

`GET /documents/{documentId}/versions/{versionId}/facts`

- authorise `VIEW`
- filter by status/type and paginate
- include original value, normalized value, current accepted/corrected value,
  evidence, confidence and review status

`POST /documents/{documentId}/versions/{versionId}/facts/{factId}/review`

- authorise `ANALYSE`
- action: `ACCEPT`, `REJECT`, or `CORRECT`
- corrected value is required for `CORRECT`
- correction reason is required for `CORRECT`
- optional rejection/correction comment
- review operation is tenant-scoped and idempotent by request key

Immutable audit history records:

- organisation/document/version/fact
- reviewer user ID
- actor role at time of action
- action
- original extracted value
- corrected/accepted value
- reason/comment
- timestamp
- extraction/version/review request correlation ID

Preserve the originally extracted value even after correction.
Do not destructively overwrite extraction or history.

Role policy:

- all roles may view
- `OWNER`, `ADMIN`, `ANALYST` may review/correct
- `VIEWER` cannot review
- document replacement/retry/deletion uses the existing `ANALYSE` or
  `ADMINISTER` policy based on the action; this must be consistent and tested

Tests:

- accept/reject/correct state transitions
- corrected value and reason
- immutable history
- cross-tenant fact review denial
- viewer denial
- replay/review idempotency
- stale fact version/reprocessing behavior

Acceptance:

- original and current values are independently visible
- every state-changing review has actor/timestamp/reason
- unauthorised users cannot mutate facts

## Slice 7 - Tenant document/workflow APIs

### Backend classes/components

- document controller/application/repositories
- workflow-link application service
- document status projection DTOs
- source fragment/evidence DTOs
- review DTOs
- pagination conventions consistent with existing API practices

Workflow links are optional in the first vertical slice but must use existing
workflow and stage entities. Processing should not call workflow transitions
directly outside the existing `WorkflowTransitionService`.

Potential endpoints:

- list/create upload request
- list documents
- get document/version status
- list parse runs/facts
- get signed download URL
- retry failed version processing
- cancel pending processing
- create/replace version
- review facts

### Document deletion API and lifecycle

`DELETE /api/v1/documents/{documentId}` requires a valid bearer token and
`ADMINISTER` permission (`OWNER` or `ADMIN`). It accepts no organisation ID;
the service derives the tenant from the stored document and authorizes against
that organisation. A missing document returns 404, and a user without
membership or permission receives the existing 403 response. Repeating the
request is idempotent.

The initial response is HTTP 202 with lifecycle status `DELETION_PENDING`.
The durable worker deletes each version's Storage object first, then removes
version-scoped review history, evidence, validation failures, content, facts,
extraction/parse records, ingestion jobs and versions in one tenant-scoped
PostgreSQL transaction. The parent document and deletion job remain as minimal
tombstones; the document's display name, workflow association and creator are
scrubbed when cleanup completes. HTTP 200 is returned for a later request once
the status is `DELETED`.

Storage and PostgreSQL are not treated as one transaction. If Storage is
unavailable, the document remains pending, `deletionErrorCode` reports a safe
code, and the persistent job retries with bounded exponential backoff. A
repeated DELETE request can request an immediate retry. Outstanding signed
upload capabilities are allowed to expire (up to two hours for the current
Supabase adapter) before object removal, preventing a valid upload from
recreating a deleted object. Pending documents cannot accept uploads, new
processing jobs, downloads, reviews, or worker results.

Extracted facts and source evidence are version-scoped in the current schema,
so removing a document does not delete records from other documents or
organisations. No financial assumption/model-value entities currently exist;
therefore there is no model data to flag for review. If such dependent values
are introduced later, deletion must invalidate or flag them before that model
is used.

Security concerns:

- organisation ID from path and authenticated membership
- authenticated subject, never client owner/user
- scoped repository lookups
- composite FKs
- pagination filters
- no object ID-only lookup
- no signed URL without fresh authz
- safe 404/403 policy

## Slice 8 - Frontend integration

### Files/components

Replace the Documents placeholder route with feature code:

```text
frontend/src/features/documents/
  DocumentPage.tsx
  components/DocumentUpload.tsx
  components/DocumentList.tsx
  components/DocumentStatus.tsx
  components/DocumentPreview.tsx
  components/FactReviewTable.tsx
  components/FactEvidence.tsx
  documentTypes.ts
  documentApi.ts
  documentHooks.ts
```

Add methods to `frontend/src/services/api.ts` or a document feature client.
The existing `ApiClient` should gain multipart-compatible or signed-upload
support without exposing privileged credentials.

### UI behavior

- organisation-aware upload picker
- frontend max-size and format validation
- upload progress via `XMLHttpRequest` or `fetch` with progress support
- cancellation
- processing status and retry controls
- visible states: pending, validating, queued, processing, awaiting review,
  completed, failed, cancelled
- poll status at a bounded interval or refresh after the user action
- document preview using a backend-issued short-lived download URL
- CSV/XLSX/DOCX/DOCX source text through feature API where no native preview
- PDF page preview and source anchor navigation
- XLSX sheet/cell highlight representation
- CSV row/column highlighting
- DOCX stable paragraph/section highlight representation
- accept/reject/correct dialog and correction reason
- stale result and retry states
- accessible loading/error/empty/status announcements

No UI-only role check is authoritative. Render controls from server capabilities
where available and always enforce the backend role.

### Tests

- upload progress and cancellation
- size/type preflight
- status transitions and polling
- signed download link expiry handling
- preview no evidence/invald anchor handling
- accept/reject/correct
- validation/reason requirements
- tenant switch clearing document state
- 401/403 API handling
- keyboard and accessibility

Acceptance:

- a supported upload completes and reaches visible processing status
- unsupported or malformed files fail safely
- preview opens only a valid tenant-scoped source
- fact review preserves original and corrected values
- no privileged credentials or signed URL values are rendered into logs

## Security requirements

- JWT verification remains Spring Security authority
- organisation membership/role is checked before every upload/review/download
- every tenant row has `organisation_id`
- repository queries and updates include organisation scope
- storage keys contain server-generated IDs only
- browser MIME/filename is never authoritative
- service-role credentials remain server-only
- signed URLs are short-lived and never logged
- parser resource limits and timeouts
- prompt text in documents is untrusted
- extraction providers receive allowlisted, scoped fragment text only
- file deletion and retention are audited
- safe error detail and correlation ID
- secret scanning includes backend `.env` and build artifacts

## Test strategy

### Unit and parser tests

- format signature, MIME and size validation
- PDF text/scanned fixture, XLSX, CSV and DOCX fixtures
- parser source fragment generation
- SHA-256 and duplicate handling
- extraction schema and evidence validation
- job claim/retry logic
- fact review history

### Database/integration tests

- Flyway migrations from empty PostgreSQL
- H2 supplemental tests for local speed
- tenant-aware repository and composite FK tests
- cross-organisation document/version/fact/job denial
- storage metadata/DB consistency
- mock Supabase Storage implementation

### API tests

- upload authorization and signed URL issuance
- complete/failed file flow
- status/download APIs
- retry/cancel/review operations
- RFC 9457 and correlation IDs
- 401/403/404 behavior

### Security tests

- JWT and role enforcement
- path and key traversal
- MIME/signature mismatch
- oversized, malformed and resource-exhausting files
- secret scan and signed URL log/response scan
- parser prompt-injection handling
- XLSX formula injection and CSV/Excel escaping

### End-to-end tests

Add browser tests after the document feature route exists:

1. sign in and select organisation
2. initiate upload
3. complete backend validation
4. observe worker processing with mock parser/extractor
5. open source preview
6. accept/correct/reject a fact
7. verify audit history and workflow status
8. verify a second organisation cannot see or download the resource

Regular CI must remain deterministic and mock storage, OCR and AI.

## CI gates

Phase 2 is complete only when:

- `frontend: npm run lint`
- `frontend: npm run typecheck`
- `frontend: npm test`
- `frontend: npm run build`
- `backend: mvn test`
- PostgreSQL migration/integration profile passes
- parser fixture suite passes
- secret/dependency scanning passes
- cross-tenant document, fact and signed URL tests pass

A gated live Supabase smoke test may use an isolated non-production project.
A live Gemini/OCR smoke test is optional, cost-limited and never regular CI.

## Missing or inconsistent Phase 0/1 decisions

The following require explicit decisions or implementation cleanup:

1. The overall upload limit is set to 20 MiB and enforced by the backend and
   bucket setup. Per-format limits remain undefined. Frontend size validation
   is part of the remaining upload experience.
2. The initial fact schema is versioned and validates primitive values,
   periods, confidence, source fragment IDs and evidence. The final accounting
   fact taxonomy and unit/currency mappings still need product and finance
   approval.
3. The Gemini adapter is gated and disabled by default. Exact model, EU
   processing, retention, evaluation baseline and spend limits remain
   unresolved; do not enable it for real documents until approved.
4. OCRmyPDF/Tesseract is the selected local OCR provider. Install the runtime
   and approved Tesseract language packs in the backend execution environment;
   verify CPU, memory and temporary-disk limits for the target deployment.
5. Supabase Storage is configured by reproducible instructions and the
   backend adapter checks bucket readiness. A live upload/download smoke test
   against an isolated Supabase project remains outstanding.
6. Supabase region and production residency remain unresolved.
7. Document and audit deletion propagation/retention policy is provisional.
8. There is no Phase 1 verification document in `docs/`; implementation
   state should not be inferred from the Phase 1 plan alone.
9. `OrganisationMember` does not expose an explicit active status. Confirm
   inactive-membership behavior if that state is introduced.

## Implementation sequence and remaining work

1. Complete — V4 document/version migrations and domain repositories.
2. Complete — extend `StorageKey` and `DocumentStorage` for signed operations.
3. Complete — implement `SupabaseDocumentStorage` and bucket configuration
   guidance.
4. Complete — implement upload initiation/completion, server-side hash and
   file validation.
5. Complete — add V5 persistent processing jobs and the safe worker/scheduler.
6. Complete — add PDF, XLSX, CSV and DOCX parsers with source anchors.
7. Complete — add the OCR interface, local OCRmyPDF/Tesseract adapter, bounded
   subprocess execution and explicit disabled/unavailable behavior.
8. Complete — add V6 parse-content/source-fragment migrations and validation.
9. Complete — add the mock fact extractor and extraction-schema validation.
10. Complete but disabled — add the optional Gemini adapter; provider approval
    is still required before enabling it.
11. Complete — add V7 extraction/fact/review migrations and tenant-scoped
    review APIs.
12. Complete — integrate processing/review states with the existing workflow.
13. Complete — implement the frontend upload, status, preview and fact-review
    experience; frontend tests, lint, typecheck and production build pass.
14. Complete for local automated suites — 90 backend H2 tests and frontend
    tests, lint, typecheck and production build pass. Document deletion adds
    V11, a persistent Storage cleanup worker, tenant-scoped transactional
    finalization, and OWNER/ADMIN UI controls. Still run the production
    PostgreSQL migration/integration profile and gated live Supabase Storage
    smoke test.

## Genuinely necessary questions

1. Should the initial release enforce per-format limits in addition to the
   implemented 20 MiB overall limit?
2. What additional Tesseract language packs should the MVP deployment support?
3. What fact taxonomy and unit/currency/period mappings should replace or extend
   the implemented versioned primitive extraction schema, and who approves it?
