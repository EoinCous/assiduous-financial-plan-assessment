# Assiduous Financial Plan Assessment — Development Plan

## 1. Project overview

### Purpose and users

Build a secure planning workspace for CFOs, CEOs, finance teams, management,
equity investors and credit providers. It should turn company source documents
and reviewed assumptions into traceable historical statements, deterministic
forecasts, scenarios and concise decision-support reports.

The application is a planning and analysis tool, not an autonomous accountant,
auditor, investment adviser or source of guaranteed financial outcomes. Users
remain responsible for reviewing and approving inputs and outputs.

### Core functionality

1. Upload company documents, securely store them and extract candidate facts
   with precise source locations.
2. Derive proposed business drivers and assumptions, with every value linked
   to source evidence or explicitly marked as a user input.
3. Build and reconcile three years of historical P&L, balance sheet and cash
   flow statements.
4. Generate a five-year forecast and a monthly budget for the current fiscal
   year using a deterministic calculation engine.
5. Compare base, upside and downside cases; show cash runway and funding needs.
6. Produce a reviewed PowerPoint executive report of fewer than five pages and
   an Excel model export.
7. Record execution history, validation outcomes, approvals and model versions.

### Recommended MVP boundary

Deliver one complete, reviewable workflow for one company/legal entity per
organisation: upload a supported document, review extracted facts and cited
assumptions, approve them, build/reconcile historical statements, generate
forecasts and scenarios, then export a concise report and workbook. Start with
a deliberately limited set of document formats and financial drivers, selected
with representative users before implementation. Show unsupported or
ambiguous inputs as unresolved rather than inventing data.

No sample company financials should appear as product data. Small, clearly
labelled fixtures may be used in automated tests only.

## 2. Existing architecture

### Repository structure observed

```text
.
├── backend/
│   ├── pom.xml
│   └── src/
│       ├── main/java/com/financialplanner/
│       │   ├── assumption/       # package marker only
│       │   ├── common/           # API envelope, error and exception advice
│       │   ├── config/           # CORS configuration
│       │   ├── document/         # package marker only
│       │   ├── financialmodel/   # package marker only
│       │   ├── health/           # implemented health controller
│       │   ├── organisation/     # package marker only
│       │   ├── reporting/        # package marker only
│       │   ├── scenario/         # package marker only
│       │   └── workflow/         # package marker only
│       ├── main/resources/
│       │   ├── application.yml
│       │   └── db/migration/V1__create_organisations.sql
│       └── test/
├── frontend/
│   ├── package.json
│   └── src/
│       ├── components/
│       ├── pages/
│       ├── services/api.ts
│       ├── App.tsx
│       ├── routes.ts
│       └── index.css
├── docker-compose.yml
└── README.md
```

### Implemented today

- Frontend: React 19, TypeScript, Vite, Tailwind CSS 4, React Router, Lucide
  React and Recharts are configured. `AppLayout` provides responsive
  navigation, `DashboardPage` contains empty states, and `PlaceholderPage`
  represents Documents, Assumptions, Financial Model, Forecast & Scenarios and
  Reports. `services/api.ts` reads `VITE_API_BASE_URL` and calls the health API.
  Recharts is installed but financial charts/data are not implemented.
- Backend: Spring Boot 3.5, Java 21, Maven, Web, Data JPA, Validation, Actuator,
  PostgreSQL and Flyway dependencies are configured. `/api/v1/health`, a
  generic API envelope/error handler and configurable CORS exist. The domain
  package directories contain no business services or persistence entities.
- Database: Flyway is enabled; V1 creates only an `organisations` table.
  `application.yml` builds a PostgreSQL JDBC URL from environment settings and
  supports `DB_SSL_MODE`; the test profile uses H2. `docker-compose.yml`
  provides optional local PostgreSQL.
- Tests: a controller unit test and an HTTP integration test cover health and
  CORS. There are no financial, workflow, document or frontend tests yet.

### Gaps and technical work to plan

- There is no authentication, authorisation, organisation membership,
  tenant-scoped API, document storage, upload pipeline or product domain API.
- The frontend pages are placeholders; there is no shared typed domain client,
  form validation, query/state strategy or frontend test runner.
- The backend packages need module boundaries, domain/application services,
  persistence models, migration conventions and domain-level error contracts.
- There is no durable asynchronous workflow runner, approval/versioning model,
  AI provider integration, structured-output validation or model audit trail.
- There is no deterministic modelling engine, report/export generation or
  source lineage schema.
- Supabase Storage and Supabase Auth are not configured. The backend should
  access PostgreSQL and private object storage server-side; the browser should
  not receive database credentials.
