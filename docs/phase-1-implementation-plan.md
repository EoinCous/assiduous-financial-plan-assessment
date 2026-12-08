# Phase 1 — Secure application and tenant foundations

## Purpose and scope

Phase 1 establishes authentication, organisation tenancy, backend-authoritative
authorization, health and API foundations, and the persistence contracts needed
for later document and workflow phases. Keep the existing Spring Boot modular
monolith, PostgreSQL/JPA/Flyway, and React/Vite application.

This phase does **not** implement AI calls, document ingestion or extraction,
financial modelling, or agent execution. Define a document-storage port and
persist workflow/stage state only; do not add a storage provider or workflow
worker.

Phase 0 decisions are authoritative inputs: Supabase Auth, Supabase PostgreSQL,
Flyway, `/api/v1`, backend-owned organisation authorization, RFC 9457 error
responses, and private Supabase Storage in a later phase. Keep the existing
success envelope unless a separate API contract decision is made.

## Repository baseline and integration points

- Backend: Java 21 and Spring Boot 3.5.6, Maven; Spring Web, Data JPA,
  Validation, Actuator, Flyway core/PostgreSQL support and PostgreSQL JDBC are
  already dependencies in [`backend/pom.xml`](../backend/pom.xml).
- Backend configuration: PostgreSQL JDBC settings, `ddl-auto: validate`,
  Flyway, CORS, and Actuator health/info exposure live in
  [`backend/src/main/resources/application.yml`](../backend/src/main/resources/application.yml).
  There is no Spring Security, OAuth2 resource server, Supabase Auth, or
  Storage configuration.
- Persistence: V1 creates only `organisations(id, name, created_at)` in
  [`backend/src/main/resources/db/migration/V1__create_organisations.sql`](../backend/src/main/resources/db/migration/V1__create_organisations.sql).
  Domain packages are currently package markers; do not rewrite V1.
- API: `/api/v1/health` is public and returns the existing `ApiResponse`
  success envelope. [`GlobalExceptionHandler`](../backend/src/main/java/com/financialplanner/common/GlobalExceptionHandler.java)
  currently returns a custom error envelope. [`WebConfig`](../backend/src/main/java/com/financialplanner/config/WebConfig.java)
  configures one allowed origin and API CORS.
- Backend tests: health unit and HTTP integration tests use JUnit, Spring Boot
  Test, TestRestTemplate and H2 (`MODE=PostgreSQL`). No security, domain,
  migration-on-PostgreSQL or Testcontainers coverage exists.
- Frontend: React 19, TypeScript, Vite, React Router 7 and Tailwind CSS 4.
  [`frontend/src/services/api.ts`](../frontend/src/services/api.ts) currently
  wraps only the health endpoint and understands the old error envelope.
  [`AppLayout`](../frontend/src/components/AppLayout.tsx) has placeholder
  workspace/account controls. There is no Supabase client, login flow, API
  test runner, or frontend test script in [`frontend/package.json`](../frontend/package.json).
- Environment: root [`.env.example`](../.env.example) contains database/CORS
  values and a reserved Gemini placeholder; [`frontend/.env.example`](../frontend/.env.example)
  contains only `VITE_API_BASE_URL`. No Supabase Auth URL or key configuration
  is committed. Keep actual `.env` files and all server secrets out of source
  control and browser bundles.
- Existing setup and QA commands: from `frontend/`, `npm run build`; from
  `backend/`, `mvn test`. Frontend build is TypeScript plus Vite. Add targeted
  test scripts/dependencies with the first Phase 1 implementation that needs
  them.

## Architecture and invariants

1. Spring Security verifies bearer JWTs before protected controllers run.
   Authentication proves the Supabase user identity; it does not prove
   organisation membership.
2. The verified token's `sub` is the canonical user identity. Never accept a
   user ID, role, or owner identity from a request body/header as authority.
3. Organisation membership and roles live in PostgreSQL. Every request that
   selects an organisation must check the authenticated user's active
   membership; a client-supplied organisation ID is only a selector.
4. Every tenant-owned row has a non-null `organisation_id`. Every query that
   reads or changes tenant-owned data includes the selected organisation ID.
   Prefer database foreign keys/unique constraints that also prevent
   cross-organisation references.
5. Keep success responses compatible with the current envelope. Convert API
   errors to RFC 9457 Problem Details before adding business endpoints, as
   decided in Phase 0.
