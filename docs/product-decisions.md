# Product and Infrastructure Decisions

These are the initial product decisions for the Assiduous Financial Plan
Assessment. A decision marked **Proposed — validate** is a design input for
review, not an approved accounting, tax or legal policy. No real company
financial data is included in this document.

## Product scope

| Area | Initial decision | Notes and validation |
|---|---|---|
| Target companies | Senus PLC and BLK Global PLC | These names define initial discovery/pilot scope only. Do not infer or seed financial facts; use source documents supplied or approved for the work. |
| Modelling basis | IFRS-oriented | This is not a claim of IFRS compliance or an audit opinion. Finance/accounting reviewers must agree the supported policies and presentation. |
| Historical periods | Three financial years | Define as the three most recent completed financial years for a model's configured fiscal calendar; confirm treatment of short/transition periods. |
| Forecast periods | Five financial years | Forecast annually from the forecast start, with explicit opening balances and assumptions. |
| Current-year budget | Twelve months | Use the configured current financial year; document allocation from annual drivers and partial-year actuals. |
| Financial year end | Configurable per company/model | Store fiscal calendar and effective dates. Confirm leap-day and changed-year-end handling before implementation. |
| Reporting currency | EUR and GBP | A model has a defined functional currency; reporting-currency conversion requires an approved rate source, rate date and translation policy. FX policy remains open. |
| Source document formats | PDF, XLSX, CSV and DOCX | Validate MIME type and file signature, not just extension. An overall 20 MiB upload limit is implemented; per-format limits remain undefined. Scanned PDF OCR uses the local OCRmyPDF/Tesseract adapter; English is the default language and additional language data must be installed explicitly. |
| Scenarios | Base, upside and downside | Base uses approved assumptions. Upside/downside are explicit, reviewable overrides against that same base version. |
| Financial statements | P&L, Balance Sheet and Cash Flow | Historical and forecast values must share consistent periods, line definitions, signs, units and provenance. |
| Model export | Excel financial model | Export only approved model/scenario versions; include source/version metadata and reconciliation checks. |
| Executive report | PowerPoint, fewer than five pages | Treat pages as slides for the initial template: one to four slides, generated only from approved model outputs. Confirm final template with pilot users. |

### Proposed modelling conventions requiring validation

These conventions are intentionally provisional. Store any accepted rate,
policy, formula or override as a versioned, attributable assumption. Never
silently apply a default that changes financial output.

| Topic | Proposed initial convention | Required review |
|---|---|---|
| Tax | Model tax as an explicit company/jurisdiction assumption by period. Separate accounting tax expense from cash tax paid where source data supports it; make loss carry-forward treatment explicit rather than inferring it. | Confirm jurisdiction, current/deferred tax treatment, losses, timing and cash payment rules with a qualified tax/accounting reviewer. No tax rate is supplied here. |
| Debt and interest | Roll debt from opening balance plus draws less principal repayments. Model facility, rate, maturity and repayment schedule explicitly. Use a documented average-balance interest convention initially and avoid circular debt/interest calculations in the MVP. | Confirm whether rates are fixed/floating, fees, payment timing, covenant treatment, foreign currency and whether the chosen balance convention fits each facility. |
| Working capital | Forecast trade receivables, inventory and trade payables using explicit DSO, DIO and DPO assumptions against approved revenue/COGS bases. Keep cash and financing debt outside operating net working capital; expose other operating balances separately. | Confirm line mapping, seasonality, VAT/tax balances, accruals, customer/supplier terms and how non-trade balances are treated. |
| Revenue recognition | Use IFRS 15 concepts: identify performance obligations and recognize revenue when/as control transfers, using contract/source evidence and a reviewed classification. Do not let an agent choose point-in-time vs over-time treatment without user review. | Confirm contract types, principal/agent, variable consideration, contract assets/liabilities, recognition pattern and cut-off for each target company. |

## Infrastructure decisions