- At Phase 0 inspection, the root `.env.example` was absent although the
  README instructed developers to copy it. A local root `.env` is ignored and
  was deliberately not read. Phase 0 adds a placeholder-only root template;
  verify templates remain unignored and real `.env` files remain ignored.
- The backend currently has JDBC/Flyway configuration only: Supabase Auth,
  Storage and Gemini integrations are not present. The existing error handler
  still uses a custom response envelope; RFC 9457 conversion is deferred until
  before business endpoints to avoid an unreviewed compatibility change.

## 3. Proposed architecture

### Frontend

Keep the existing Vite single-page application and split product code by
feature as it grows:

```text
frontend/src/
├── app/                 # router, providers, app shell
├── features/
│   ├── documents/
│   ├── assumptions/
│   ├── financial-model/
│   ├── forecasts/
│   ├── workflows/
│   └── reports/
├── components/          # reusable, domain-neutral UI
├── services/            # typed HTTP client and API DTOs
└── types/
```

Keep route/layout code in `app`, reusable presentation in `components`, and
feature workflows, forms and query hooks together in each feature. Continue
using React Router. Add a server-state library only when caching, invalidation
and mutations become complex enough to justify it; avoid mirroring server data
in multiple client stores. Add accessible loading, error, empty and stale
states.

All data requests go through the Spring API and a typed API client. Never
connect the browser directly to Supabase PostgreSQL or expose Supabase service
credentials. Use API DTOs rather than persisting UI-specific shapes.

### Spring Boot modular monolith

Keep one deployable application under `com.financialplanner`. Within each
domain module, prefer small `api`, `application`, `domain` and `persistence`
packages only when that module needs them. Controllers handle HTTP concerns;
application services own use cases and transaction boundaries; domain services
enforce business invariants; repositories persist aggregates. Map DTOs at
module/API boundaries. Use explicit interfaces or domain events for
cross-module calls; avoid cyclic module dependencies and a generic shared
service layer.

Responsibilities:

- `organisation`: organisations, user membership, roles and tenant access
  checks.
- `document`: document metadata/versions, private object-storage coordination,
  parsing/extraction results and source locations.
- `workflow`: durable workflow runs, ordered stages, retries, execution state,
  approval gates and activity/audit records. Coordinate AI adapters, but do
  not put financial arithmetic here.
- `assumption`: typed assumptions, immutable revisions, provenance,
  confidence, review and approval.
- `financialmodel`: fiscal calendars, periods, historical statements,
  deterministic accounting calculations, forecasts and model versions.
- `scenario`: base-case references, explicit overrides/deltas, comparison and
  liquidity outputs. Invoke the same calculation engine as the base case.
- `reporting`: generation of approved PowerPoint and Excel artifacts from
  versioned model outputs.
- `common`: stable cross-module primitives only (API errors, identifiers,
  time/currency types where appropriate); avoid a dumping ground.
- `config`: environment, persistence, security, CORS, storage and async
  configuration.

Keep agents behind workflow/agent ports or a small adapter package. Do not let
an agent invoke repositories or arbitrary SQL.

### Database, storage and relationships

Use Supabase PostgreSQL as the system of record for structured data and
Flyway-managed schema changes. The app/API owns schema migrations; do not make
dashboard-only table changes that cannot be reproduced from migration files.
Store source-file binaries in a private Supabase Storage bucket, with metadata,
hashes and object keys in PostgreSQL.

Every tenant-owned row must be associated with an organisation. Enforce
organisation scope in authentication, service methods and repository queries;
test cross-organisation access explicitly. Supabase Row Level Security can add
defence in depth, but a backend JDBC connection does not automatically carry
the end-user's Supabase JWT. If using RLS, define and test how the server sets
the organisation/user context transaction-locally; never assume RLS is active
merely because the database is Supabase.

### API and workflow communications

Use versioned REST endpoints under `/api/v1`, with consistent request
validation, pagination, correlation IDs and the existing response/error
envelope where it remains useful. Keep upload, approval and export endpoints
explicit about organisation and resource scope. Add OpenAPI documentation when
the first domain APIs land.

AI/document/model work is asynchronous. Persist a workflow execution and stage
before acknowledging a request; return its ID immediately. A database-backed
execution/stage record and a bounded worker in the monolith is sufficient for
an MVP, provided claims are idempotent and recoverable after a process restart.
Do not add Redis or a separate broker until measured throughput/reliability
requires it. Start with status polling; add authenticated Server-Sent Events
(SSE) for progress if user experience requires live updates. SSE must stream
only events the current organisation may access. Do not expose private
financial database tables through Supabase Realtime to the browser.

## 4. Agent architecture