6. `/api/v1/health` and the minimal operational health probes remain public;
   health responses do not disclose dependency details, configuration, or
   secrets. Liveness must not depend on PostgreSQL availability.
7. Supabase service-role keys, database passwords, JWT signing secrets and
   other server credentials are never sent to or embedded in the frontend.

## Implementation areas

### 1. Supabase Auth JWT verification in Spring Security

- **Proposed files/classes:** Add `config/SecurityConfig`,
  `config/SupabaseJwtConfig` (only if decoder/validators need separate
  construction), and configuration properties for issuer, expected audience,
  and key source. Add the Spring Security OAuth2 resource-server starter to
  `backend/pom.xml`. Use Spring Security's resource-server JWT support and its
  `JwtDecoder`; do not implement JWT parsing or signature verification.
- **Dependencies:** `spring-boot-starter-oauth2-resource-server`. Let the
  Spring Boot 3.5.6 dependency management select compatible Spring Security
  versions. No Supabase Java SDK is required to validate access tokens.
- **Database changes:** None.
- **Security:** Validate signature, an explicitly allowed signing algorithm,
  exact issuer, expiry, not-before, and expected audience. Configure issuer
  discovery/JWKS for asymmetric signing keys and allow key rotation through
  JWKS `kid` selection. Do not assume a JWKS endpoint can validate legacy
  symmetric HS256 tokens. Prefer configuring Supabase to use an asymmetric
  signing key; if the project must remain on HS256, use a server-only secret
  and an explicitly pinned HS256 decoder, or schedule a signing-key migration.
  Never accept an unsigned token, algorithm negotiation from the token, an
  unverified claim, or a token intended for another audience. Keep health
  probes explicitly permitted and all business endpoints authenticated by
  default.
- **Tests:** With locally generated test keys, verify acceptance of a valid
  JWT and rejection of invalid signature, wrong issuer, wrong audience,
  expired token, future `nbf`, unsupported algorithm, missing bearer token,
  malformed token, and key rotation/unknown `kid`. Do not call a live Supabase
  project in regular CI.
- **Depends on:** Confirmed Supabase project issuer, audience and signing
  configuration; this is prerequisite to choosing decoder configuration.

### 2. Authenticated identity from JWT `sub`

- **Proposed files/classes:** Add an `AuthenticatedUser` value type and an
  `AuthenticatedUserProvider` (or equivalent small security adapter) under
  `organisation`/`common`. Read `JwtAuthenticationToken.getToken().getSubject()`
  from Spring's verified principal; pass the identity explicitly into
  application services.
- **Dependencies:** Spring Security resource-server dependency from area 1.
- **Database changes:** Store the Supabase user subject in the membership
  table, with a unique organisation/user pair. Treat it as a UUID only after
  validating that Supabase subjects for the selected project are UUIDs; do not
  derive the identity from email, frontend state, or an arbitrary request
  field.
- **Security:** An absent/blank or invalid-format subject is unauthenticated
  and must fail closed. Do not rely on `user_metadata`, email, or a client
  supplied `userId` for identity or authorization. Keep subject IDs out of
  routine logs unless operationally necessary.
- **Tests:** Unit-test subject extraction and invalid/missing subject handling;
  integration-test that the authenticated subject, rather than a forged
  request value, is used for membership and audit actor identity.
- **Depends on:** Area 1.

### 3. Organisation and organisation-member model

- **Proposed files/classes:** Replace the `organisation` package marker with
  `Organisation`, `OrganisationMember`, role/status types, Spring Data
  repositories, an application service, request/response DTOs, and a
  controller under `com.financialplanner.organisation`. Keep HTTP, application
  use cases, domain invariants and persistence concerns separated in the
  existing modular-monolith package.
- **Dependencies:** Existing Spring Data JPA, Validation and PostgreSQL
  dependencies; no additional library required.
- **Database changes:** Add a forward-only Flyway migration after V1 for
  `organisation_members`: UUID primary key, non-null `organisation_id` FK,
  non-null Supabase `user_id`, role and membership status, creation/update
  timestamps, and a unique constraint on `(organisation_id, user_id)`.
  Index user/status for membership listing and organisation/status for
  tenant administration. Retain the existing organisations table and add
  fields only if a concrete Phase 1 use case needs them. Use explicit SQL
  constraints and match entity mappings with `ddl-auto: validate`.
