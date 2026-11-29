# Requirements check

The audit started at `aea3e7c` on 29 November 2026. The follow-up covers the proxy and multipart fixes, the CI workflow, search verification and recovery, the README, and publication of the audited revision. Each row links the implementation and the strongest evidence located. Structural requirements may use a static check. **Done** means the cited evidence supports the requirement. **Partial** identifies a confirmed gap in part of the requirement. **Missing** identifies an expected implementation that was absent. **Suspected** marks an unverified scenario and gives a way to check it.

## Checks run

- Backend `./gradlew test` passed with 196 tests and no skips after the search follow-up. Frontend `npm test`, `npm run lint`, and `npm run build` passed, including all 47 frontend tests.
- Default and debug Compose configurations validated. A fresh disposable Compose build ran [scripts/smoke.sh] with ephemeral loopback ports. nginx accepted the bundled CSV, MariaDB reported 1,000 creates and zero invalid rows, OpenSearch found the imported frame, and an edit appeared in history. A separate direct-route HTTP check returned the React shell. Earlier interactive browser evidence is recorded in [INSTRUCTIONS.md](../INSTRUCTIONS.md) and [README.md](../README.md).
- Follow-up disposable-stack checks exercised duplicate CSV parts under the same and different field names, and JSON gateway errors with supplied, missing, and invalid request IDs. The proxy fault check also verified that nginx logs omitted a synthetic search term.
- `actionlint` validated the workflow. The Compose build and smoke commands also ran locally. The first hosted run will verify the GitHub Actions runner.
- GitHub reported the repository as public. Before the follow-up commits, origin's `main` matched the audited revision and its Entire checkpoint refs included the earlier review fixes.

## Exercise instructions

[INSTRUCTIONS.md](../INSTRUCTIONS.md) §§1–6. The implementation-history section is evidence for past checks.