Agents propose and classify structured information. They do not approve
outputs, write SQL, call arbitrary tools, or calculate financial statements.
Each agent returns versioned JSON constrained by a schema. Include explicit
unknowns, evidence references, confidence/quality flags, and model/prompt
version. Validate the output in Java before it changes durable domain state.

| Agent | Inputs | Structured output | Restricted tools |
|---|---|---|---|
| Document ingestion and extraction | Document version, format, page/sheet context and extraction instructions | Candidate facts with value, unit, currency, period, accounting label, confidence and page/table/cell source anchors; ambiguous items flagged | Sandboxed PDF/table/OCR and workbook/CSV readers; no external writes |
| Drivers and assumptions | Reviewed extracted facts, company context, fiscal calendar and prior approved assumptions | Candidate driver/assumption, formula intent, period, rationale, confidence and one or more source references; distinguish observed fact from estimate | Read-only access to scoped facts and approved assumption catalogue |
| Historical statements | Reviewed facts, chart-of-accounts mapping, periods and accounting policies | Candidate statement-line mapping, classifications, proposed adjustments and cited evidence; never final arithmetic | Read-only source facts and mapping catalogue; deterministic Java validator/calculator |
| Forecast and scenarios | Approved model version, approved assumptions and named scenario overrides | Proposed driver changes and explanations by period, not financial statement totals | Read-only approved model inputs; deterministic forecast engine |
| Financial reporting | Approved model/scenario results, reconciliations, required audience and report template | Short, cited narrative and slide/workbook content specification | Read-only approved results; deterministic export/rendering service |

### Orchestration and validation

1. A user starts a stage against an immutable input/model version. Persist
   execution ID, actor, organisation, stage, attempt, timestamps and input
   hashes.
2. The orchestrator calls one bounded agent task at a time and stores the
   provider/model/prompt-template version, schema version, token/cost metadata,
   structured output and errors, with sensitive text protected by retention
   policy.
3. Validate syntax/schema, allowed enum/unit/period values, organisation
   ownership, source IDs, numerical bounds and domain invariants. Reject
   invented or unresolved source references.
4. Pass accepted candidate inputs to deterministic Java services. Persist
   validation results and immutable output version; do not let an LLM-supplied
   total overwrite calculated results.
5. On malformed output, allow a bounded correction attempt with validation
   feedback. Retry transient provider/network failures with capped backoff and
   idempotency keys; do not repeatedly retry invalid or contradictory content.
   Record terminal failure and offer a user-correctable state.
6. Make each stage's status and failure visible. Do not proceed past a review
   gate until an authorised user approves the exact input/output version.

### Human gates and audit

Require review/approval at least after extraction, assumption proposal,
historical statement construction and before releasing forecasts/reports.
Approval records identify actor, time, decision, comments and exact artifact
version/hash; edits after approval create a new version and invalidate
downstream approvals/results as appropriate.

Audit both model provenance and human actions: model/provider and prompt
versions, input/output hashes, source references, validation outcomes, retries,
approvals, exports and actor IDs. Avoid retaining unnecessary raw prompts or
full document contents in general logs. Protect audit data from normal user
editing and define retention/deletion rules.

## 5. Financial modelling architecture

### Deterministic engine

Implement a pure, deterministic Java calculation layer operating on explicit,
versioned inputs and returning outputs plus validation findings. Use
`BigDecimal` with documented precision/rounding; represent currency, units,
sign conventions, fiscal calendars and period boundaries explicitly. Keep
database, LLM and HTTP concerns outside formula code. Identical inputs and
engine version must produce identical results. Version calculation rules and
persist the engine version with each model output.

Before product implementation, agree on supported accounting basis, fiscal
year, currency policy, treatment of monthly/annual actuals, tax jurisdiction,
debt conventions, rounding and the initial statement-line taxonomy. Where
source data is incomplete, expose the gap and require a user input/adjustment;
never silently plug a statement.

### Historical statements and integration

- **P&L:** map sourced actuals into revenue, direct costs, operating expenses,
  D&A, interest, tax and net income. Keep source-vs-adjustment detail.
- **Balance sheet:** store sourced balances and user-approved adjustments by
  period; classify assets, liabilities and equity. Do not infer missing
  balances without an explicit method and reviewer approval.
- **Cash flow:** construct from cash transaction data where available or derive
  indirect cash flow from reviewed P&L and balance-sheet movements. Label
  derivations and unresolved reconciliations.
- **Integrated history:** use shared account mappings and period dimensions;
  include the three requested historical fiscal years, opening balances and
  comparison to any source-reported statements. Persist calculation and
  reconciliation results by model version.

### Drivers and five-year forecast