- **Security:** Organisation creation is a server-side use case. It accepts
  organisation data such as a validated name, then creates the organisation
  and an `OWNER` membership for the authenticated subject in one transaction.
  Never accept `ownerUserId` or `role` from the client. A failed membership
  insert rolls back organisation creation. Do not provision memberships based
  solely on a client-side Supabase user profile.
- **Tests:** Repository/entity constraint tests for uniqueness, required
  organisation, FK and enum/status constraints; transactional service tests
  proving owner assignment uses the principal and rolls back on failure;
  PostgreSQL migration/repository tests.
- **Depends on:** Areas 1–2 and the confirmed initial role policy.

### 4. Organisation roles and backend-authoritative authorization

- **Proposed files/classes:** Add a role enum and a central policy such as
  `OrganisationAuthorizationService`/`OrganisationPermissionEvaluator`.
  Map a member's database role to narrowly scoped authorities or authorize
  domain actions through the organisation service. Use method security only
  after membership has been resolved for the requested organisation.
- **Dependencies:** Spring Security method-security support (provided by the
  security starter); no role-management client library.
- **Database changes:** Store role and membership status in
  `organisation_members`; constrain role values in the migration. Roles are
  not Supabase global/app roles and are not trusted from JWT custom metadata
  or frontend state.
- **Security:** Establish one reusable permission matrix for create/list/read/
  update organisation, membership administration and later tenant actions.
  Check membership status and required permission on every request. Return
  403 for authenticated non-members/insufficient permission (or a consistent
  non-disclosing 404 for inaccessible tenant resources, chosen as one API
  policy); never rely on route visibility, CORS, hidden buttons, or role
  claims supplied by a client.
- **Tests:** Parameterized role/action matrix tests; no-membership, inactive
  membership and insufficient-role denial; ensure changing frontend-supplied
  role values has no effect. Exercise endpoint-level 401/403 behavior.
- **Depends on:** Areas 1–3. Slice 2 fixes the initial roles as `OWNER`,
  `ADMIN`, `ANALYST`, and `VIEWER`. The implemented permission baseline grants
  view to all roles, analysis to OWNER/ADMIN/ANALYST, administration to
  OWNER/ADMIN, and owner-only actions to OWNER.

### 5. Tenant-scoped repository and service patterns

- **Proposed files/classes:** Define explicit repository methods such as
  `findByIdAndOrganisationId`, `findAllByOrganisationId`, and
  `deleteByIdAndOrganisationId`; application service methods take an
  `OrganisationContext`/validated organisation ID and use scoped methods.
  Document this as the required pattern for every later tenant module.
- **Dependencies:** Existing Spring Data JPA. Avoid a generic unscoped
  repository abstraction, hidden Hibernate filter, or new tenancy framework.
- **Database changes:** For every Phase 1 tenant-owned entity (membership and
  workflow rows), `organisation_id` is `NOT NULL`, indexed, and FK-constrained.
  Where rows reference each other, use composite tenant-aware foreign keys
  where practical so a row in one organisation cannot point to another
  organisation's object. Future tenant tables must follow the same rule.
- **Security:** Repository scoping is mandatory even after controller
  authorization. Avoid fetching by resource ID alone and checking tenant
  ownership afterward where a scoped lookup can enforce it. Update/delete
  operations must include tenant scope. Do not treat PostgreSQL RLS as active
  by virtue of using Supabase: the current backend connects through JDBC and
  does not automatically forward the user's JWT. RLS is optional defense in
  depth only after transaction-local identity/organisation context is
  designed and tested.
- **Tests:** Cross-tenant list/read/update/delete attempts must return no data
  and make no mutation; test tenant-aware foreign keys and repository methods
  against PostgreSQL. Include a test that would fail if a query omitted its
  organisation predicate.
- **Depends on:** Areas 3–4. Apply to workflow persistence in area 13.

### 6. Organisation context and secure organisation access

- **Proposed files/classes:** Add an `OrganisationContext` request-scoped
  value or explicit service argument; add an `OrganisationAccessResolver`
  that combines the verified principal, selected organisation ID and an
  active membership lookup. A controller can select the organisation through
  a path such as `/api/v1/organisations/{organisationId}`. Avoid ambient
  mutable thread-local state unless an established Spring mechanism requires
  it and guarantees cleanup.