| Area | Decision | Rationale and implementation boundary |
|---|---|---|
| Initial AI provider | Gemini | A gated adapter implements the provider-neutral extraction interface and is disabled by default. Select and approve a specific model only after structured-output quality, security, cost and EU data-processing terms are checked. |
| Provider independence | Keep AI calls behind a provider-neutral Java interface and application-owned request/response schemas. | Business modules do not depend on vendor DTOs. The Gemini adapter is gated behind the provider-neutral interface; do not add a multi-provider router/framework before a real requirement. |
| Relational database | Supabase PostgreSQL | It is managed PostgreSQL and works with the existing JDBC, JPA and Flyway setup. The browser does not connect directly to the database. Use TLS (`DB_SSL_MODE=require`) for hosted connections. |
| Authentication | Supabase Auth using email/password sign-in and public sign-up, with JWT validation and organisation-level authorisation in Spring Boot. | Reuse the selected Supabase identity platform while keeping API authorization authoritative. The backend validates JWTs and reads roles/memberships from PostgreSQL. Initial roles are `OWNER`, `ADMIN`, `ANALYST` and `VIEWER`; member invitations and onboarding policy remain to be decided. |
| OCR provider | OCRmyPDF with Tesseract, executed locally by the backend worker | No OCR cloud provider is used. Runtime installation and language packs are backend deployment dependencies; see `docs/ocr-setup.md`. Processing is timeout-, output- and concurrency-limited. |
| File storage | Private Supabase Storage bucket `company-documents`; store object keys and metadata in PostgreSQL. | The backend adapter issues short-lived, object-specific capabilities only after authorization and never exposes the service-role key to Vite. The bucket setup and 20 MiB restrictions are documented; a live non-production smoke test remains outstanding. |
| Region and data residency | Prefer EU regions for application, database, storage, backups and observability. | Reduce cross-region transfer and latency. Confirm Supabase region availability and Gemini inference/data-retention location/terms before uploading real financial documents; EU deployment is a preference pending that verification. |
| Document retention | Proposed default: retain while the organisation's account is active. On an authorised deletion request, remove active document binaries and derived content; expire backup copies within 30 days. Do not retain indefinitely. | The 30-day backup window is a provisional operational target, not a legal guarantee. Confirm deletion propagation, legal holds, customer contracts and backup-provider capabilities before production. |
| Audit retention | Proposed default: retain immutable audit metadata (actor, action, resource/version, timestamp and decision) during the account term and for 12 months after termination; then delete or anonymise unless a documented legal hold applies. Exclude document bodies, credentials and unnecessary prompt text. | The 12-month post-termination period is provisional. Confirm statutory/contractual needs, exportability, legal holds, and deletion/anonymisation with privacy/legal reviewers before production. |
| Schema migrations | Keep Flyway and apply versioned SQL migrations to Supabase PostgreSQL. | Supabase is PostgreSQL; Flyway is independent of whether the database is local or hosted. Rehearse migrations against PostgreSQL and use a controlled deployment identity/process. Do not also edit production schema manually. |
| API errors | Adopt RFC 9457 Problem Details for API error responses; retain the current success envelope until a separate API contract decision is made. | Standard fields improve machine-readable client errors. Backend errors use Problem Details with a stable application code and correlation ID; the existing `ApiResponse` success envelope remains in use. |
| API versioning | Use `/api/v1` for public application endpoints. | The health endpoint already uses this prefix. Keep versioning at the route boundary and add compatibility/deprecation policy when external clients exist. |

## Current implementation boundary

The repository has Supabase Auth JWT verification, PostgreSQL-backed
organisation membership and role authorization, workflow state persistence,
and tenant-scoped document APIs. Flyway migrations V1-V7 implement document
versions, durable processing, source anchors, extracted facts and review
history. Supported document formats are parsed with PDFBox, Apache POI and
Commons CSV; scanned PDFs use the local OCRmyPDF/Tesseract adapter. The
backend runtime must have OCRmyPDF and the configured Tesseract language data
installed. The Gemini adapter is disabled pending model and data-processing
approval. Automated backend and frontend checks pass; live Supabase Storage
configuration still requires verification against a non-production project.

### Decisions still to confirm

1. IFRS policy details and the proposed tax, debt, working-capital and revenue
   conventions, with accounting/tax review.
2. Functional currency, FX rate source, translation policy and rounding.
3. Exact Gemini model, EU processing region, retention terms, evaluation
   baseline and spend limits.
4. Supabase EU project region, membership invitation/onboarding flow, any
   per-format upload limits and production Storage access policy.
5. Additional OCR languages and deployment-specific CPU/memory/temp-disk
   limits beyond the enforced processing timeout and output limits.
6. Numeric document, backup and audit retention schedules, legal holds and
   deletion obligations.
7. Accepted source-document samples, output templates, company-specific
   accounting mappings and pilot-user approval roles.