Use approved, auditable drivers rather than free-form line-by-line LLM totals.
Examples to support incrementally include units/price or growth for revenue,
gross margin or cost ratios, headcount/compensation, fixed/variable operating
costs and capital intensity. Store driver definition, unit, frequency, start
period, value, source/owner, version and scenario override.

Forecast periods and statement lines should be generated by Java from the
approved driver set:

- Revenue and operating expenses use reviewed, explainable drivers.
- Working capital links AR, inventory, AP and other operating balances to
  appropriate revenue/cost bases and DSO/DIO/DPO or explicit alternatives.
- PP&E rolls forward from opening balance plus capex less depreciation and
  disposals. Depreciation uses a reviewed schedule, useful life and
  convention.
- Debt rolls forward from opening debt plus drawdowns less repayments.
  Interest uses a documented balance/rate convention. Avoid circular formulas
  in the MVP; if later supported, define a bounded deterministic solver.
- Tax follows an explicitly configured jurisdiction/rate and loss policy;
  treat an MVP simplified rate as an assumption, not legal/tax advice.
- Retained earnings rolls forward from opening retained earnings plus net
  income less dividends/distributions; record owner contributions separately.
- Produce a five-fiscal-year annual view and a monthly budget for the current
  financial year. Monthly values must aggregate to their corresponding annual
  totals using documented period allocation rules.

### Scenarios, runway and funding

Create one approved base forecast, then define upside/downside as named
assumption overrides against the same base model and engine. Show each changed
driver, source/author, magnitude and resulting statement/cash impact. This
keeps scenario comparison reproducible and avoids separate hidden model logic.

Calculate liquidity from integrated cash flow and ending cash. Define cash
runway as the first forecast period in which unrestricted cash falls below an
approved minimum/reserve or the documented burn-based runway convention.
Report the convention, forecast horizon and uncertainty. Funding need should
show the amount and period necessary to maintain the selected minimum cash
threshold, with scenario and optional funding assumptions disclosed.

### Reconciliation invariants (must be automated)

For every historical/forecast period and scenario, test at minimum:

1. **Balance sheet:** total assets = total liabilities + total equity, within a
   documented rounding tolerance; a failed check is a visible validation
   error, never an auto-balanced plug.
2. **Cash flow:** opening cash + net change in cash = closing cash; closing cash
   equals balance-sheet cash.
3. **Cash change:** CFO + CFI + CFF equals net change in cash under the selected
   sign convention.
4. **Retained earnings:** opening retained earnings + net income -
   distributions +/- documented other movements = closing retained earnings.
5. **Debt:** opening debt + draws - principal repayments +/- documented
   non-cash movements = closing debt; interest expense agrees with the
   configured rate/balance convention.
6. **PP&E:** opening PP&E + capex - depreciation - disposals/other movements =
   closing PP&E; no depreciation or capex is duplicated between statements.
7. **P&L subtotals:** gross profit, EBITDA, EBIT, EBT and net income reconcile
   to their defined constituent lines with consistent sign conventions.
8. **Working capital:** opening-to-closing operating working-capital movement
   ties to the operating cash-flow adjustment; cash and financing debt are
   excluded from operating NWC.
9. **Period integrity:** fiscal periods do not overlap or leave unexplained
   gaps; monthly totals reconcile to annual forecast; currency and units agree.
10. **Scenario integrity:** base scenario reproduces the approved base model;
    unchanged drivers yield unchanged results; overrides affect only
    configured drivers and dependent calculations.

## 6. Database design

Use UUID primary keys, `organisation_id` on every tenant-owned record, UTC
timestamps, explicit currency/unit/period fields and foreign keys. Add
constraints and indexes for uniqueness, tenant-scoped lookups and workflow
status queries. Store money as fixed-precision numeric, not floating point.
Keep migrations forward-only and test them against PostgreSQL as well as the
H2 test profile.