- **Dependencies:** Spring MVC/Security already planned; no new dependency.
- **Database changes:** Membership lookup uses the `(organisation_id,
  user_id)` unique index from area 3. No separate context table.
- **Security:** A path, header or body organisation ID only selects a tenant;
  it never establishes authorization. Resolve it against the authenticated
  subject for every request. Do not allow the caller to choose an owner or
  bypass access checks by switching organisation IDs. Fail closed if there
  are multiple or no valid memberships.
- **Tests:** Verify a valid member can select their organisation, a user
  cannot select another tenant, spoofed IDs in other request fields are
  ignored/rejected, and context does not leak between sequential requests.
- **Depends on:** Areas 2–5.

### 7. Flyway migrations

- **Proposed files/classes:** Add sequential SQL migrations under
  `backend/src/main/resources/db/migration/` (for example V2 for memberships
  and V3 for workflow persistence after confirming the complete schema).
  Keep JPA mappings in the relevant domain package and preserve
  `ddl-auto: validate`.
- **Dependencies:** Existing Flyway core and PostgreSQL modules; no migration
  framework change.
- **Database changes:** Keep V1 immutable. Create organisation membership and
  workflow/stage tables with UUID keys, non-null tenant IDs, constraints,
  indexes, UTC-capable timestamps, and explicit status/role constraints.
  Avoid seed users or production-like financial data. Keep migrations
  forward-only and safe for a fresh database.
- **Security:** Apply migrations using the controlled migration identity
  described in Phase 0; do not require the runtime role to own the schema.
  Do not put credentials in SQL or logs.
- **Tests:** Run Flyway from empty PostgreSQL to latest; verify checksums and
  constraints; test entity validation; use H2 only as a fast supplement.
  Prefer the CI PostgreSQL service or add Testcontainers if that is the
  selected CI pattern. No normal test should require live Supabase credentials.
- **Depends on:** Areas 3 and 13 schema design; PostgreSQL CI availability.

### 8. RFC 9457 API error responses

- **Proposed files/classes:** Replace error uses of the custom `ApiError`
  envelope in `GlobalExceptionHandler` with Spring Framework `ProblemDetail`
  or an equivalent RFC 9457 DTO. Add mappings for validation, not-found,
  authentication, authorization, conflicts and unexpected failures. Configure
  Spring Security's authentication entry point and access-denied handler to
  return the same `application/problem+json` contract. Keep `ApiResponse`
  success responses unchanged.
- **Dependencies:** Spring Framework 6 Problem Detail support is already
  available through Spring Boot 3.5.6; no extra library.
- **Database changes:** None.
- **Security:** Return stable `type`, `title`, `status`, safe `detail`, and
  `instance`; use extension properties for stable application error codes,
  field validation details and correlation ID. Never expose stack traces,
  SQL, token contents, secrets, or internal exception messages. Do not let the
  catch-all handler mask programming/security errors in server logs.
- **Tests:** Assert status, content type, RFC 9457 fields, stable validation
  errors, correlation extension, and safe handling of unexpected failures.
  Test 401 and 403 from the security filter chain as well as controller errors.
- **Depends on:** Correlation ID area 9 for its extension value; implement
  before introducing business API endpoints. This intentionally changes only
  the error contract, consistent with the decision in
  [`docs/product-decisions.md`](product-decisions.md); preserve the current
  success envelope used by health and existing clients.

### 9. Request correlation IDs

- **Proposed files/classes:** Add a servlet `OncePerRequestFilter` such as
  `RequestCorrelationIdFilter` and a small correlation-ID holder/accessor
  suitable for the request lifecycle. Add the response header to API CORS
  exposure in `WebConfig`.
- **Dependencies:** Spring Web and SLF4J/Logback already present.
- **Database changes:** None. Persisting IDs in workflow executions can be
  considered in area 13 as operational metadata, not as tenant identity.
- **Security:** Accept a caller-provided ID only after strict length/character
  validation; otherwise generate a UUID. Prevent CR/LF injection, echo it in a
  response header and Problem Details, put it in MDC for logs, and always
  remove MDC state in `finally`. Never use correlation IDs for authorization
  or log sensitive request bodies/tokens.
- **Tests:** Generated ID, valid inbound ID, malformed/oversized ID handling,
  response header, Problem Details extension, CORS exposure and MDC cleanup
  between requests.
- **Depends on:** None; wire into error handling in area 8.