| Requirement | Status | Implementation | Test or manual check |
| --- | --- | --- | --- |
| §§1–3 Pick a coherent OOH inventory scope and use the supplied design system. | Done | [App], [FramesPage], [FrameFormPage], [ImportPage], [FrameHistory], [main], [README.md](../design-system/README.md) | [App.test] route and workflow tests. The runtime copy of the design-system CSS and tokens is byte-for-byte identical to the supplied files. |
| §2 One-command stack with one authoritative domain datastore. | Done | [docker-compose.yml](../docker-compose.yml), [application.yml], [README.md](../README.md) | Default and debug Compose configurations validate. Fresh-volume smoke through nginx. |
| §2 & §5 Use an AI coding assistant and install and use Entire for git checkpoints. | Done | [.entire/settings.json](../.entire/settings.json), commit trailers and remote checkpoint refs | `entire status` identified Codex and sync to origin. Commits `c28335d`, `ab6cdeb`, and `bf2b621` carry checkpoint trailers. |
| §3 Add a frame through the running application and persist it. | Done | [FrameFormPage], [FrameController], [FrameService], [JpaFrameStore] | [FrameApiIntegrationTest] creates and fetches an attributed draft. [App.test] opens authoritative detail after create. Compose smoke creates a draft through nginx. |
| §3 Edit an existing frame and persist the changes. | Done | [FrameFormPage], [FrameController], [FrameService], [JpaFrameStore] | [FrameEditApiIntegrationTest] replaces editable state and records changes. Compose smoke edits a draft and reads its history. |
| §3 User-driven CSV upload, validated on the supplied export. | Done | [ImportPage], [ImportController], [ImportSubmissionService], [ImportJobRunner], [data/inventory_frame.csv](../data/inventory_frame.csv) | [FullInventoryImportIntegrationTest] imports and repeats the canonical file. Compose smoke uploads it through nginx and looks up an imported frame. |
| §3 View a frame's audit history. | Done | [FrameHistory], [Timeline], [FrameController], [FrameChangeJpaRepository] | [FrameHistoryApiIntegrationTest] verifies history pagination, filters, and missing frames. [App.test] verifies the timeline and its import links. Compose smoke checks the new edit event. |
| §4 Inspect the CSV and prototype, model the business groups, and record assumptions. | Done | [scripts/profile_csv.py], [design-system/direction-a.jsx](../design-system/direction-a.jsx), [Frame], [FrameEntity], [DECISIONS.md](DECISIONS.md) | [CsvFrameReaderTest] uses legacy rows. [FrameStoreIntegrationTest] round-trips a complete frame. Direct CSV check found 1,000 unique records with max ID `2000118481`. That is the checked-in file's count. |
| §6 Public GitHub repository with the solution and all run inputs. | Done | [GitHub repository](https://github.com/davodm/frame-inventory), [README.md](../README.md), [docker-compose.yml](../docker-compose.yml), the two Dockerfiles, Gradle wrapper, and npm lockfile | GitHub reported `PUBLIC` and remote `main` pointed to the audited code revision `aea3e7c` at the start of the follow-up. The checked-in run inputs built successfully in the disposable stack. |
| §6 README explains setup, design decisions and trade-offs. | Done | [Quick start](../README.md), [main decisions and trade-offs](../README.md#main-decisions-and-trade-offs), [tests and smoke check](../README.md#tests-and-smoke-check), [Entire checkpoints](../README.md#entire-checkpoints) | The quick-start and smoke commands match the Compose audit. The README explains the persistence, edit, import, and search trade-offs and links to the accepted decisions. The Entire CLI listed checkpoints and opened the documented commit in a full clone of the public repository. |
| §6 Publish linked Codex sessions for review. | Done | [.entire/settings.json](../.entire/settings.json), [checkpoint instructions](../README.md#entire-checkpoints), Git commit trailers | This repository uses Entire's Git refs storage. `git ls-remote` returned 56 published checkpoint refs, including the exact IDs linked from `c28335d`, `ab6cdeb`, and `bf2b621`. The README example opened in a full public clone. |

## Accepted decisions

### Persistence stack

[Decision](DECISIONS.md#2026-11-28--persistence-stack)

| Requirement | Status | Implementation | Test or manual check |
| --- | --- | --- | --- |
| L7–16 MariaDB is authoritative, Spring Data JPA persists application data, and Flyway alone evolves the schema. Hibernate validates the mappings. | Done | [docker-compose.yml](../docker-compose.yml), [build.gradle], [application.yml], [V1__create_frame_persistence.sql] through [V4__add_frame_search_outbox.sql] | [ApplicationTests] and [PersistenceSchemaIntegrationTest] start against real MariaDB. No MongoDB service or volume appears in the default Compose file. |
| L14–16 Frame/history writes share a MariaDB transaction and persistence integration tests use that database. | Done | [FrameStore], [JpaFrameStore], [MariaDbTestConfiguration] | [FrameHistoryTransactionIntegrationTest] checks both commit and rollback. [FrameSearchSyncStoreIntegrationTest] checks that rollback also removes outbox work. |

### Frame persistence model

[Decision](DECISIONS.md#2026-11-28--frame-persistence-model)

| Requirement | Status | Implementation | Test or manual check |
| --- | --- | --- | --- |
| L22–32 Separate root, location, format, format definitions, commercials, references, links, changes, and jobs by persistence concern. | Done | [V1__create_frame_persistence.sql], [V2__seed_format_definitions.sql], [V3__expand_import_jobs.sql], [FrameEntity] | [PersistenceSchemaIntegrationTest] checks tables and format seeds. [FrameStoreIntegrationTest] round-trips the aggregate. [ImportJobStoreIntegrationTest] round-trips lifecycle data. |
| L36–39 Internal BIGINT primary key and immutable unique business ID. Preserve imported IDs and reserve UI allocation from 3,000,000,000. | Done | [V1__create_frame_persistence.sql], [FrameEntity], [JpaFrameIdAllocator], [CsvFrameReader] | [FrameIdAllocatorIntegrationTest], [FullInventoryImportIntegrationTest], [CsvFrameReaderTest] reserved-range cases, and the direct max-ID check above. |
| L43 Store nullable spatial point as X=longitude, Y=latitude. Import scalar coordinates and disregard legacy location text. | Done | [FrameLocationEmbeddable], [FramePersistenceMapper], [CsvFrameRowMapper], [CsvFrameHeader] | The mapper constructs `Coordinate(longitude, latitude)`. [FrameStoreIntegrationTest] exercises coordinate round-trip. [CsvFrameReaderTest] covers source coordinates, empty pairs and range checks. |
| L44 Interpret CSV timestamps in Europe/London and persist UTC. Preserve created time on update and advance updated time. | Done | [CsvFrameRowMapper], [JpaFrameStore], [application.yml] | [CsvFrameReaderTest] covers summer and winter, [FullInventoryImportIntegrationTest] covers repeat and changed imports, and [FrameStoreIntegrationTest] covers immutable creation time. |
| L45–47 Preserve site and panel text, numeric inventory site, coded illumination, and nullable monetary rate card. | Done | [V1__create_frame_persistence.sql], [FrameLocationEmbeddable], [FrameFormatEmbeddable], [FrameCommercialEmbeddable], [CsvFrameRowMapper] | [CsvFrameReaderTest] legacy mapping assertions and [FrameStoreIntegrationTest] populated frame round trip. SQL definitions show the declared widths, numeric check, and nullable decimal. |
| L48 Constrain status, environment, display type, size class, and pricing grade as strings instead of native database enums. | Done | [V1__create_frame_persistence.sql], [FrameEntity], [FrameLocationEmbeddable], [FrameFormatEmbeddable], [FrameCommercialEmbeddable] | Static check of SQL CHECK constraints and JPA string enums, plus Flyway startup and populated round trip in [FrameStoreIntegrationTest]. |
| L49–51 Derive postcode search normalization, omit legacy postcode components, location ID and duplicated point, and defer prototype-only physical/playback fields. | Done | [CsvFrameHeader], [FrameSearchDocument], [frames-v1.mapping.json], [FrameWriteInput], [V1__create_frame_persistence.sql] | Static schema and request-field check. [CsvFrameReaderTest] accepts ignored headers and [FrameSearchApiIntegrationTest] exercises postcode matching. |
| L29–30 Non-global reference values and canonical symmetric frame links. | Done | [V1__create_frame_persistence.sql], [FrameExternalReferenceEntity], [FrameLinkId], [JpaFrameStore] | [FrameStoreIntegrationTest] checks reused external values and one stored link read symmetrically. |

### JPA mapping for the frame aggregate

[Decision](DECISIONS.md#2026-11-29--jpa-mapping-for-the-frame-aggregate)

| Requirement | Status | Implementation | Test or manual check |
| --- | --- | --- | --- |
| L57–59, L65–67 One JPA entity with three explicitly mapped embedded secondary groups. Keep domain records separate. Separate lifecycle entities for format definitions, references, links, changes, and jobs. | Done | [FrameEntity], [FrameLocationEmbeddable], [FrameFormatEmbeddable], [FrameCommercialEmbeddable], [FramePersistenceMapper], [Frame], [FrameChangeEntity], [ImportJobEntity] | Static mapping and import check, schema validation on boot, and [FrameStoreIntegrationTest]'s populated aggregate round trip. |
| L63 Location-, format- and commercial-only edits advance the root optimistic version. | Done | [FrameEntity], [JpaFrameStore] | [FrameStoreIntegrationTest] directly checks location-only changes. Static check shows format and commercial are embedded in the same versioned entity and use the same write path. |
| L64 Load scalar groups together and keep bulk persistence contexts bounded. | Done | [FrameJpaRepository], [JpaFrameStore], [ImportGroupTransaction], [FrameIndexRebuilder], [ImportJobRunner] | [FrameStoreIntegrationTest] checks ordered bounded reads. Static check shows the three groups share the entity mapping and each worker batch or import unit runs in its own store transaction. |

### Persistence implementation details

[Decision](DECISIONS.md#2026-11-29--persistence-implementation-details)

| Requirement | Status | Implementation | Test or manual check |
| --- | --- | --- | --- |
| L75 Persist incomplete drafts with identity, lifecycle, version and all three structural rows. Defer transition completeness. | Done | [V1__create_frame_persistence.sql], [FrameEntity], [FrameService] | [FrameApiIntegrationTest] creates an incomplete draft. [App.test] verifies its detail. Static check finds no lifecycle-transition route. |
| L76–77 Store immutable field-level JSON history and atomically save single frames or connected import groups through the datastore-neutral port. | Done | [FrameStore], [JpaFrameStore], [FrameChangeJson], [FrameChangeJpaRepository] | [FrameStoreIntegrationTest], [FrameImportGroupIntegrationTest], and [FrameHistoryTransactionIntegrationTest] cover rollback and readback. |
| L78 Nullable POINT and deferred spatial index. | Done | [V1__create_frame_persistence.sql], [FrameLocationEmbeddable] | Static migration check and [FrameApiIntegrationTest] nullable draft and populated coordinate cases. |
| L79 Station-first site name, with airport fallback and separate address. | Done | [CsvFrameRowMapper] | Static check of `preferred(station, airport)` and separate address mapping. [CsvFrameReaderTest] exercises legacy station and location values. |
| L80 Nine format-to-size-group seeds. | Done | [V2__seed_format_definitions.sql] | [PersistenceSchemaIntegrationTest] `flywaySeedsTheKnownFormatDefinitions`. |
| L81 Persist job actor, lifecycle, timestamps, counts, summary and capped issues. Keep CSV in temporary storage. | Done | [V3__expand_import_jobs.sql], [JpaImportJobStore], [ImportFileStorage], [ImportJobRunner], [ImportJobCompletion] | [ImportJobStoreIntegrationTest] checks job persistence and cleanup. [ImportApiIntegrationTest] checks report issue caps. |

### Search architecture and synchronization design gate

[Search architecture](DECISIONS.md#2026-11-28--search-architecture) · [Design gate](DECISIONS.md#2026-11-28--search-synchronization-design-gate)

| Requirement | Status | Implementation | Test or manual check |
| --- | --- | --- | --- |
| L87–96 OpenSearch is the required rebuildable search projection, with versioned mappings and no SQL fallback. Search outages leave authoritative writes available. | Done | [OpenSearchFrameSearch], [FrameIndexRebuilder], [frames-v1.mapping.json], [FrameSearchWorker], [JpaFrameStore] | [FrameIndexStartupIntegrationTest] checks writes during outage and catch-up. [FrameIndexRebuildIntegrationTest] checks corruption repair and verified publication. |
| L102–111 Record the sync design before implementing search, covering consistency, ordering, writes and future deletes, failures, rebuilds, and verification. | Done | [DECISIONS.md](DECISIONS.md) search design and its Verification section | Git history places design commit `5cdfdbe` before `8479bf4`, the first implementation. The verification evidence and remaining unproven scenarios are below. |

### API conventions

[Decision](DECISIONS.md#2026-11-29--api-conventions)

| Requirement | Status | Implementation | Test or manual check |
| --- | --- | --- | --- |
| L117, L131 JSON API under /api with separate create, replace, response, domain and persistence records. | Done | [FrameController], [CreateFrameRequest], [ReplaceFrameRequest], [FrameResponse], [FrameWriteInput], [FrameEntity] | [FrameWriteMvcTest] verifies create/fetch and strict write DTO binding. Static check traces transport mapping through `toCommand` and `FrameResponse.from`. |
| L121–123 Create explicit DRAFT with allocated business ID, 201, Location and representation. GET authoritative frame or 404. PUT replaces editable state and preserves lifecycle status. | Done | [FrameController], [FrameService], [JpaFrameIdAllocator] | [FrameWriteMvcTest], [FrameApiIntegrationTest], [FrameEditApiIntegrationTest] and the Compose smoke cover the end-to-end lifecycle. |
| L124, L161 Search summaries, bounds, filters, sort, exact totals, cursor and facets from OpenSearch. Empty is 200, unavailable is 503. GET detail reads after write from MariaDB. | Done | [FrameController], [FrameSearchParameters], [FrameSearchResponse], [FrameSearchService], [OpenSearchFrameSearch] | [FrameSearchMvcTest], [FrameSearchApiIntegrationTest], [FrameIndexStartupIntegrationTest]. Detailed search behavior is traced below. |
| L125 Return ordered history items and cursor. Support UI/CSV_IMPORT filters, canonical cursor scope, 1–100 limits (default 50), 400 for invalid/repeated values, 404 for absent frame and empty pages for known frames. | Done | [FrameController], [FrameHistoryQuery], [FrameHistoryCursor], [FrameHistoryResponse], [FrameChangeJpaRepository], [FrameService] | [FrameHistoryApiIntegrationTest] checks tie-breaks, paging, cursor/filter mismatch, invalid and repeated parameters, and unknown/empty distinctions. |
| L127–129 Supply current enum values, all format definitions, distinct nonblank regions and town/region pairs. Preserve nonblank spelling/spacing and return null for a missing or blank town region. | Done | [FrameOptionsController], [FrameOptionsService], [FrameOptions], [JpaFrameStore], [FrameJpaRepository] | [FrameOptionsApiIntegrationTest] checks options and persisted location suggestions. |
| L131 Create defaults omitted groups. Replacement requires groups and collection, clears nullable fields and empty references, and binds only declared JSON names and types. | Done | [CreateFrameRequest], [ReplaceFrameRequest], [FrameApiJsonConfiguration], [FrameService] | [FrameWriteMvcTest] rejects malformed and coerced values. [FrameEditApiIntegrationTest] verifies replacement and clearing. |
| L133 Keep server-owned IDs, dates, version, derived size group, change metadata and linked IDs out of writes. Return full frame, UTC timestamps, numeric version and uppercase enums. Preserve leading zeroes and reject prohibited blanks. | Done | [FrameApiJsonConfiguration], [FrameResponse], [FrameWriteInput], [NonBlankValue], [FrameEntityTags] | [FrameWriteMvcTest] rejects server-owned fields. [FrameApiIntegrationTest] round-trips a populated draft. [FrameEditApiIntegrationTest] verifies links are preserved. |
| L137–142 Nullable drafts, conditional status reasons, coordinate pairs and ranges, coded illumination, nonnegative counts/distances, length and decimal bounds, exact stored format code and no trailing country-code spaces. | Done | [FrameWriteInput], [DecimalPrecision], [FrameWriteRules], [FrameService], [JpaFrameStore] | [FrameApiIntegrationTest] and [FrameEditApiIntegrationTest] cover field and business validation. [CsvFrameReaderTest] independently exercises shared status and coordinate rules. |
| L143 External-reference values are nonblank and case-sensitive, with only the allowed system/type pairs and one value per frame/system/type. Values can repeat across frames. | Done | [FrameWriteInput], [FrameWriteRules], [V1__create_frame_persistence.sql], [JpaFrameStore] | [FrameApiIntegrationTest] and [FrameEditApiIntegrationTest] cover invalid references. [FrameStoreIntegrationTest] checks sharing a value across frames. |
| L145 Strong ETags on create/fetch, If-Match on PUT, appropriate 400/412/428, no PUT validator, and no version, time or history effects for a valid no-op. | Done | [FrameController], [FrameEntityTags], [FrameService], [FrameEditableState], [ApiProblemAdvice] | [FrameWriteMvcTest] covers validator headers and preconditions. [FrameEditApiIntegrationTest] covers multiple/weak tags, stale no-op, and identical-state no-op. [FrameHistoryTransactionIntegrationTest] verifies a no-op executes only reads. |
| L147 Accept one nonblank X-User up to 100 characters, preserve it verbatim and default omission to anonymous. Store upload attribution and change actor. | Done | [CurrentUser], [FrameController], [ImportController], [ImportJobRunner], [ImportGroupTransaction] | [FrameApiIntegrationTest] checks missing, repeated and 100-character headers. [FrameEditApiIntegrationTest] checks default edit attribution. [ImportApiIntegrationTest] checks invalid and retained/imported actor. |
| L147 Use the header for take-home attribution. Require trustworthy attribution if a production deployment is introduced. | Done | [CurrentUser], [DECISIONS.md](DECISIONS.md) | Static check confirms the local attribution policy. Production authentication/trusted-gateway behavior is conditional and has no deployment to exercise here. |
| L149–159 RFC 9457 errors with safe messages, traceId, stable codes and structured validation fields. Apply 400/404/412/422/428/500/503 conventions. | Done | [ApiProblemAdvice], [RequestCorrelationFilter], [nginx.conf][nginx.conf L31] | [FrameWriteMvcTest], [FrameSearchMvcTest], [ApiProblemAdviceTest], [ImportApiIntegrationTest], and the [recorded live HTTP error audit](TEST-COVERAGE.md#live-http-error-audit) exercise the named application errors. |
| L149, L292 nginx-generated upload-limit and backend connection failures use the API Problem Detail contract. | Done | [nginx.conf][nginx.conf L23], [ApiProblemAdvice] | A live check with a resolvable backend and no listener returned `502 BACKEND_UNAVAILABLE` with a matching response header and trace ID for supplied, missing, and invalid IDs. Spring-generated errors passed through. The [earlier HTTP audit](TEST-COVERAGE.md#live-http-error-audit) covers nginx 413. |

### Frame write locking and link history

[Decision](DECISIONS.md#2026-11-29--frame-write-locking-and-link-history)

| Requirement | Status | Implementation | Test or manual check |
| --- | --- | --- | --- |
| L167 Lock and check the caller version before modifying references or the rest of the aggregate. | Done | [JpaFrameStore], [FrameJpaRepository] | [FrameEditApiIntegrationTest] `concurrentReferenceAdditionsWithTheSameTagYieldOneConflict` and `competingEditsWithTheSameTagCommitExactlyOneChange`. |
| L169 Lock affected IDs in order and atomically version and audit each endpoint once. New frames start at 0 and record initial links. Peers share attribution/time and old validators become stale. HTTP replacements preserve links. | Done | [JpaFrameStore], [FrameService], [FrameEntityTags] | [FrameImportGroupIntegrationTest] creates and removes linked pairs, [ImportApiIntegrationTest] moves a link through an omitted peer, [FrameEditApiIntegrationTest] checks versioned peers and retained links. |

### CSV import

[Decision](DECISIONS.md#2026-11-29--csv-import)

| Requirement | Status | Implementation | Test or manual check |
| --- | --- | --- | --- |
| L175 Accept one CSV file in the multipart file field, reject multiple file parts with a stable 400 code, and apply the API attribution rules. | Done | [ImportController], [ApiProblemAdvice], [ImportSubmissionService], [CurrentUser] | [ImportMvcTest] checks one file, the wrong field, and multiple files with matching or different field names. Both duplicate shapes returned `400 IMPORT_FILE_COUNT_INVALID` through nginx on a fresh stack. The job lookup returned 404 and the next valid upload received job ID 1. |
| L175 Reject files above 10 MiB with 413 before creating a job. | Done | [application.yml], [ImportFileStorage], [ImportSubmissionService], [ApiProblemAdvice] | [ImportFileStorageTest], [ImportApiIntegrationTest], and [live 413 checks](TEST-COVERAGE.md#live-http-error-audit). Runtime allows 11 MiB for the multipart body, including overhead. |
| L175 Reject CSV syntax and invalid UTF-8 anywhere before creating a job, with safe CSV_INVALID messages. | Done | [CsvFrameReader], [ImportSubmissionService], [ApiProblemAdvice] | [ImportApiIntegrationTest] `rejectsMalformedCsvWithoutEchoingTheCell` and `rejectsCsvThatIsNotUtf8BeforeCreatingAJob`. |
| L175, L179 Enforce the listed mapped headers, accept known ignored ones, allow any order, and reject missing, unknown, duplicate or blank headers with safe structured CSV_HEADER_INVALID issues. | Done | [CsvFrameHeader], [CsvFrameReader], [ApiProblemAdvice] | [CsvFrameReaderTest] checks required/ignored headers. [ImportApiIntegrationTest] checks safe errors and no job on an invalid header. Static comparison checked the header sets and name-based mapping. |
| L177 Count blank and invalid records toward 10,000 without buffering the submission. Exclude the header and enforce the limit both at submission and worker read. | Done | [CsvFrameReader], [ImportSubmissionService], [ApiProblemAdvice] | [ImportApiIntegrationTest] `countsBlankAndInvalidRecordsTowardsTheUploadLimitBeforeCreatingAJob`. [CsvFrameReaderTest] exercises the separate staged-read limit. |
| L181 Persist a pending attributed job and stage a generated temporary file. Return 202 with Location and a pending representation. Process jobs serially and only clean worker-owned files after a terminal result. | Done | [ImportController], [ImportSubmissionService], [ImportTaskQueue], [ImportFileStorage], [ImportJobCompletion] | [ImportMvcTest] and [ImportApiIntegrationTest] check 202 and Location. [ImportTaskQueueTest] checks serial execution. [ImportJobStoreIntegrationTest] verifies file retention and deletion around DB write failure. |
| L183 Retry a rejected FAILED update only for its job, back off from 250 ms to five seconds, stop outside PENDING/RUNNING or at shutdown, and fail interrupted jobs and clear staged files at startup. | Done | [ImportJobCompletion], [JpaImportJobStore], [ImportRecovery] | [ImportJobCompletionTest] checks capped intervals, terminal state and shutdown. [ImportJobStoreIntegrationTest] uses a MariaDB trigger to reject the update, checks another RUNNING job survives, and exercises startup cleanup. |
| L185 Match by immutable ID. Reject reserved new IDs, allow updates in that range, reject every duplicate including rows with a readable ID but incorrect column count. | Done | [CsvFrameReader], [CsvFrameRowMapper], [FrameImportPlanner], [JpaFrameStore] | [CsvFrameReaderTest], [FullInventoryImportIntegrationTest], and [ImportApiIntegrationTest] cover reserved IDs and duplicate valid/malformed rows. |
| L187 Treat mapped CSV fields including lifecycle as authoritative. Apply the same business/field rules and coordinate-pair handling as HTTP without using the legacy point text. | Done | [CsvFrameRowMapper], [FrameWriteInput], [FrameWriteRules], [FrameImportCandidate], [JpaFrameStore] | [CsvFrameReaderTest] covers common rules and invalid pairs. [FrameImportGroupIntegrationTest] checks CSV-managed updates and repeats. |
| L189 Preserve ID and initial CSV timestamps on insert and creation time on update. Commit independent valid groups, with no mutation from invalid or unchanged rows. | Done | [JpaFrameStore], [ImportGroupTransaction], [ImportJobRunner] | [FullInventoryImportIntegrationTest] covers canonical import, repeat, one changed record and one invalid row. [ImportApiIntegrationTest] verifies other groups commit despite invalid rows. Separate group transactions leave earlier commits intact on a later failure. |
| L191 Compare normalized editable state for import and edit, using numeric decimals and reference membership and including status and links. Exclude derived and server values, then compute diffs. | Done | [FrameEditableState], [FrameService], [JpaFrameStore], [ChangeDetector] | [FrameEditableStateTest], [FrameEditApiIntegrationTest], and [FrameImportGroupIntegrationTest] exercise normalized no-ops and meaningful changes. |
| L193 Read the Format Definition catalogue once per job and reuse its exact codes for validation and all write retries. | Done | [ImportJobRunner], [CsvFrameReader], [ImportGroupTransaction], [JpaFrameStore] | Static call-chain check finds one `findFormatCodes` before planning. The same set is passed to the reader and all group attempts. [CsvFrameReaderTest] checks unknown formats. |
| L195 Resolve comma-separated desired links, remove self-links, require valid existing/in-file peers and agreeing declarations. Use connected groups including current and omitted peers, with one advance and audit event per changed frame. | Done | [CsvFrameRowMapper], [CsvFrameLinkGroups], [FrameImportPlanner], [JpaFrameStore] | [CsvFrameReaderTest], [FrameImportPlannerTest], [FrameImportGroupIntegrationTest], and [ImportApiIntegrationTest] cover self-links, contradictions, group atomicity and moves via omitted peers. |
| L197 Protect readable IDs of rejected rows against changes to their links until the rejection set stabilizes. Existing links may remain. | Done | [CsvFrameLinkGroups], [CsvFrameRowMapper] | [ImportApiIntegrationTest] rejects changes to a rejected frame. Static check confirms repeated propagation and the readable-ID guard. |
| L199 Write frame mutations and audits atomically with CSV_IMPORT, submitter, job ID and application time. Record initial and changed values, including linked peers. | Done | [ImportGroupTransaction], [JpaFrameStore], [ChangeDetector] | [ImportJobStoreIntegrationTest] checks group rollback and write timestamp under lock. [ImportApiIntegrationTest] and [FrameImportGroupIntegrationTest] check attribution and link events. |
| L201 Report job lifecycle, timestamps, totals/outcomes, warning count, safe issues capped at 100, and truncation. Use terminal statuses for success, invalid rows and interruptions/failures. | Done | [ImportResponse], [ImportJobRunner], [ImportIssue], [ImportJobCompletion], [JpaImportJobStore] | [ImportApiIntegrationTest] covers reports, partial and capped issues. [ImportJobStoreIntegrationTest] covers interrupted and rejected failure updates. Success selection checks invalid rows, so warning count alone does not change it. |
| L203 Expand import job persistence in a new migration, including actor, states, unsigned outcome counters, JSON and truncation fields. | Done | [V1__create_frame_persistence.sql], [V3__expand_import_jobs.sql], [ImportJobEntity] | Static comparison of migrations and [ImportJobStoreIntegrationTest] lifecycle round trip after Flyway. |

### History design

[Decision](DECISIONS.md#2026-11-29--history-design)

| Requirement | Status | Implementation | Test or manual check |
| --- | --- | --- | --- |
| L209 One application-written immutable event per changed version, with actor/time/source/job and field-level JSON. Create records initial values, symmetric link updates include peers. | Done | [JpaFrameStore], [FrameChangeEntity], [FrameChangeJson], [ChangeDetector] | [ChangeDetectorTest], [FrameHistoryTransactionIntegrationTest], [FrameImportGroupIntegrationTest] and [FrameApiIntegrationTest] cover creation, changes and atomicity. |
| L211 Use shared ordered business-field diffs followed by link diffs. Store field/before/after and expose field/label/from/to with a raw-key fallback. | Done | [ChangeDetector], [JpaFrameStore], [FrameChangeJson], [FrameHistoryResponse] | [ChangeDetectorTest] checks ordering and equality. [FrameStoreIntegrationTest] reads stored history. [FrameHistoryApiIntegrationTest] and [App.test] exercise history display. |
| L213–215 Sample time after locking, share it within the write, carry CSV attribution, and keep history unchanged for rejected and unchanged rows. | Done | [JpaFrameStore], [ImportGroupTransaction], [FrameService] | [ImportJobStoreIntegrationTest] `timestampsImportAfterTheEditThatHeldItsLock` and group rollback. [FullInventoryImportIntegrationTest] checks unchanged history after repeat imports. |

### Frame search with OpenSearch

[Decision](DECISIONS.md#2026-11-29--frame-search-with-opensearch)

| Requirement | Status | Implementation | Test or manual check |
| --- | --- | --- | --- |
| L226, L239 Transactional outbox from both write paths. Include affected peers and skip invalid, unchanged, and rolled-back writes. Keep search delivery independent of request and CSV work. | Done | [JpaFrameStore], [SearchOutbox], [V4__add_frame_search_outbox.sql], [FrameSearchWorker], [ImportTaskQueue] | [FrameSearchSyncStoreIntegrationTest] checks rollback and link peers. [FrameIndexStartupIntegrationTest] checks no-op and commits during outage. [FullInventoryImportIntegrationTest] proves no-op and invalid import logic. |
| L230 Bound text and allow repeatable environment, region, status and display-type filters, with OR within a field and AND across fields. | Done | [FrameSearchParameters], [OpenSearchFrameQueries] | [FrameSearchMvcTest] verifies validation. [FrameSearchApiIntegrationTest] applies each filter and combines repeated values. |
| L231–232 Map one document per business ID with versioned exact, analyzed, calendar and numeric fields. Normalize postcode for lookup and keep stored values for display. Search all named fields with bounded text/fuzzy work, exact/phrase boosts and one-edit identifier fallback. | Done | [frames-v1.mapping.json], [FrameSearchDocument], [OpenSearchFrameIndex], [OpenSearchFrameQueries], [OpenSearchFrameSearch], [FrameSearchParameters] | [FrameSearchApiIntegrationTest] checks exact versus fuzzy, ID/postcode/reference lookup and fallback. Static check maps the rest of the field list and expansion bounds. |
| L233, L235 Default relevance/recency ordering, supported explicit sorts, frame ID tie-breaks, two-minute Point in Time and query-scoped search_after cursors. Reject expired or incompatible cursors. | Done | [OpenSearchFrameQueries], [OpenSearchFrameSearch], [FrameSearchCursor], [FrameSearchParameters] | [FrameSearchCursorTest] checks exact expiry and numeric sort values. [FrameSearchApiIntegrationTest] checks full update precision, tie-breaking and a stable cursor across alias publication. |
| L234–235 Exact total, 1–100 results (default 50), nullable cursor, self-excluding facets from one snapshot, zero counts for known enum/selected regions, empty 200 and inclusive school bounds. | Done | [FrameSearchParameters], [OpenSearchFrameQueries], [OpenSearchFrameSearch], [FrameSearchResponse] | [FrameSearchApiIntegrationTest] checks filter bounds, exact totals, facets across pages and >256 region buckets. [FrameSearchMvcTest] checks the response contract. |
| L240 Bounded delivery using a committed MariaDB snapshot, full documents outside the SQL transaction, and strict external versions equal to frame version + 1. Acknowledge successful items or version conflicts independently. | Done | [FrameOutboxIndexer], [JpaFrameStore], [OpenSearchFrameIndex], [SearchOutbox] | [FrameSearchSyncStoreIntegrationTest] checks stale delivery, replay via a pre-indexed version, and item-level acknowledgment and retained failure. |
| L240 Defer hard deletion. If introduced, advance version and leave a durable tombstone excluded from hits and facets. | Done | [DECISIONS.md](DECISIONS.md), [FrameController], [FrameStore] | Static route and port checks show hard deletion is deferred. If introduced, exercise a delete and a stale outbox delivery against both stores. |
| L241 Retry transient failures with capped backoff, retain permanent failures for inspection, and expose pending count/age and permanent failure gauges. | Done | [FrameOutboxIndexer], [SearchOutbox], [V4__add_frame_search_outbox.sql] | [FrameSearchSyncStoreIntegrationTest] asserts retained error and failed count. The outage test checks catch-up, and the source caps retry delays. |
| L241 Use an index rebuild to recover from permanent outbox failures and retain failed entries for inspection. | Done | [SearchOutbox][SearchOutbox L28], [FrameIndexRebuilder], [FrameSearchWorker], [recovery instructions](../README.md#known-limitations) | Backfill reads current MariaDB frames independently of the outbox's failed rows. [FrameIndexRebuildIntegrationTest] verifies repair and publication of a replacement index. [FrameSearchSyncStoreIntegrationTest] verifies that a permanent failure leaves its row and last error available for inspection. |
| L241 Direct frame reads are read-after-write. Import can finish before search catches up. Oldest pending age proxies freshness and excludes unmeasured refresh latency. | Done | [JpaFrameStore], [ImportJobRunner], [SearchOutbox], [OpenSearchFrameIndex], [FrameSearchWorker] | [FrameIndexStartupIntegrationTest] commits and reads during outage, sees pending age increase, then observes indexed results and age return to zero. |
| L242 Enforce a single two-second search budget, including PIT and follow-up queries. Return safe 503 SEARCH_UNAVAILABLE for unavailable, timed-out or incomplete results and count once. Keep MariaDB functions available. | Done | [OpenSearchFrameSearch], [FrameSearchService], [ApiProblemAdvice], [FrameController] | [FrameIndexStartupIntegrationTest] checks ~2-second response against injected latency and writes/import during outage. [FrameSearchMvcTest] checks 503 and one counter increment. Static check verifies timeout and failed-shard guards. |
| L246–247 Start against MariaDB independently of OpenSearch, schedule startup rebuild and retry, backfill new generation in bounded ID batches while serving the old alias, and deliver to candidate and active index. | Done | [docker-compose.yml](../docker-compose.yml), [FrameSearchWorker], [FrameIndexRebuilder], [FrameOutboxIndexer] | [FrameIndexStartupIntegrationTest] starts without OpenSearch then recovers. [FrameSearchSyncStoreIntegrationTest] adds a row behind the backfill cursor and proves catch-up. Static check follows both target writes. |
| L248 Refresh and verify every ID/version and a representative document, then atomically cut over. Keep current search live and retry after rejection. | Done | [FrameIndexRebuilder], [OpenSearchFrameIndex], [FrameSearchWorker] | [FrameIndexRebuildIntegrationTest] repairs a drifted active document and rejects same-count candidates with a wrong non-sample ID/version. The live smoke found a frame after full import. The test exercises verification before the alias action and confirms the original alias still serves results on rejection. |
| L248 Retain committed outbox work at cutover, persist generation lifecycle, resolve active generation by alias on startup or ambiguous publication, and retain old generations beyond PIT expiry. | Done | [V4__add_frame_search_outbox.sql], [SearchIndexGenerations], [FrameSearchWorker], [OpenSearchFrameIndex] | [FrameIndexRebuildIntegrationTest] verifies restart recovery from both persisted cutover states. [FrameSearchApiIntegrationTest] exercises an open cursor across alias publication. The generation store retains prior indexes for 130 seconds. |
| L258 Verify real-store ranking, normalization, drafts, facets, snapshot/cursor behavior, no-op, rollback, peers, bulk failures, duplicate/stale delivery, outage/catch-up, concurrent backfill writes and repair. | Done | [FrameSearchApiIntegrationTest], [FrameSearchCursorTest], [FrameSearchSyncStoreIntegrationTest], [FrameIndexStartupIntegrationTest], [FrameIndexRebuildIntegrationTest] | The linked suite covers these in OpenSearch and MariaDB or via the cursor codec for deterministic expiry. |
| L258 Verify stable paging through an edit to a frame already in the active generation. | Done | [OpenSearchFrameSearch], [FrameSearchApiIntegrationTest] | The test opens a cursor, edits the first frame through the API, and delivers the outbox to the active index. A fresh search sees the frame move to the end. The original cursor returns every frame exactly once in the original order. |
| L258 Verify recovery from the state left by a crash after indexing and before acknowledgment. | Done | [FrameOutboxIndexer], [OpenSearchFrameIndex], [FrameSearchSyncStoreIntegrationTest] | The existing fixture indexes a document while its MariaDB outbox row is still pending. Redelivery at the same strict external version produces a safe conflict. The indexer acknowledges that row, keeps the indexed document, and retains the unrelated failed row. |
| L258 Verify restart around alias swap. | Done | [FrameSearchWorker], [SearchIndexGenerations], [FrameIndexRebuildIntegrationTest] | The test starts a fresh worker with a candidate registered before the swap, and again with the alias already moved before retirement. Each case serves the index selected by the persisted alias, schedules retirement of the inactive generation, and publishes a fresh index with the pending write. |

### Frontend approach and scope

[Decision](DECISIONS.md#2026-11-29--frontend-approach-and-scope)

| Requirement | Status | Implementation | Test or manual check |
| --- | --- | --- | --- |
| L264 Direction A layout with sidebar, inventory table and dedicated detail, edit and history. | Done | [App], [AppShell], [FramesPage], [FrameDetailPage], [FrameFormPage], [FrameHistory], [design-system/direction-a.jsx](../design-system/direction-a.jsx) | Static comparison with supplied Direction A and [App.test] route/workflow checks. Past browser checks are recorded in [INSTRUCTIONS.md](../INSTRUCTIONS.md) and [README.md](../README.md). |
| L268 Deliver search, create, edit, history and visible CSV upload. Store search text and filters in the URL and show import outcomes, partial success and row issues. | Done | [FramesPage], [frameSearchParams], [frameRoutes], [Rail], [ImportPage], [FrameFormPage] | [App.test] tests URL-backed filters, debounce, expired cursor recovery, imports, and history. The past browser smoke exercised all five workflows. |
| L269 One sectioned form for draft create and edit, readonly status, conditional reason, incomplete drafts and direct access to sections. | Done | [FrameFormPage], [frameFormValues], [StatusChip] | [App.test] draft and edit tests. Static check of shared sections and controls shows the conditional reason and status rendering. |
| L270 Defer map, master data, external ID editing and saved-search screens. Display location and read-only external references, keep references searchable/carried in replacements, and populate choices/suggestions from the meta API. | Done | [App], [FrameDetailPage], [FrameFormPage], [frameFormValues], [frameQueries], [OpenSearchFrameQueries] | Static route and field inventory. [App.test] checks external-reference carry-forward. [FrameSearchApiIntegrationTest] tests reference lookup and [FrameOptionsApiIntegrationTest] tests the catalog. |
| L274 Typed HTTP clients and TanStack Query caching, invalidation and polling to terminal import status. | Done | [main], [client], [frames], [imports], [frameQueries], [FrameFormPage], [ImportPage] | [client.test] checks request/response contracts. [App.test] covers reopening after cache invalidation, import polling and navigation. |
| L275 Preserve signed 64-bit integer precision on the wire and use decimal route strings. | Done | [client], [frames], [frameFormValues], [frameRoutes] | [client.test] round-trips a 64-bit site number and rejects rounded numbers. [App.test] checks an ID beyond the safe JavaScript integer range in navigation. |
| L276 Show authoritative detail after save. Use GET validators with If-Match and preserve unsaved state on 412. | Done | [FrameFormPage], [FrameDetailPage], [frameQueries], [frames] | [App.test] tests create detail, 412/draft retention and fresh validators before reopening. |
| L277 Adopt a newer frame and ETag when clean, including reverted edits. Preserve dirty input and show conflict when the query refetches. | Done | [FrameFormPage][FrameFormPage L142] | [App.test][App.test L262] checks untouched/reverted inputs, latest If-Match and edited-field payload. [App.test][App.test L286] checks dirty state and undo after a refetch. |
| L278 Controlled inputs, coordinate feedback, backend validation, inline field issues and form-level errors. | Done | [FrameFormPage], [frameFormValues], [RequestError], [ApiProblemAdvice] | [App.test] checks coordinates and nested server-issue placement. Backend validation is traced under API conventions. |
| L282 Save the last ten accepted submissions locally with ID, filename and request time. Resolve current reports by ID, including links from history. | Done | [recentImports], [ImportPage], [imports], [Timeline] | Static storage cap, shape and accepted-upload check. [App.test] checks history-to-report navigation, polling and recent report linking. |
| L286 Editable Acting as name with trim, limit and header validation. Persist and restore it with Guest default, send it with create/edit/upload, and bind it to the import at submission. | Done | [actingUser], [Topbar], [AppShell], [client], [FrameFormPage], [ImportPage], [ImportSubmissionService] | [App.test] covers Guest, invalid names and saved actor. [client.test] checks headers and multipart. [ImportApiIntegrationTest] checks stored submission actor and audit attribution. |

### Runtime and containers

[Decision](DECISIONS.md#2026-11-29--runtime-and-containers)

| Requirement | Status | Implementation | Test or manual check |
| --- | --- | --- | --- |
| L292 One-command reviewer stack, Node build and nginx SPA, same-origin proxy preserving API path, query and request ID, 11 MiB proxy cap, and Vite local proxy. | Done | [docker-compose.yml](../docker-compose.yml), [src/frontend/Dockerfile], [nginx.conf], [vite.config.ts], [README.md](../README.md) | Fresh Compose smoke through nginx, a direct history URL returning HTTP 200 with the SPA shell, and [recorded request-ID and size checks](TEST-COVERAGE.md#live-http-error-audit). Frontend lint/build passed. The Vite proxy is checked in configuration. |
| L294 Java 21 build/runtime, non-root service account and owned import stage, 384 MiB backend heap, no Compose memory cap, and measured build/import/rebuild before setting limits. | Done | [src/backend/Dockerfile], [docker-compose.yml](../docker-compose.yml), [README.md](../README.md) | Dockerfile and Compose source check, fresh image build and successful staged CSV import. README records build/import/rebuild observations from prior ARM64 runs. |
| L296 Default loopback frontend/backend ports, optional debug database/search ports, and project-scoped resources. | Done | [docker-compose.yml](../docker-compose.yml), [compose.debug.yaml](../compose.debug.yaml) | Both Compose configs validate. Static check confirms all four bindings and no fixed container/volume names. Disposable smoke used a separate project and ephemeral loopback host ports. |
| L298 Independent MariaDB and single-node OpenSearch, database-first backend and readiness-first nginx, grace periods and separate search health. Accept yellow/green and disable mmap and memory locking. | Done | [docker-compose.yml](../docker-compose.yml), [application.yml], [DatabaseReadinessIndicator], [OpenSearchHealthIndicator] | Compose config check covers topology, grace, health script and mmap. Memory locking is left disabled. [DatabaseReadinessIntegrationTest] and [FrameIndexStartupIntegrationTest] cover separate dependency health. |

### Testing and observability

[Decision](DECISIONS.md#2026-11-29--testing-and-observability)

| Requirement | Status | Implementation | Test or manual check |
| --- | --- | --- | --- |
| L304–308 Layer tests by behavior. Use unit cases for status, coordinates, London time, leading zeroes, duplicate IDs, link planning and normalized no-ops. | Done | [build.gradle], [CsvFrameReaderTest], [FrameImportPlannerTest], [FrameEditableStateTest], [ChangeDetectorTest] | Unit suite covers the listed cases, including winter conversion and reversed reference ordering. |
| L309 Spring MVC slice for strict JSON, multipart, response headers, preconditions, ProblemDetail and correlation. | Done | [FrameWriteMvcTest], [ImportMvcTest], [FrameSearchMvcTest], [ApiProblemAdviceTest] | The three slices exercise request binding and transport contracts. MariaDB-backed error tests complement the slices for log and trace correlation. |
| L310 Real MariaDB and OpenSearch for schema, one-winner edits, atomic history/outbox, canonical import and repeat, partial and interrupted imports, search ranking/cursors/delivery and commits during outage. | Done | [MariaDbTestConfiguration], [OpenSearchTestConfiguration], [ProxiedOpenSearchTestConfiguration], [build.gradle] | See the linked persistence, search, and CSV integration tests above. [FullInventoryImportIntegrationTest] verifies the exact bundled input. Crash and restart evidence are tracked separately under L258. |
| L311 Vitest and Testing Library cover loading/empty/error, URLs and cursors, 412 draft retention, import polling and history-to-job navigation. | Done | [package.json], [App.test], [client.test] | Frontend run passed 47 cases, including timed/polling states, retries, cursor recovery and the new edit-refetch tests. |
| L312, L314 Fresh Compose smoke with bounded polls for import, lookup, search visibility and edited history. Browser pass for upload/navigation/direct reload. Run checks before submission and after relevant changes. | Done | [scripts/smoke.sh], [README.md](../README.md), [INSTRUCTIONS.md](../INSTRUCTIONS.md) | Current disposable Compose run passed the HTTP smoke. A direct history URL returned HTTP 200 with the SPA shell during the audit. Browser upload/navigation/reload are recorded from the previous isolated pass. See [checks run](#checks-run) for backend and frontend results. |
| L314 Run app checks and a separate Compose smoke job on Ubuntu for pushes and pull requests to main. Print Compose logs on failure. | Done | [CI workflow](../.github/workflows/ci.yml), [scripts/smoke.sh] | `actionlint` passed. Backend and frontend checks passed locally, and the workflow's Compose startup and smoke commands passed with a disposable project. The first hosted run will verify execution on GitHub. |
| L318 ECS JSON console logs and one terminal-job INFO and committed Frame Change INFO with IDs, counts/field names, versions and time where specified. | Done | [application.yml], [ImportJobCompletion], [ImportTaskQueue], [JpaFrameStore] | [ImportApiIntegrationTest] inspects captured worker/Frame Change logs. Static check shows the frame log hooks to transaction commit and the import logs use job MDC. |
| L319 Exclude raw user input from application and nginx logs. Keep nginx access logs to method, path, status and duration. | Done | [nginx.conf][nginx.conf L1], [application.yml], [ApiProblemAdvice], [ImportJobCompletion], [JpaFrameStore] | [ApiProblemAdviceTest] and [ImportApiIntegrationTest] check application sanitization. Three live connection-failure requests produced access entries with the expected four fields. The synthetic query string was absent from the captured nginx logs. |
| L320 Validate request-ID pattern and length, generate UUID as needed, echo the value in headers and ProblemDetail/MDC, and carry request/job IDs into async work. | Done | [RequestCorrelationFilter], [ApiProblemAdvice], [nginx.conf], [ImportTaskQueue], [ImportJobCompletion] | [ApiProblemAdviceTest] checks unsafe IDs and correlation. [ImportTaskQueueTest] checks worker context isolation. [ImportApiIntegrationTest] checks correlated job logs. [Live nginx and Spring error checks](TEST-COVERAGE.md#live-http-error-audit) cover request-ID echo on normal proxying and nginx 413. |
| L324 Count persisted outcomes and time the work of each import worker run. | Done | [ImportMetrics], [ImportJobCompletion] | [ImportApiIntegrationTest] checks counters and duration across initial, repeat and partial imports. [ImportJobCompletionTest] checks duration recorded once despite retry. |
| L325–326 Record search service latency even on unavailable calls, one unavailable counter, and depth/oldest age/failed gauges with bounded metric labels. Keep individual IDs out of metric labels. | Done | [FrameSearchService], [SearchOutbox], [ImportMetrics] | [FrameSearchMvcTest] checks timer and unavailable counter. [FrameIndexStartupIntegrationTest] checks backlog/age and [FrameSearchSyncStoreIntegrationTest] checks permanent failures. Static meter-tag check finds only fixed outcome labels in custom metrics. |
| L330 Report reachability with name/status/time and dependency-independent liveness. | Done | [HealthController], [application.yml] | [FrameIndexStartupIntegrationTest] checks reachability and liveness during search outage. [DatabaseReadinessIntegrationTest] checks liveness while MariaDB is paused. |
| L331 Database-backed readiness 200/503, three-second probe inside the four-second Compose budget, overlapping checks sharing the pool without changing normal Hikari timeouts. | Done | [DatabaseReadinessIndicator], [application.yml], [docker-compose.yml](../docker-compose.yml) | [DatabaseReadinessIntegrationTest] tests outage deadline, liveness and recovery. Static check verifies the shared future and no application timeout override. |
| L332 Search readiness tracks a usable active alias and stays separate from database-backed readiness. Bound dependency probes and expose lag through metrics. | Done | [OpenSearchHealthIndicator], [OpenSearchConfiguration], [SearchOutbox], [application.yml] | [FrameIndexStartupIntegrationTest] covers initial search unavailability, a later OpenSearch outage, recovery and age. Static check confirms cluster health uses the active alias and the OpenSearch client uses bounded connect/response timeouts. |

## Parts outside this audit

- Fresh interactive browser runs, responsive layout, keyboard and screen-reader review, and cross-browser testing. The new direct-route check used HTTP. The earlier browser walkthrough is recorded separately.
- AMD64 runtime and build execution, a clean anonymous clone of the final published solution, and fresh memory profiling. [README.md](../README.md) documents the earlier ARM64 measurements and the AMD64 runtime limitation.
- Process termination at the outbox acknowledgment and alias-swap boundaries. The integration tests construct the persisted states those failures leave behind and exercise recovery against both datastores.
- Contents of individual Entire sessions or API keys, and the final submission handoff. GitHub and git checks verified visibility and published checkpoint refs for the audited revision.
- Third-party dependency internals, a general security review, raw media/design assets, and exhaustive combinations of CSV field values. I inspected the supplied CSV's record and ID counts, the primary Direction A reference and the application paths linked above.
- Rejected alternatives, future features with no current trigger, and old review-log measurements as independent deliverables. Conditional choices are identified in their relevant rows.

[actingUser]: ../src/frontend/src/actingUser.ts
[ApiProblemAdvice]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/ApiProblemAdvice.java
[ApiProblemAdviceTest]: ../src/backend/src/test/java/com/global/ct/frameinventory/frame/ApiProblemAdviceTest.java
[App]: ../src/frontend/src/App.tsx
[App.test]: ../src/frontend/src/App.test.tsx
[App.test L262]: ../src/frontend/src/App.test.tsx#L262
[App.test L286]: ../src/frontend/src/App.test.tsx#L286
[application.yml]: ../src/backend/src/main/resources/application.yml
[ApplicationTests]: ../src/backend/src/test/java/com/global/ct/frameinventory/ApplicationTests.java
[AppShell]: ../src/frontend/src/components/AppShell.tsx
[build.gradle]: ../src/backend/build.gradle
[ChangeDetector]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/ChangeDetector.java
[ChangeDetectorTest]: ../src/backend/src/test/java/com/global/ct/frameinventory/frame/ChangeDetectorTest.java
[client]: ../src/frontend/src/api/client.ts
[client.test]: ../src/frontend/src/api/client.test.ts
[CreateFrameRequest]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/CreateFrameRequest.java
[CsvFrameHeader]: ../src/backend/src/main/java/com/global/ct/frameinventory/importing/CsvFrameHeader.java
[CsvFrameLinkGroups]: ../src/backend/src/main/java/com/global/ct/frameinventory/importing/CsvFrameLinkGroups.java
[CsvFrameReader]: ../src/backend/src/main/java/com/global/ct/frameinventory/importing/CsvFrameReader.java
[CsvFrameReaderTest]: ../src/backend/src/test/java/com/global/ct/frameinventory/importing/CsvFrameReaderTest.java
[CsvFrameRowMapper]: ../src/backend/src/main/java/com/global/ct/frameinventory/importing/CsvFrameRowMapper.java
[CurrentUser]: ../src/backend/src/main/java/com/global/ct/frameinventory/common/CurrentUser.java
[DatabaseReadinessIndicator]: ../src/backend/src/main/java/com/global/ct/frameinventory/DatabaseReadinessIndicator.java
[DatabaseReadinessIntegrationTest]: ../src/backend/src/test/java/com/global/ct/frameinventory/DatabaseReadinessIntegrationTest.java
[DecimalPrecision]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/DecimalPrecision.java
[Frame]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/Frame.java
[FrameApiIntegrationTest]: ../src/backend/src/test/java/com/global/ct/frameinventory/frame/FrameApiIntegrationTest.java
[FrameApiJsonConfiguration]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/FrameApiJsonConfiguration.java
[FrameChangeEntity]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/persistence/FrameChangeEntity.java
[FrameChangeJpaRepository]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/persistence/FrameChangeJpaRepository.java
[FrameChangeJson]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/persistence/FrameChangeJson.java
[FrameCommercialEmbeddable]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/persistence/FrameCommercialEmbeddable.java
[FrameController]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/FrameController.java
[FrameDetailPage]: ../src/frontend/src/pages/FrameDetailPage.tsx
[FrameEditableState]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/FrameEditableState.java
[FrameEditableStateTest]: ../src/backend/src/test/java/com/global/ct/frameinventory/frame/FrameEditableStateTest.java
[FrameEditApiIntegrationTest]: ../src/backend/src/test/java/com/global/ct/frameinventory/frame/FrameEditApiIntegrationTest.java
[FrameEntity]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/persistence/FrameEntity.java
[FrameEntityTags]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/FrameEntityTags.java
[FrameExternalReferenceEntity]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/persistence/FrameExternalReferenceEntity.java
[FrameFormatEmbeddable]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/persistence/FrameFormatEmbeddable.java
[FrameFormPage]: ../src/frontend/src/pages/FrameFormPage.tsx
[FrameFormPage L142]: ../src/frontend/src/pages/FrameFormPage.tsx#L142
[frameFormValues]: ../src/frontend/src/pages/frameFormValues.ts
[FrameHistory]: ../src/frontend/src/pages/FrameHistory.tsx
[FrameHistoryApiIntegrationTest]: ../src/backend/src/test/java/com/global/ct/frameinventory/frame/FrameHistoryApiIntegrationTest.java
[FrameHistoryCursor]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/FrameHistoryCursor.java
[FrameHistoryQuery]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/FrameHistoryQuery.java
[FrameHistoryResponse]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/FrameHistoryResponse.java
[FrameHistoryTransactionIntegrationTest]: ../src/backend/src/test/java/com/global/ct/frameinventory/frame/FrameHistoryTransactionIntegrationTest.java
[FrameIdAllocatorIntegrationTest]: ../src/backend/src/test/java/com/global/ct/frameinventory/frame/FrameIdAllocatorIntegrationTest.java
[FrameImportCandidate]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/FrameImportCandidate.java
[FrameImportGroupIntegrationTest]: ../src/backend/src/test/java/com/global/ct/frameinventory/frame/FrameImportGroupIntegrationTest.java
[FrameImportPlanner]: ../src/backend/src/main/java/com/global/ct/frameinventory/importing/FrameImportPlanner.java
[FrameImportPlannerTest]: ../src/backend/src/test/java/com/global/ct/frameinventory/importing/FrameImportPlannerTest.java
[FrameIndexRebuilder]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/search/FrameIndexRebuilder.java
[FrameIndexRebuildIntegrationTest]: ../src/backend/src/test/java/com/global/ct/frameinventory/frame/search/FrameIndexRebuildIntegrationTest.java
[FrameIndexStartupIntegrationTest]: ../src/backend/src/test/java/com/global/ct/frameinventory/frame/search/FrameIndexStartupIntegrationTest.java
[FrameJpaRepository]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/persistence/FrameJpaRepository.java
[FrameLinkId]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/persistence/FrameLinkId.java
[FrameLocationEmbeddable]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/persistence/FrameLocationEmbeddable.java
[FrameOptions]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/FrameOptions.java
[FrameOptionsApiIntegrationTest]: ../src/backend/src/test/java/com/global/ct/frameinventory/frame/FrameOptionsApiIntegrationTest.java
[FrameOptionsController]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/FrameOptionsController.java
[FrameOptionsService]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/FrameOptionsService.java
[FrameOutboxIndexer]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/search/FrameOutboxIndexer.java
[FramePersistenceMapper]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/persistence/FramePersistenceMapper.java
[frameQueries]: ../src/frontend/src/frameQueries.ts
[FrameResponse]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/FrameResponse.java
[frameRoutes]: ../src/frontend/src/frameRoutes.ts
[frames]: ../src/frontend/src/api/frames.ts
[frames-v1.mapping.json]: ../src/backend/src/main/resources/search/frames-v1.mapping.json
[FrameSearchApiIntegrationTest]: ../src/backend/src/test/java/com/global/ct/frameinventory/frame/search/FrameSearchApiIntegrationTest.java
[FrameSearchCursor]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/search/FrameSearchCursor.java
[FrameSearchCursorTest]: ../src/backend/src/test/java/com/global/ct/frameinventory/frame/search/FrameSearchCursorTest.java
[FrameSearchDocument]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/search/FrameSearchDocument.java
[FrameSearchMvcTest]: ../src/backend/src/test/java/com/global/ct/frameinventory/frame/FrameSearchMvcTest.java
[FrameSearchParameters]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/FrameSearchParameters.java
[frameSearchParams]: ../src/frontend/src/pages/frameSearchParams.ts
[FrameSearchResponse]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/FrameSearchResponse.java
[FrameSearchService]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/FrameSearchService.java
[FrameSearchSyncStoreIntegrationTest]: ../src/backend/src/test/java/com/global/ct/frameinventory/frame/search/FrameSearchSyncStoreIntegrationTest.java
[FrameSearchWorker]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/search/FrameSearchWorker.java
[FrameService]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/FrameService.java
[FramesPage]: ../src/frontend/src/pages/FramesPage.tsx
[FrameStore]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/FrameStore.java
[FrameStoreIntegrationTest]: ../src/backend/src/test/java/com/global/ct/frameinventory/frame/FrameStoreIntegrationTest.java
[FrameWriteInput]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/FrameWriteInput.java
[FrameWriteMvcTest]: ../src/backend/src/test/java/com/global/ct/frameinventory/frame/FrameWriteMvcTest.java
[FrameWriteRules]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/FrameWriteRules.java
[FullInventoryImportIntegrationTest]: ../src/backend/src/test/java/com/global/ct/frameinventory/importing/FullInventoryImportIntegrationTest.java
[HealthController]: ../src/backend/src/main/java/com/global/ct/frameinventory/HealthController.java
[ImportApiIntegrationTest]: ../src/backend/src/test/java/com/global/ct/frameinventory/importing/ImportApiIntegrationTest.java
[ImportController]: ../src/backend/src/main/java/com/global/ct/frameinventory/importing/ImportController.java
[ImportFileStorage]: ../src/backend/src/main/java/com/global/ct/frameinventory/importing/ImportFileStorage.java
[ImportFileStorageTest]: ../src/backend/src/test/java/com/global/ct/frameinventory/importing/ImportFileStorageTest.java
[ImportGroupTransaction]: ../src/backend/src/main/java/com/global/ct/frameinventory/importing/ImportGroupTransaction.java
[ImportIssue]: ../src/backend/src/main/java/com/global/ct/frameinventory/importing/ImportIssue.java
[ImportJobCompletion]: ../src/backend/src/main/java/com/global/ct/frameinventory/importing/ImportJobCompletion.java
[ImportJobCompletionTest]: ../src/backend/src/test/java/com/global/ct/frameinventory/importing/ImportJobCompletionTest.java
[ImportJobEntity]: ../src/backend/src/main/java/com/global/ct/frameinventory/importing/persistence/ImportJobEntity.java
[ImportJobRunner]: ../src/backend/src/main/java/com/global/ct/frameinventory/importing/ImportJobRunner.java
[ImportJobStoreIntegrationTest]: ../src/backend/src/test/java/com/global/ct/frameinventory/importing/ImportJobStoreIntegrationTest.java
[ImportMetrics]: ../src/backend/src/main/java/com/global/ct/frameinventory/importing/ImportMetrics.java
[ImportMvcTest]: ../src/backend/src/test/java/com/global/ct/frameinventory/importing/ImportMvcTest.java
[ImportPage]: ../src/frontend/src/pages/ImportPage.tsx
[ImportRecovery]: ../src/backend/src/main/java/com/global/ct/frameinventory/importing/ImportRecovery.java
[ImportResponse]: ../src/backend/src/main/java/com/global/ct/frameinventory/importing/ImportResponse.java
[imports]: ../src/frontend/src/api/imports.ts
[ImportSubmissionService]: ../src/backend/src/main/java/com/global/ct/frameinventory/importing/ImportSubmissionService.java
[ImportTaskQueue]: ../src/backend/src/main/java/com/global/ct/frameinventory/importing/ImportTaskQueue.java
[ImportTaskQueueTest]: ../src/backend/src/test/java/com/global/ct/frameinventory/importing/ImportTaskQueueTest.java
[JpaFrameIdAllocator]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/persistence/JpaFrameIdAllocator.java
[JpaFrameStore]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/persistence/JpaFrameStore.java
[JpaImportJobStore]: ../src/backend/src/main/java/com/global/ct/frameinventory/importing/persistence/JpaImportJobStore.java
[main]: ../src/frontend/src/main.tsx
[MariaDbTestConfiguration]: ../src/backend/src/test/java/com/global/ct/frameinventory/MariaDbTestConfiguration.java
[nginx.conf]: ../src/frontend/nginx.conf
[nginx.conf L1]: ../src/frontend/nginx.conf#L1
[nginx.conf L23]: ../src/frontend/nginx.conf#L23
[nginx.conf L31]: ../src/frontend/nginx.conf#L31
[NonBlankValue]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/NonBlankValue.java
[OpenSearchConfiguration]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/search/OpenSearchConfiguration.java
[OpenSearchFrameIndex]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/search/OpenSearchFrameIndex.java
[OpenSearchFrameQueries]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/search/OpenSearchFrameQueries.java
[OpenSearchFrameSearch]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/search/OpenSearchFrameSearch.java
[OpenSearchHealthIndicator]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/search/OpenSearchHealthIndicator.java
[OpenSearchTestConfiguration]: ../src/backend/src/test/java/com/global/ct/frameinventory/frame/search/OpenSearchTestConfiguration.java
[package.json]: ../src/frontend/package.json
[PersistenceSchemaIntegrationTest]: ../src/backend/src/test/java/com/global/ct/frameinventory/PersistenceSchemaIntegrationTest.java
[ProxiedOpenSearchTestConfiguration]: ../src/backend/src/test/java/com/global/ct/frameinventory/frame/search/ProxiedOpenSearchTestConfiguration.java
[Rail]: ../src/frontend/src/components/Rail.tsx
[recentImports]: ../src/frontend/src/pages/recentImports.ts
[ReplaceFrameRequest]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/ReplaceFrameRequest.java
[RequestCorrelationFilter]: ../src/backend/src/main/java/com/global/ct/frameinventory/common/RequestCorrelationFilter.java
[RequestError]: ../src/frontend/src/components/RequestError.tsx
[scripts/profile_csv.py]: ../scripts/profile_csv.py
[scripts/smoke.sh]: ../scripts/smoke.sh
[SearchIndexGenerations]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/search/SearchIndexGenerations.java
[SearchOutbox]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/search/SearchOutbox.java
[SearchOutbox L28]: ../src/backend/src/main/java/com/global/ct/frameinventory/frame/search/SearchOutbox.java#L28
[src/backend/Dockerfile]: ../src/backend/Dockerfile
[src/frontend/Dockerfile]: ../src/frontend/Dockerfile
[StatusChip]: ../src/frontend/src/components/StatusChip.tsx
[Timeline]: ../src/frontend/src/components/Timeline.tsx
[Topbar]: ../src/frontend/src/components/Topbar.tsx
[V1__create_frame_persistence.sql]: ../src/backend/src/main/resources/db/migration/V1__create_frame_persistence.sql
[V2__seed_format_definitions.sql]: ../src/backend/src/main/resources/db/migration/V2__seed_format_definitions.sql
[V3__expand_import_jobs.sql]: ../src/backend/src/main/resources/db/migration/V3__expand_import_jobs.sql
[V4__add_frame_search_outbox.sql]: ../src/backend/src/main/resources/db/migration/V4__add_frame_search_outbox.sql
[vite.config.ts]: ../src/frontend/vite.config.ts