| Entity | Responsibility and relationships |
|---|---|
| `organisations` | Existing V1 table; tenant root. Add controlled update/version fields as needed. |
| `organisation_members` | User subject, organisation, role and membership status; unique user/organisation pair. |
| `documents` | Tenant, original name, media type, size, hash, private storage key, status, uploader and timestamps. |
| `document_versions` | Immutable binary/version metadata and processing state for revisions. |
| `extracted_facts` | Candidate/approved normalized value, currency/unit, period, account mapping, confidence and extraction run; belongs to a document/version and tenant. |
| `source_references` | Page, table/row/column, cell/range, text span or other anchor plus quoted/snippet reference and hash; linked to facts, assumptions and model lines. |
| `assumptions` | Stable identity/category/name/unit and owning tenant/model scope. |
| `assumption_versions` | Immutable value, formula/definition, frequency, effective periods, rationale, author/agent, status and source links. |
| `financial_models` | Company/legal-entity model identity, currency, fiscal calendar and active version pointer. |
| `model_versions` | Immutable actual/forecast inputs, calculation-engine version, approval state and lineage to assumptions/documents. |
| `financial_periods` | Fiscal year/month/date range and period type; unique within model calendar. |
| `statement_lines` | Versioned P&L/BS/CF line catalogue, classification, sign/unit and display ordering. |
| `statement_values` | Amount by model version, period, statement line and actual/forecast/adjustment basis; links to source or calculation provenance. |
| `scenarios` | Named base/upside/downside scenario and parent model version. |
| `scenario_overrides` | Explicit assumption/driver deltas by period and scenario; base values are inherited, not copied opaquely. |
| `workflow_executions` | Tenant, workflow type, target, input version/hash, status, requesting actor, timestamps and correlation/idempotency key. |
| `workflow_stages` / `agent_runs` | Ordered stage/attempt status, agent/provider/model/prompt/schema versions, structured output reference, errors and cost metadata. |
| `approvals` | Actor, role, decision, comments, timestamp and exact version/hash approved; immutable. |
| `validation_results` | Rule/code, severity, inputs/version, observed values, tolerance, pass/fail and resolution/override actor. |
| `reports` / `exports` | Approved source model/scenario version, format, storage object, creation actor/time and checksum. |

Use join tables where one artifact has multiple sources or one source supports
multiple assumptions. Prefer immutable version rows to destructive edits.
Define deletion/retention cascades carefully so an audit trail cannot silently
lose provenance. Use private Supabase Storage for binaries; database records
hold metadata and authorised object keys, not large file contents.

## 7. Frontend development

### Pages and components

- **Dashboard:** organisation/model status, pending approvals, document and
  workflow activity, reconciliation warnings, cash/runway summary once backed
  by approved data. Preserve explicit empty states; never fill cards with
  invented financial metrics.
- **Document management:** upload, file status, source list, processing
  progress, extraction review, page/table preview, retry and replace/version
  controls.
- **Assumption review:** grouped drivers, proposed/current values, units and
  periods, cited evidence links, confidence/validation flags, edit history,
  comments and approve/reject actions.
- **Historical financial statements:** fiscal-period selector; P&L, balance
  sheet and cash-flow tables; source/adjustment drill-down; reconciliation
  panel; revision and approval history.
- **Forecast and scenarios:** five-year statement view, current-year monthly
  budget, base/upside/downside selector, driver changes, cash runway/funding
  view and validation warnings. Use Recharts only for data returned by the
  approved model API.
- **Reports and exports:** report preview, slide outline, fewer-than-five-page
  PowerPoint download, Excel workbook download, included version/source
  metadata and generation status.
- **Agent activity/workflow tracking:** ordered stages, running/failed/awaiting
  review/completed states, timestamps, safe error details, retry controls for
  permitted errors and approval gates.

### User workflow

1. Authenticate and select an organisation/company.
2. Upload source files; see asynchronous processing and document-level status.
3. Inspect and correct extracted facts with their source anchors; approve
   extraction before it feeds financial work.
4. Review proposed assumptions and provenance; edit, accept or reject. The
   approved assumption version becomes the input snapshot for the next stage.
5. Review historical statements, resolve missing mappings/periods and failed
   reconciliations, then approve a historical model version.
6. Generate forecast/budget and base/upside/downside scenarios; inspect driver
   deltas, cash and validation results; approve the version.
7. Request and review report/Excel exports tied to the approved version.

Use explicit warnings, confirmations and disabled next-stage actions whenever
required inputs are unapproved or validations are blocking.

## 8. Development roadmap

Deliver incrementally as a modular monolith. Each phase should end with a
working, testable increment; use deterministic/mock AI adapters in development
and tests until provider contracts, data handling and evaluation are approved.

### Phase 0 — Product decisions and repository readiness

**Status:** Product/infrastructure decisions are recorded and the repository
setup issues identified at inspection are addressed. Policy sign-off and live
Supabase connectivity remain outstanding; do not send confidential company
documents to an AI provider until residency and retention terms are confirmed.

Completed and verified:

- [x] Record target companies, IFRS-oriented scope, periods, reporting
  currencies, supported formats, scenarios, statements and exports in
  `docs/product-decisions.md`.
- [x] Record proposed tax, debt, working-capital, revenue-recognition and
  document/audit-retention conventions, clearly flagged for validation.
- [x] Record Gemini/provider independence, Supabase services, EU preference,
  Flyway, RFC 9457 and `/api/v1` decisions with rationale.