### 10. Liveness and readiness health endpoints

- **Proposed files/classes:** Configure Spring Boot Actuator health probes in
  `application.yml`; retain `HealthController` and `/api/v1/health` for the
  current frontend indicator during compatibility transition. Expose only
  liveness/readiness health groups (and only necessary health endpoint
  details), not the full actuator surface.
- **Dependencies:** Existing Spring Boot Actuator.
- **Database changes:** None. Readiness may include the database health
  indicator; liveness must not.
- **Security:** Permit only the intended probes and current health route
  anonymously. Return generic status with no host, database URL, credential,
  topology, or exception detail. Do not make liveness fail because PostgreSQL
  is down; readiness should fail when required dependencies cannot serve
  requests.
- **Tests:** Liveness remains UP when the database is unavailable; readiness
  reports non-ready when database is unavailable and ready when it is
  available; endpoint access remains anonymous; responses do not reveal
  internals. Preserve the existing health contract test unless a migration is
  explicitly approved.
- **Depends on:** Area 1 security allowlist; current controller is in
  [`backend/src/main/java/com/financialplanner/health/HealthController.java`](../backend/src/main/java/com/financialplanner/health/HealthController.java).

### 11. Frontend Supabase authentication and session management

- **Proposed files/components:** Add `frontend/src/services/supabase.ts` for
  the browser client, an auth/session provider and hook under
  `frontend/src/auth/`, and login/logout UI plus route protection in
  `App.tsx`/`AppLayout.tsx`. Keep the initial UI small; current account and
  workspace controls are placeholders.
- **Dependencies:** Add `@supabase/supabase-js`; add a frontend test runner
  (recommended Vitest, React Testing Library, and jsdom) when implementing
  these flows because none is currently configured.
- **Database changes:** None from the browser. Supabase Auth owns identity;
  the application database owns organisation membership and roles.
- **Security:** Configure only the Supabase project URL and public anon/
  publishable key as `VITE_` variables. These identify the public client and
  are not service credentials. Never include a service-role key, database
  password, signing secret, or other privileged secret. Use the SDK session
  and refresh lifecycle; do not trust a cached frontend role as authorization.
  On sign-out/expiry, clear protected UI state and redirect appropriately.
  Account for the XSS risk of browser-persisted sessions and maintain safe
  rendering/CSP practices.
- **Tests:** Loading/unauthenticated/authenticated/expired-session states,
  login/logout, refresh/session-change handling, protected route behavior, and
  proof that no privileged key is included in Vite configuration or build
  output.
- **Depends on:** Supabase Auth project setup and area 12 for authenticated API
  calls.

### 12. Typed frontend API client with current access token

- **Proposed files/components:** Refactor
  `frontend/src/services/api.ts` into a typed shared client (or keep it as
  the entry point) with typed success payloads, a Problem Details error type,
  request options, and a small `ApiError`. Add a token-provider boundary
  connected to the current Supabase session. Keep `fetchHealth` compatible
  with the backend health endpoint.
- **Dependencies:** No HTTP library is required; native `fetch` is already
  used. Supabase SDK from area 11 supplies the current session token.
- **Database changes:** None.
- **Security:** For each protected request, obtain the current access token
  (including SDK refresh behavior) and send `Authorization: Bearer <token>`.
  Never store or log access/refresh tokens in the API service. Do not add a
  token to public health requests unnecessarily. Do not retry non-idempotent
  calls automatically after 401. Keep organisation IDs as selectors that the
  backend validates, not client-side authorization claims.
- **Tests:** Mock fetch and the token provider to verify current-token header,
  no token on public health, JSON success parsing, RFC 9457 parsing, malformed
  error body handling, network errors, and no secret/token in thrown messages.
- **Depends on:** Areas 8–9 for error and correlation contracts; area 11 for
  session/token access.

### 13. Document storage interface (no ingestion)

- **Implemented files/classes:** `document/DocumentStorage` defines store,
  retrieve, delete and optional temporary-download-URL operations.
  `document/StorageKey` represents a server-generated object UUID within an
  organisation and renders the stable
  `organisations/{organisationId}/documents/{objectId}` key. A test-only
  in-memory implementation verifies the port contract.
- **Dependencies:** None required. Do not add the Supabase Storage SDK yet.
- **Database changes:** None for the storage abstraction itself; no document
  table or bucket migration is in scope.
