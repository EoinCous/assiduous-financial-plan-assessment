# Testing Strategy

This strategy applies to the planned application; most domain, AI, workflow
and frontend tests do not exist yet. Keep normal CI deterministic and
independent of Gemini, Supabase credentials and public network availability.

## Fixture policy

### Public company document fixtures

- Select annual reports, interim reports and sample filings from issuer
  investor-relations sites or official public filing sources for Senus PLC and
  BLK Global PLC only after confirming the source and applicable reuse terms.
- Do not commit full copyrighted reports or redistribute source documents
  without permission. Prefer a fixture manifest containing source URL,
  publication/date metadata, retrieval hash, relevant page/table/cell anchors,
  expected schema labels and the rights/review status. Store permitted,
  minimized excerpts or licensed fixtures separately and document access.
- Use a small, manually reviewed set spanning PDF text, scanned PDF where
  permitted, XLSX, CSV and DOCX, including poor scans, missing columns,
  different currencies/units, restatements and ambiguous labels.
- Keep any company document or extracted values out of production seeds,
  screenshots, logs and public CI artifacts. Never fabricate facts for either
  target company.

### Synthetic financial-model fixtures

- Use generated, clearly labelled test-only inputs to exercise formula paths
  and known accounting identities. These are not representations of Senus PLC,
  BLK Global PLC or any real company and must never be seeded into development
  or production business data.
- Keep fixture inputs small and auditable: opening balances, transactions or
  statement line values, periods, currency, assumptions and expected totals.
  Record the derivation of each expected result independently of the
  production calculation implementation.
- Include normal, zero, negative, missing, extreme-but-valid, rounding,
  currency/unit, short fiscal year, leap year and monthly/annual boundary
  cases. Build property-style invariant loops from deterministic seeded cases
  before adding a property-testing dependency.

## Test layers

### AI extraction validation

- Unit-test each provider adapter against the application-owned structured
  output schema using mocked Gemini responses; validate types, allowed units,
  period/currency fields, confidence bounds and required source anchors.
- Validate every returned source reference against the parsed document's
  available page/table/cell/span map. Reject unknown document IDs, fabricated
  anchors, unsupported currencies and facts with no evidence unless explicitly
  marked as user input.
- Test malformed JSON, truncated output, ambiguous values, conflicting
  statements, prompt-injection text in documents, provider timeout/rate limit,
  retry limits, cancellation and idempotent reprocessing.
- Maintain a human-reviewed labelled evaluation set and measure field
  accuracy, source-anchor accuracy, abstention/uncertainty quality and
  unsupported-claim rate. Establish acceptance thresholds with reviewers
  before relying on model output; do not treat a successful API response as
  evidence of financial correctness.
- Keep live Gemini evaluations opt-in, cost-limited and free of confidential
  documents unless data-processing and residency review is complete. CI uses
  deterministic recorded responses.

### Financial calculation unit tests

- Test each pure Java schedule independently using `BigDecimal`: statement
  subtotals, working capital, PP&E/depreciation, debt, interest, tax,
  retained earnings, period allocation and scenario overrides.
- Test explicit signs, rounding, currencies/units, rate conventions, partial
  periods, missing inputs and boundary conditions.
- Keep expected values hand-calculated or independently derived. Verify that
  repeated calls with the same input and engine version are identical.
- No LLM output may become a financial total without deterministic validation
  and calculation.

### Three-statement reconciliation tests

Run all invariants for every historical/forecast period and for base, upside
and downside:

1. Assets equal liabilities plus equity within the documented rounding
   tolerance; a failed check is reported rather than plugged.
2. Opening cash plus cash-flow movement equals ending cash, and ending cash
   equals balance-sheet cash.
3. CFO + CFI + CFF equals net change in cash under the selected sign convention.
4. Retained earnings rolls from opening balance, net income, distributions and
   documented other movements.
5. Debt, PP&E, working capital, depreciation, interest and tax schedules tie
   to their associated statements without double counting.
6. Monthly periods aggregate to annual budget/forecast totals; currencies,
   units and fiscal periods are consistent.
7. Base scenario reproduces its approved base version; overrides change only
   their configured drivers and dependent amounts.

Include both valid fixtures and deliberately broken fixtures proving each
validator detects imbalance, missing opening cash, duplicate depreciation,
wrong sign, stale period and invalid scenario override.

### API integration tests

- Test JSON contracts, status codes, RFC 9457 errors, request validation,
  pagination, CORS, health/readiness and error correlation IDs.
- Test controllers, application services, persistence and Flyway migrations
  together. Continue using H2 for fast tests where suitable, but run a
  PostgreSQL integration profile in CI (for example via a CI PostgreSQL
  service or Testcontainers) to catch dialect, constraint and migration issues.
- Test Supabase connection configuration without printing credentials. A
  separately gated smoke test may connect to an isolated non-production
  Supabase project; regular CI must not depend on the live service.
- Test private upload/download authorization and DB/storage metadata
  consistency when storage support is implemented.

### Workflow approval tests

- Verify valid stage ordering, persisted status transitions, duplicate
  submission idempotency, retry/cancel behavior and process-restart recovery.
- Verify extraction, assumptions, historical statements, forecasts and report
  generation cannot cross an approval gate using unapproved or stale versions.
- Verify approval captures actor, role, time, decision, comments and exact
  version/hash; edits create a new version and invalidate dependent results
  where required.
- Verify rejected/failed output remains reviewable, cannot be silently marked
  successful and offers a safe correction/retry path.

### Security tests

- Test JWT signature/issuer/audience/expiry, membership roles and denial of
  cross-organisation object/API IDs. Repeat tenant isolation tests for list,
  read, edit, upload, export, workflow and approval operations.
- Test that `.env`, backend keys, Supabase service credentials and Gemini keys
  are ignored, absent from tracked files/build artifacts, and never returned
  by APIs or logged. Run secret scanning in CI and rotate any key ever
  committed.
- Test upload size/type/signature validation, path/key traversal, parser
  resource limits, malware handling and private object access. Treat embedded
  document instructions as untrusted prompt input; agents receive only
  allowlisted, scoped tools.
- Test CORS allowlists, authentication on protected routes, rate limits,
  authorization on signed URLs, safe error responses and no secret-bearing
  traces.
- Test XLSX formula injection and escaping/encoding in PowerPoint narratives
  and generated metadata.

## Frontend and end-to-end coverage

Add component tests for loading/empty/error states, traceable fact editing,
approval confirmations, validation messages and stale workflow updates. Add
browser E2E coverage for an authorised user completing the review gates with
mocked extraction/provider responses, then downloading versioned exports.
Include keyboard navigation and accessibility checks on tables, dialogs,
charts and status announcements.

## CI gates and current gaps

Recommended pull-request gates:

1. Frontend `npm run build` (TypeScript plus Vite production build).
2. Backend `mvn test` and PostgreSQL migration/integration profile.
3. API/schema and financial reconciliation suites.
4. Secret/dependency scanning and static analysis.
5. Browser E2E for the MVP workflow on protected preview deployments.

At present, the frontend has no test runner script, and backend tests cover
only health and CORS using H2. Implement test tooling alongside the first
domain vertical slice rather than adding unused testing dependencies during
Phase 0.