- [x] Restore a root `.env.example` with placeholders only; keep `.env` ignored
  and preserve the separate frontend API URL template.
- [x] Clarify Supabase-first setup, SSL, backend working directory, optional
  local PostgreSQL, and currently unimplemented Auth/Storage/Gemini features
  in `README.md`.
- [x] Document the phased QA and test-fixture approach in
  `docs/testing-strategy.md`.
- [x] Verify frontend production build, backend unit/integration tests,
  environment ignore rules and tracked-file secret scan.

Outstanding decisions or work:

- [ ] Confirm tax, debt, working-capital and IFRS revenue-recognition policies
  with finance/accounting reviewers before implementing calculations.
- [ ] Confirm functional-currency/FX translation policy for EUR and GBP
  reporting.
- [ ] Select the exact Gemini model and verify its EU processing, retention and
  contractual terms before transmitting real documents.
- [ ] Approve numeric document, backup and audit retention schedules with
  privacy/legal review; the document proposes an initial policy, not legal
  sign-off.
- [ ] Confirm Supabase project region, Auth roles and Storage bucket policies
  before using confidential production data.
- [ ] Implement RFC 9457 error responses and update frontend error parsing
  before adding business API endpoints. The current backend still returns its
  existing custom error envelope; this contract change is intentionally not
  made during this documentation/configuration phase.
- [ ] Run a live Supabase connectivity and migration check using local,
  unshared credentials; CI tests use H2 and do not prove external connectivity.

**Dependencies:** none.

**Outcome / acceptance:** Decisions and recommendations are discoverable in
`docs/product-decisions.md`; test fixtures and QA gates are defined in
`docs/testing-strategy.md`; the README's environment-file paths match the
committed placeholder templates; local `.env` files are ignored and no common
credential patterns were found in tracked files; frontend build and backend
tests pass in the current worktree without Supabase. A clean-clone rehearsal
and live Supabase connectivity remain unverified. Production data use remains
gated on the outstanding privacy, provider and accounting decisions above.

**Tests:** `npm run build` in `frontend/`; `mvn test` in `backend/`;
`git check-ignore` for local `.env` files; tracked-file secret scan; review the
README setup steps against a clean checkout. Supabase connection testing is a
separate manual check and must not print credentials.

### Phase 1 — Secure application and tenant foundations

- Add Supabase Auth JWT verification to Spring Security; establish organisation
  membership and roles. Keep backend authorization authoritative.
- Add tenant-scoped repository/service patterns and organisation context.
- Add initial organisation/member, API error/correlation, Flyway and readiness
  foundations. Add an authenticated frontend session flow and typed API client.
- Define storage interface and workflow/stage state model without AI logic.

**Dependencies:** Phase 0 decisions.

**Acceptance:** authenticated users can access only their organisation; all
new tenant rows require organisation IDs; health/liveness remain usable without
exposing internals; schema can be recreated from migrations.

**Tests:** JWT/role tests, cross-tenant access denial, migration integration
tests on PostgreSQL, API contract/error tests.

### Phase 2 — Document intake and traceable extraction

- Create private Supabase Storage bucket and upload authorization/size limits.
- Add document metadata, content hash, file validation, versioning and
  processing status.
- Add pluggable parsers and an OCRmyPDF/Tesseract adapter for scanned PDFs,
  with a mock implementation for tests. Persist extracted facts with source
  locations.
- Add document/workflow APIs and frontend upload, progress, preview and fact
  review.

**Dependencies:** Phase 1 organisation authorization and storage policy.

**Acceptance:** a supported file can be uploaded, processed asynchronously,
retrieved only by its organisation, reviewed and corrected; each accepted
fact opens a valid page/table/cell source; scanned PDF pages are OCR-processed
with page-accurate evidence; unsupported files fail visibly.

**Tests:** parser fixtures, malformed/oversized file tests, upload authorization,
storage isolation, retry/idempotency, OCR page-anchor tests,
extraction-schema and source-anchor tests.

### Phase 3 — Assumptions and approval gates

- Add assumption definitions, immutable versions, source links and review
  decisions.
- Build driver/assumption proposal contract and constrained AI adapter with
  schema/domain validation; agent suggestions remain candidates until accepted.
- Implement approvals, rejection/comments, audit actor and downstream
  invalidation on changed inputs.
- Build assumptions review UI and workflow gate.

**Dependencies:** Phase 2 facts and source references.

**Acceptance:** every non-user-entered assumption has at least one valid source
or is explicitly marked unresolved; no subsequent stage can consume
unapproved assumptions; edits create a new version.