- **Security:** Object keys must be generated/validated by the server and
  include tenant scope; callers cannot choose arbitrary bucket paths or
  access another organisation's object. Future implementations must verify
  membership before issuing access and keep service credentials server-side.
- **Tests:** `DocumentStorageTest` verifies tenant-scoped keys, store/read/
  delete behavior and the unsupported temporary-URL response. No real bucket
  is used.
- **Depends on:** Areas 5–6 for tenant ownership conventions. Provider
  implementation is a later phase.

### 14. Workflow and workflow-stage persistence/state transitions (no AI)

- **Implemented files/classes:** `workflow/Workflow`, `WorkflowStage`,
  `WorkflowStatus`, `WorkflowStageStatus`, `WorkflowStageType`,
  organisation-scoped repositories, `WorkflowApplicationService`, and
  `WorkflowTransitionService`. No workflow API, worker, scheduler, agent
  adapter or AI call is included.
- **Dependencies:** Existing JPA, Validation, Flyway and transaction support.
- **Database changes:** V3 creates `workflows` and `workflow_stages` with
  non-null organisation IDs, UUID keys, timestamps and optimistic-lock
  versions. A composite `(workflow_id, organisation_id)` foreign key prevents
  a stage from referencing another tenant's workflow. Constraints enforce
  stage type/order, status values, and unique stage type/order per workflow;
  indexes support organisation/status and workflow/order lookups.
- **Security:** Scope every workflow and stage read/update by organisation.
  Actor comes from verified `sub`, not a body field. Define allowed
  transitions explicitly, reject illegal transitions, and use optimistic
  locking for persistence. The stage chain is
  `DOCUMENT_INGESTION -> ASSUMPTIONS -> HISTORICAL_FINANCIALS -> FORECAST ->
  REPORTING`; a stage becomes READY only after every earlier stage is APPROVED.
  Approval explicitly releases the next eligible stage. NEEDS_CHANGES and
  FAILED can return to READY only through an explicit revision/retry; SKIPPED
  does not satisfy a dependency.
- **Status model:** Stages start with the first stage READY and all later
  stages BLOCKED. Allowed stage transitions are BLOCKED -> READY -> IN_PROGRESS
  -> AWAITING_REVIEW -> APPROVED, with AWAITING_REVIEW -> NEEDS_CHANGES -> READY
  and IN_PROGRESS -> FAILED -> READY recovery paths; READY and IN_PROGRESS may
  also transition to SKIPPED. APPROVED and SKIPPED are terminal. Workflow
  status is derived as BLOCKED, READY, IN_PROGRESS, AWAITING_REVIEW,
  NEEDS_CHANGES, COMPLETED or FAILED; CANCELLED is set explicitly. A workflow
  is COMPLETED only when every stage is APPROVED or SKIPPED.
- **Tests:** Transition and rejection cases, dependency gating, failed/revision
  recovery, cross-organisation repository lookups, the composite tenant
  foreign-key constraint, and PostgreSQL migration tests.
- **Depends on:** Areas 2–7 and 9. No dependency on AI or document ingestion.

### 15. Security, integration and frontend tests

- **Proposed files/classes:** Backend tests near `config`, `organisation`,
  `workflow`, and `health`; frontend tests beside auth and API services.
  Add test utilities only where they reduce duplicated test setup.
- **Dependencies:** Add `spring-security-test` for filter-chain and method
  security tests. Use the existing JUnit/Spring test stack. For PostgreSQL
  integration, use the CI PostgreSQL service or add Testcontainers
  (`org.testcontainers:postgresql` and the required JUnit integration) after
  choosing CI. Frontend has no runner; add Vitest + React Testing Library +
  jsdom and package scripts if selected.
- **Database changes:** None beyond migrations from areas 3 and 14.
- **Security:** Build synthetic signed JWTs with local test keys; never put
  production tokens or keys into fixtures. Keep CI independent of live
  Supabase and never print credentials. Exercise cross-tenant access
  adversarially, not only happy paths.
- **Tests:** Cover signature and claims; `sub` identity; role permission
  matrix; organisation creation/owner assignment; cross-tenant repository,
  service and API denial; migration from an empty PostgreSQL database;
  RFC 9457 and correlation ID contracts; public health/liveness/readiness;
  workflow transitions; frontend auth/session states and bearer-token API
  requests. Keep H2 tests for fast feedback but do not use H2 as evidence of
  PostgreSQL migration correctness.
- **Depends on:** All preceding areas. Run `mvn test` and frontend tests/build;
  include a PostgreSQL-backed CI integration run before Phase 1 acceptance.

## Conflicts and gaps discovered

1. **No Supabase Auth project configuration is in the repository.** The root
   template has database settings only and the frontend template has only the
   API URL. The actual configured JWT signing algorithm, issuer and audience
   cannot be established from these files. Before implementation, inspect the
   selected Supabase project's Auth/JWT settings and a non-sensitive token
   header/claims; do not print or share a live token. Prefer asymmetric keys
   and confirm the JWKS/issuer configuration. If the project currently uses
   legacy HS256, explicitly choose whether to migrate to an asymmetric key or
   provision a server-only HS256 secret. Never assume JWKS verification works
   for that symmetric token.
2. **Existing error responses are the custom envelope.** This conflicts with
   the Phase 0 decision to use RFC 9457. Convert error paths and the frontend
   parser before business endpoints, but leave success responses and the
   current health success envelope unchanged.
3. **No application security, memberships, domain entities, or workflow
   persistence exists.** V1 contains only the organisation root. Implement
   additive migrations; do not edit V1 or assume that existing organisation
   rows have owners.
4. **Health currently has one custom API route and Actuator exposes health/info.**
   Add explicit probe groups and a narrow anonymous allowlist; preserve the
   existing route while keeping internal dependency details hidden.
5. **Current tests do not exercise PostgreSQL semantics and frontend has no
   test runner.** Plan for a PostgreSQL CI test path and add frontend testing
   dependencies only with Phase 1 implementation.
6. **No storage implementation is configured.** A port is the Phase 1 limit;
   Supabase bucket policies, upload limits and real data handling remain later
   work subject to the Phase 0 region/retention decisions.

## Ordered implementation sequence

1. Confirm the selected Supabase Auth issuer, expected audience and signing
   algorithm/key source. Prefer asymmetric signing; record the exact
   server-side configuration without exposing credentials. Confirm whether
   the configured subject is UUID-formatted.
2. Add Spring Security resource-server dependencies and configuration;
   establish signed-token validation and a secure default-deny filter chain
   with public health probes only.
3. Extract the authenticated `sub` into a typed principal and implement
   organisation/member entities plus additive Flyway migration and
   transactional organisation creation with server-assigned owner.
4. Define and implement the role/permission matrix and active-membership
   checks; add the organisation access resolver/context.
5. Establish tenant-scoped repository/service conventions and prove
   cross-tenant isolation before adding tenant-owned workflow data.
6. Add request correlation ID handling, convert error paths to RFC 9457, and
   test security and controller error contracts. Preserve successful API
   envelopes.
7. Add workflow and stage schema, repositories and explicit transition
   service; test concurrency and tenant scope. Define the document-storage
   port without a provider.
8. Add browser Supabase session/auth UX and the typed API client that gets the
   current SDK access token. Keep Vite configuration to public project
   settings.
9. Add backend security/integration tests, a PostgreSQL migration run, and
   focused frontend auth/API tests; run Maven tests and frontend type-check/
   production build.
10. Update README and environment templates only when implementation values
    and setup behavior are known; document that the browser key is public and
    that no service-role key belongs in frontend configuration.

## Decisions requiring confirmation

The following are genuinely unresolved in the Phase 0 records; the rest of
this plan follows decisions already made there.

1. **Approval separation:** decide during workflow planning whether
   reviewer/approver separation is required. The initial organisation roles
   are `OWNER`, `ADMIN`, `ANALYST`, and `VIEWER`, with the permission baseline
   documented in the organisation authorization area above.
2. **Membership onboarding and organisation creation:** confirm whether any
   authenticated user may create an organisation (becoming its server-assigned
   owner), and whether initial memberships are invitation-only or use another
   onboarding process. The API must never accept client-supplied owner or
   role values whichever policy is chosen.
3. **Conditional JWT key decision:** if the selected Supabase project is
   currently configured for HS256, confirm whether to rotate/migrate to
   asymmetric signing or retain HS256 with a protected server-only secret.
   The algorithm, issuer and audience must first be verified against the
   actual project; they are not recorded in the repository.

The initial frontend auth choice is email/password with public sign-up, as
confirmed for Slice 4. This does not decide the member invitation or
organisation-onboarding policy.