**Tests:** provenance completeness, immutable versioning, approval role/gate
tests, invalid-source rejection, audit immutability.

### Phase 4 — Historical statements and deterministic engine

- Agree and version line-item taxonomy, signs, units, periods and accounting
  policies.
- Build import/mapping and review of three years of historical P&L, balance
  sheet and cash flow.
- Implement deterministic calculations and explicit reconciliation reports.
- Build financial statement tables, source drill-down and correction workflow.

**Dependencies:** Phase 3 approved facts and assumptions; Phase 0 accounting
decisions.

**Acceptance:** a reviewer can trace statement values to source facts or
approved adjustments; all required reconciliation invariants pass or block
approval; same inputs/engine version reproduce the same results.

**Tests:** BigDecimal formula tests, golden ledger fixtures, edge periods,
rounding/sign/currency tests, reconciliation failures and PostgreSQL
integration tests. Test data must be clearly synthetic.

### Phase 5 — Forecast, monthly budget, scenarios and liquidity

- Add annual forecast periods for five years and month periods for the current
  fiscal year.
- Add revenue, operating cost, working capital, capex/depreciation, debt,
  interest, tax and retained-earnings schedules incrementally.
- Implement base/upside/downside assumption overrides using the same engine.
- Add cash threshold/runway and funding requirement calculations and UI.

**Dependencies:** Phase 4 approved integrated historical model; approved driver
catalogue and policies.

**Acceptance:** monthly budget aggregates to annual totals under documented
allocation rules; each scenario is explainable from explicit overrides; cash
and balance sheet reconcile for every period; no LLM-calculated statement
values are accepted.

**Tests:** each schedule's unit tests, scenario invariance/delta tests,
period aggregation, debt/interest conventions, liquidity threshold boundaries
and reconciliation suite across scenarios.

### Phase 6 — Reporting and exports

- Define the executive narrative/slide template and workbook schema.
- Generate PowerPoint under five pages and an Excel workbook from approved
  versioned results only.
- Add source/version metadata, safe formatting, generation status and private
  downloads.
- Use an AI reporting agent only for constrained, cited narrative or content
  specifications; use deterministic code for totals, tables and file layout.

**Dependencies:** Phase 5 approved scenarios and reconciled outputs.

**Acceptance:** every export identifies its model/scenario version; PowerPoint
  contains fewer than five pages; workbook values tie to API results; formulas,
  external links and untrusted text cannot inject executable spreadsheet
  content.

**Tests:** export structure/page-count tests, workbook cell reconciliation,
download authorization, text-injection and repeatability tests.

### Phase 7 — End-to-end MVP and operational hardening

- Complete one vertical workflow from upload through approvals, historical
  statements, forecast/scenarios and export.
- Add user-visible workflow recovery, monitoring, audit review and admin
  support; evaluate AI output quality against labelled examples.
- Add deployment pipeline, backups/restore practice, migrations and cost
  limits; pilot with selected users using non-production data.

**Dependencies:** Phases 1–6.

**Acceptance:** a new organisation can complete the entire workflow without
  manual database edits; unauthorised tenant access is denied; all calculated
  outputs reconcile; failures are actionable; spend and data retention are
  observable and bounded.

**Tests:** full browser E2E, restore/migration rehearsal, tenant isolation,
  resilience/retry, accessibility and security checks.

Defer multi-agent parallel orchestration, real-time collaboration, complex
consolidation/multi-entity accounting, advanced debt circularity, custom
formula scripting and multi-provider routing until MVP usage demonstrates a
need.

## 9. Testing and quality assurance

- **Java unit tests:** pure financial formulas, periods, assumptions,
  validators, version transitions and workflow state machine; use exact
  decimal assertions and documented tolerances.
- **Database/integration tests:** run migrations and repositories against
  PostgreSQL (prefer Testcontainers in CI where available); H2 is useful for
  fast tests but is not a substitute for PostgreSQL/Supabase semantics.
- **API/security tests:** auth claims, organisation membership, roles,
  pagination, validation, error envelope, signed upload/download access and
  IDOR/cross-tenant attempts.
- **AI contract/evaluation tests:** schema conformance, source-reference
  validity, uncertainty handling, prompt-injection resistance and labelled
  extraction/assumption quality. Use recorded or mock responses; do not make
  normal CI depend on paid live model calls.
- **Financial accuracy tests:** golden inputs for each statement schedule,
  independent manual calculations for representative cases, invariant checks
  on all periods/scenarios, zero/negative/large values, partial years,
  leap-year/month boundaries, rounding, missing inputs and unit conversions.
- **Workflow tests:** stage gate enforcement, immutable approvals, stale
  approval invalidation, duplicate events, retries, cancellation and
  crash/restart recovery.
- **Frontend tests:** component/state tests for empty/loading/error/review
  states and API errors; accessibility tests; E2E browser flow from upload to
  export with mocked extraction provider.
- **Quality gates:** frontend production/type-check build, Maven tests, code
  formatting/static checks, migration validation, dependency/security scanning
  and secret scanning in CI.

## 10. Deployment and security

- Keep frontend and backend independently deployable. Host the Vite build on a
  static frontend service and the Spring Boot modular monolith as a
  container/web service; use Supabase for managed PostgreSQL and private file
  storage. Choose a region near users and the database, and verify data
  residency requirements.
- Use separate development/staging/production Supabase projects. Apply
  Flyway migrations through a controlled release process. Use a least-privilege
  runtime DB role; use a separate migration role for schema changes where
  practical. Do not run a production application with the Supabase database
  owner password.
- Store DB credentials, JWT verification configuration, AI provider keys and
  storage secrets in the deployment platform's secret manager. Never place
  them in Vite variables, source control, browser bundles, logs or error
  responses. Rotate credentials if exposed.
- Use Supabase Auth or an equivalent OIDC provider; verify JWT signature,
  issuer, audience and expiry in Spring. Enforce roles and organisation access
  on every API and object-storage action. CORS is not authentication.
- Use HTTPS/TLS to APIs, PostgreSQL and object storage. Supabase database
  connections must use `DB_SSL_MODE=require` in hosted environments.
- Store files in private buckets, issue short-lived scoped upload/download
  permissions, verify content type and size server-side, hash uploads, and
  consider malware scanning. Treat document text as untrusted input and
  defend agent prompts/tools against embedded instructions.
- Apply API request limits, upload quotas, rate limits, timeouts, safe error
  messages and bounded AI retries. Redact sensitive financial/document text
  from logs; retain an audit trail without unnecessary raw content.
- Configure health/readiness, structured logs with correlation IDs, metrics
  for workflow failure/latency/AI spend, automated database backups and a
  tested restore procedure. Estimate LLM, OCR, storage and egress costs before
  enabling large-file/high-volume workflows.
- Protect generated workbooks from formula injection and ensure report
  downloads are scoped to authorised organisations and approved versions.

## 11. Risks and technical considerations

| Risk | Recommended mitigation |
|---|---|
| OCR/LLM extraction errors or missing accounting context | Cite exact evidence, expose confidence/ambiguity, require human review and reconcile against source statements. |
| LLM arithmetic or unsupported claims | Restrict agents to structured proposals and explanations; Java calculates and validates every financial amount. |
| Source lineage lost during edits | Immutable source references and assumption/model versions; require provenance or explicit user-input reason. |
| Statements fail to balance due to incomplete inputs | Report the failing invariant and missing inputs; never silently insert a balancing plug. |
| Cross-organisation exposure | Tenant scope in services/repositories, JWT/role checks, storage isolation, and adversarial isolation tests; treat RLS as additional, explicitly configured defence. |
| Document prompt injection or malicious files | Treat content as untrusted data, constrain tools, validate formats/size, sandbox parsers, scan uploads and limit egress. |
| Supabase pooler/network incompatibility | Prefer direct connections where supported; use the documented session pooler for IPv4/network constraints; test migrations and runtime connection behavior. |
| Database schema drift or risky migrations | Flyway-only versioned migrations, backward-compatible deploy sequence, PostgreSQL CI and restore rehearsal. |
| Inconsistent fiscal periods/currencies/accounting conventions | Confirm policies early; store currency/unit/period metadata and avoid implicit conversions. |
| Unbounded AI cost/latency and transient failures | Per-stage budgets/timeouts, capped retries, cache by immutable input hash where safe, queue limits and measured provider fallback policy. |
| Exports present stale or unapproved data | Bind every report/export to immutable approved model/scenario versions and show version timestamps. |
| Financial reliance exceeds product assurance | Clearly label assumptions/limitations, require review, preserve audit history and obtain professional/accounting review of supported calculations. |

### Decisions to confirm before implementation

1. Initial company type, chart of accounts, accounting basis and countries/tax
   jurisdictions.
2. Required document formats and acceptable extraction accuracy/review effort.
3. Supabase Auth roles and whether reviewer/approver separation is mandatory.
4. Supabase Storage bucket/retention, file limits and data-residency needs.
5. AI provider, model/data-retention terms, region, evaluation set and spend
   ceiling.
6. Fiscal-year, currency, FX, debt, tax, dividend and monthly allocation rules.
7. PowerPoint and Excel templates, output ownership and audit-retention period.
