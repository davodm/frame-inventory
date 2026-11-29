## Decisions

### 2026-11-28 — Persistence stack

**Status:** Accepted

Use MariaDB as the authoritative datastore, Spring Data JPA for application persistence, and Flyway for versioned schema migrations. Flyway exclusively owns schema creation and evolution; Hibernate validates the mapped schema rather than creating or changing it.

This stack provides straightforward transactional writes for a frame and its history, explicit constraints, reproducible migrations, and production-like integration testing. It also fits the mostly structured, scalar shape of the supplied inventory data.

Consequences:

- MongoDB will not store application domain data and should be removed from the completed Compose stack.
- Application writes that change a frame and append its history must share one MariaDB transaction.
- Schema changes require Flyway migrations.
- Integration tests use MariaDB rather than an in-memory substitute.

### 2026-11-28 — Frame persistence model

**Status:** Accepted

Model a frame as an aggregate split across tables by domain concern:

- `frame` owns internal identity, public frame identity, lifecycle, timestamps, description, and optimistic version.
- `frame_location` owns site references, address, administrative location, geographic point, panel number, environment, and school distance.
- `frame_format` owns format, illumination code, slots, size codes, display specification, pixel dimensions, and size class.
- `format_definition` holds format master data, including the size group derived from a format.
- `frame_commercial` owns impact weight, production rate card, pricing grade, and premium status.
- `frame_external_reference` holds pricing and Broadsign identifiers. External values are not globally unique.
- `frame_link` holds normalized links between frames.
- `frame_change` is the immutable audit history and is written in the same transaction as a frame mutation.
- `import_job` records a user-driven CSV upload and associates imported changes with that upload.

Identity rules:

- `frame.id` is the internal `BIGINT` primary key and maps to Java `Long`.
- `frame.frame_id` is an immutable, unique `BIGINT` business key used by the API.
- Imported frame IDs are preserved. The supplied extract's largest value is `2000118481`.
- UI-created frame IDs come from a separate sequence starting at `3000000000`. Values at or above that boundary are reserved for this application; sequence gaps are acceptable.

Data rules:

- Store geographic location as a MariaDB `POINT` using longitude as X and latitude as Y. CSV import builds the point from the scalar `longitude` and `latitude` columns and ignores the duplicated latitude-first `location` text.
- On CSV insert, map `created_date` and `modified_date` to frame `created_at` and `updated_at`, interpreting the source values as `Europe/London` local time and storing UTC. On CSV update, preserve `created_at` and set `updated_at` to the commit time so application time never moves backwards.
- `site_no` is text because the source contains alphanumeric and zero-padded values. `inventory_site_no` is numeric. `panel_number` is `VARCHAR(4)` so current zero-padding is preserved with room to grow.
- `illumination_type_id` remains the numeric code `1`, `2`, or `3`; do not invent labels that the source does not define.
- Retain nullable `production_rate_card` as a decimal monetary value for future use.
- Status, environment, display type, size class, and pricing grade are application enums stored as strings and constrained by the database. Do not use MariaDB native enum columns.
- Postcode components and normalized postcode search values are derived rather than independently editable.
- Do not persist the unreliable CSV `location_id` or its duplicated latitude-first `location` text.
- Defer prototype-only physical dimensions, orientation, slot duration, and plays-per-minute until a feature requires them.

### 2026-11-29 — JPA mapping for the frame aggregate

**Status:** Accepted

Map the scalar state in `frame`, `frame_location`, `frame_format`, and `frame_commercial` as one persistence entity, `FrameEntity`. Use `@SecondaryTable` for the three concern-specific tables and persistence-only `@Embedded` groups for `FrameLocation`, `FrameFormat`, and `FrameCommercial`. Assign each embedded column explicitly to its secondary table.

These persistence types are not domain types. The persistence adapter maps between `FrameEntity` and separate domain records so that domain and application code remain independent of JPA. Records with their own lifecycle or multiplicity—such as format definitions, external references, links, changes, and import jobs—remain separate persistence entities.

Reasons:

- A change to any embedded group dirties the same `FrameEntity`, so the optimistic `frame.version` advances for location-only, format-only, and commercial-only edits as well as changes to the primary table. A shared-primary-key `@OneToOne` child would not automatically increment the root version when only the child changed.
- Loading a frame produces one predictable query across its primary and secondary tables. This avoids lazy one-to-one N+1 queries during CSV import and OpenSearch index rebuilds. Bulk operations must still page through frames in bounded chunks and clear the persistence context between chunks.
- Embedded groups are owned value state and have no independent cascade or orphan-removal lifecycle. This avoids missed cascades, accidental orphan deletion, detached-merge surprises, and delete/insert ordering problems when replacing a shared-primary-key child.
- The MariaDB `POINT` mapping behaves the same in either design. It belongs to the location embeddable, maps to the `frame_location` secondary table, and stores longitude as X and latitude as Y.
- Keeping domain records separate provides the required persistence seam; turning each group into a JPA entity would not improve domain isolation.

The rejected alternative was a root `FrameEntity` with shared-primary-key `@OneToOne` child entities using `@MapsId`, cascades, and orphan removal. Reconsider that design only if a group gains an independent lifecycle or routinely needs to be loaded without the rest of the frame. The accepted mapping intentionally trades selective fetching for simpler aggregate versioning, fetching, and lifecycle behaviour.

### 2026-11-29 — Persistence implementation details

**Status:** Accepted

- Persist drafts with nullable business attributes. Identity, status, timestamps, version, and the three structural secondary rows remain required; completeness is enforced when a later workflow moves a frame out of draft.
- Store frame history as one immutable `frame_change` event with a JSON array of field-level before/after values. Query history by frame and time rather than by individual changed field.
- Expose datastore-neutral `FrameStore` write operations that save a frame, or an atomic connected set of linked frames, and append every resulting history event in the same transaction.
- Store coordinates in a nullable `POINT`. Do not create a spatial index until coordinates become required, because MariaDB spatial indexes require a non-null column.
- Map the legacy `station` or `airport` value into one nullable `site_name`, preferring `station` when both are present. Keep the address separate.
- Seed the nine format-to-size-group definitions found in the supplied CSV through Flyway.
- Record import jobs with `PENDING`, `RUNNING`, `SUCCEEDED`, `COMPLETED_WITH_ERRORS`, or `FAILED` lifecycle state, timestamps, the submission actor, outcome counts, a summary, and a capped JSON issue list. Do not store uploaded CSV rows in MariaDB; retain an upload only as a temporary file while its job can run.

### 2026-11-28 — Search architecture

**Status:** Accepted

Use OpenSearch as the default, required implementation of frame search. Do not build a SQL-search fallback. The additional read-model and synchronization complexity is intentional: this is an interview exercise intended to demonstrate engineering ability rather than the smallest viable production architecture.

MariaDB remains the source of truth. OpenSearch is a disposable search projection: application data is never authoritative there, and the index must be rebuildable from MariaDB.

Consequences:

- The completed default stack requires OpenSearch for frame search.
- Search results may have different consistency characteristics from direct MariaDB reads; those guarantees must be made explicit in the synchronization design.
- OpenSearch mappings and index lifecycle changes must be versioned and testable.
- Search indexing failures must never silently change the authoritative MariaDB state.

### 2026-11-28 — Search synchronization design gate

**Status:** Accepted

Design the MariaDB-to-OpenSearch synchronization before implementing frame search. Do not choose or build a synchronization mechanism until the design covers:

- consistency and when changes become searchable;
- ordering, retries, duplicate delivery, and idempotency;
- create, edit, bulk-import, and any future delete behavior;
- failure visibility and recovery;
- index mapping evolution, reindexing, and full rebuilds from MariaDB;
- automated testing of successful, delayed, duplicated, and failed synchronization.

The [Frame search with OpenSearch](#2026-11-29--frame-search-with-opensearch) decision below selects the synchronization mechanism and covers this gate.

### 2026-11-29 — API conventions

**Status:** Accepted

Expose a JSON HTTP API under `/api`. Keep HTTP request and response records separate from the domain and persistence records so transport concerns do not cross the application seam.

Frame routes:

- `POST /api/frames` creates a frame with explicit `DRAFT` status, allocates its immutable business ID through `FrameIdAllocator`, and returns `201 Created` with a `Location` header and the created frame.
- `GET /api/frames/{frameId}` reads the authoritative frame from MariaDB and returns `200 OK` or `404 Not Found`.
- `PUT /api/frames/{frameId}` replaces the complete editable state of a frame and returns the updated frame. Edits preserve the current status until the lifecycle workflow is defined.
- `GET /api/frames` searches the OpenSearch projection and returns cursor-paginated summaries. An empty result is `200 OK` with an empty item list. Search is eventually consistent and never falls back to SQL; unavailable search returns `503 Service Unavailable`.
- `GET /api/frames/{frameId}/history` returns `{items, nextCursor}` in descending change time and event ID order. It accepts an optional `source` of `UI` or `CSV_IMPORT`, an opaque cursor scoped to the frame and filter, and a `limit` from 1 through 100 (default 50). Each item includes the event ID, frame ID and version, type, source, actor, timestamp, optional Import Job ID, and field diffs. An existing frame with no matching changes has an empty page. An unknown frame returns `404`. Unknown or repeated query parameters, invalid values, and mismatched cursors return `400 INVALID_PARAMETER`.

`GET /api/meta/options` supplies form options. Return the current domain enum values as `statuses`, `displayTypes`, `environments`, `sizeClasses`, and `pricingGrades`. The frame write rules still govern status changes. Return all Format Definitions as `formats` with `formatCode` and `sizeGroupCode`.

Return distinct nonblank `regions` and `towns` observed in stored frame locations. Each town entry contains the town and its region, with a null region when the stored region is missing or blank. Preserve the spelling and spacing of nonblank values. These entries provide suggestions for editable fields and may be empty before frames are added.

The create and replace requests have separate transport records even when their initial fields match. They contain the editable frame state grouped into location, format, commercial, and external-reference records. On create, omitted groups and collections default to empty. On replacement, every top-level group and collection is required. Omitted or null nullable fields clear their values, and an empty collection clears its entries. Accept only the declared JSON properties and types.

The server owns `frameId`, `createdAt`, `updatedAt`, the optimistic version, derived `sizeGroupCode`, and all frame-change metadata. Linked frame IDs are read-only in this interface. These values are omitted from write bodies. Frame responses include the full frame, its derived values, UTC timestamps, and its numeric version. Enum values use their existing uppercase domain names. Preserve submitted strings, including leading zeroes. Whitespace-only values are invalid wherever a supplied value must be nonblank.

Validation rules:

- Draft frames may retain nullable business attributes as established by the persistence decision. Completeness rules for transitions out of draft require a separate accepted decision.
- `statusReason` is required, nonblank, and at most 500 characters when status is `PENDING`, `MAINTENANCE`, or `BLOCKED`. It is optional for `LIVE` and `DRAFT`.
- Coordinates must be supplied as a pair when present. Latitude is from `-90` through `90`; longitude is from `-180` through `180`.
- `illuminationTypeId` is `1`, `2`, or `3`. Slot and pixel counts and school distance are non-negative. Text and decimal lengths, precision, and scale must not exceed the accepted persistence model.
- A supplied `formatCode` must match the stored code of a Format Definition exactly. `sizeGroupCode` is derived and read-only.
- Reject trailing spaces in `countryCode` because MariaDB strips them from the fixed-width column on read.
- External-reference values are nonblank and case-sensitive. Permit one value per frame, system, and type, using only `PRICING` with `PRICE_ENTITY`, or `BROADSIGN` with `DISPLAY_UNIT`, `FRAME`, or `DOMAIN`. Values remain non-unique across frames.

Use `ETag` and `If-Match` for optimistic locking. Create and fetch responses include a strong `ETag` derived from the frame business ID and version, such as `"frame-3000000001-v3"`. `PUT` requires a matching strong tag in `If-Match`. A missing precondition returns `428 Precondition Required`, a malformed precondition or wildcard returns `400 Bad Request`, and a nonmatching precondition returns `412 Precondition Failed`. After a successful `PUT`, fetch the frame to obtain its current `ETag`. The response to `PUT` omits validators because the stored representation includes server-managed fields absent from the request, as specified by [RFC 9110 §9.3.4](https://www.rfc-editor.org/rfc/rfc9110.html#section-9.3.4). The numeric response version is informational. A valid replacement with a matching precondition and identical editable state preserves the version, timestamps, and history.

Resolve attribution from `X-User` on frame creation, frame editing, and CSV submission. Use `anonymous` when the header is omitted. Preserve a single nonblank value of at most 100 characters as supplied. Blank, repeated, or overlong values return `400 Bad Request` with code `INVALID_ACTOR`. The server owns actor and other history metadata. An asynchronous Import Job captures the actor at submission and carries it into its changes. `X-User` provides audit attribution in the take-home stack. Production attribution must come from an authenticated principal or a trusted gateway that strips and overwrites the header.

Return errors as RFC 9457 `ProblemDetail` with `Content-Type: application/problem+json`. Every problem contains `type`, `title`, `status`, `detail`, `instance`, a stable application `code`, and the request ID as `traceId`. Validation problems also contain an `errors` array of `field`, `code`, and `message`. Never expose stack traces, exception class names, full request bodies, or CSV rows.

Error status conventions:

- `400 Bad Request` for malformed JSON, invalid scalar or enum representations, unknown properties, invalid path or query parameters, and invalid attribution headers.
- `404 Not Found` when a requested frame does not exist.
- `412 Precondition Failed` for a stale frame `ETag`.
- `422 Unprocessable Content` for a syntactically valid request that violates field, cross-field, format-definition, external-reference, or relationship rules.
- `428 Precondition Required` when an edit omits `If-Match`.
- `500 Internal Server Error` with code `INTERNAL_ERROR` and a correlation `traceId` for unexpected application failures.
- `503 Service Unavailable` when required search infrastructure is unavailable.

Search accepts bounded free text, repeatable enum and exact-value filters, school-distance bounds, a whitelisted sort, an opaque cursor, and a result limit from 1 through 100. Free text covers frame ID, description, site name, address, town, postcode, and external-reference values. Results use relevance then frame ID when a query is present, otherwise updated time descending then frame ID. Search responses contain item summaries, total count, limit, nullable next cursor, and facet counts needed by the inventory filters. Direct frame reads remain the read-after-write path while the OpenSearch projection catches up.

### 2026-11-29 — Frame write locking and link history

**Status:** Accepted

Check the caller's version under a MariaDB row lock before reconciling External References or writing any part of the aggregate. Hibernate can insert a new reference before updating the versioned frame row. The early lock lets a competing editor see the committed version and receive `412 Precondition Failed`.

Adding or removing a symmetric frame link changes both frames. Lock affected existing rows in ascending business ID order and apply the link delta in the same transaction as their versions and Frame Changes. Each affected existing frame advances once per write, even when several links change. A new frame starts at version 0 and records its initial links in its creation event. An existing peer receives an update event with the same source, actor, change time and Import Job association. Both frames' tags follow their versions, and the HTTP edit request continues to preserve links.

### 2026-11-29 — CSV import

**Status:** Accepted

`POST /api/imports` accepts one UTF-8 CSV file in the `file` field and follows the attribution rules established by the API conventions. Reject multiple file parts with `400 IMPORT_FILE_COUNT_INVALID` before creating an Import Job, including file parts sent under other field names. Reject a file larger than 10 MiB with `413 Content Too Large`. Before creating a job, reject CSV syntax and UTF-8 decoding errors anywhere in the file with `422 CSV_INVALID`. Return `422 CSV_HEADER_INVALID` for a missing required mapped header or an unknown, duplicate, or blank header. Header order is irrelevant. Header errors may name supported columns and identify unknown columns by their one-based position. Error responses use fixed messages and omit uploaded cell values and parser exception messages.

Count data records during submission without keeping them in memory. Include blank and invalid records in the 10,000-record limit and exclude the header. Return `422 TOO_MANY_ROWS` before creating an Import Job if the file exceeds the limit. Check the same limit when the worker reads the staged file, before applying any rows.

The required mapped headers are `frame_id`, `type_classic_digital`, `format`, `environment`, `created_date`, `modified_date`, `postcode`, `site_no`, `inventory_site_no`, `address`, `region`, `country_code`, `town`, `illumination_type_id`, `number_of_slots`, `status`, `status_reason`, `longitude`, `latitude`, `distance_to_closest_school`, `panel_number`, `station`, `size_code`, `impact_weight`, `production_rate_card`, `airport`, `price_entity_id`, `broadsign_display_unit_id`, `broadsign_frame_id`, `broadsign_domain_id`, `linked_frame_ids`, `aspect_ratio_code`, `pixel_height`, `pixel_width`, `t_size`, `premium`, and `pricing_grade`. Accept but do not require or persist the known legacy headers `location`, `postcode_area`, `postcode_district`, `postcode_sector`, `postcode_unit`, `size_group_code`, `location_id`, and `production_rate_card_legacy`.

After header validation, copy the upload to a service-owned temporary file with a generated name, persist the Import Job and submission actor, and return `202 Accepted` with `Location: /api/imports/{jobId}` and the pending job representation. One in-process worker runs jobs serially. Once the worker has taken responsibility for the file, delete it after the database confirms a terminal job status.

If saving `FAILED` after the worker has stopped processing the file fails, retry that status write for the same job ID on a separate scheduler. Start the backoff at 250 ms and double it up to five seconds. Apply the transition only while the job is `PENDING` or `RUNNING`. Stop retrying once the job leaves those states or the application shuts down. At application startup, mark jobs left `PENDING` or `RUNNING` by an earlier process as `FAILED`, then remove files left in the service-owned import temporary directory.

Match rows only by the immutable `frame_id`. A row with a new ID at or above `3000000000` is invalid because that range is reserved for application allocation; an existing frame in that range may still be updated by an import. Detect duplicate IDs across the complete file before writing and mark every occurrence invalid, including identical duplicates. Read the `frame_id` position in a row with the wrong column count on a best-effort basis. A shifted row can cause a valid row to be reported as a duplicate. Rejecting both rows avoids writing an ambiguous ID.

The CSV is authoritative for every mapped business field, including `status` and `status_reason`. Apply the same field and cross-field validation used by the frame API, including the status-reason rule. Both coordinate scalars blank produce null coordinates, exactly one blank is invalid, and a supplied pair must be in range. The ignored `location` column is neither a fallback nor an integrity check.

For a valid new row, preserve its ID and use its source dates as the initial timestamps. For a valid changed row, preserve `created_at` and set `updated_at` to the commit time. A valid row whose mapped business state is already equal is unchanged: do not write it or alter its version, timestamps, or history. An invalid row makes no change. Import processing is partially successful: independent valid import units commit even when other rows are invalid. An unexpected job failure does not roll back units already committed.

Compare the same normalised editable state for UI replacements and imports. Compare decimals by numeric value and references by membership. Include status and links in the comparison and exclude server metadata and derived size group. Use the audit field list to describe changes after that comparison.

Load the Format Definition catalogue once per Import Job. Reuse its exact format codes for row validation and for resolving format references in every import unit, including retries.

Treat `linked_frame_ids` as a comma-separated desired link set. Remove the row's own ID, because the legacy extract includes self-references. Every remaining peer must already exist or be a valid unique row in the same upload. When both endpoints occur in the upload, their non-self link declarations must agree; conflicting endpoints are invalid. Because `frame_link` has foreign keys to both endpoints and a new frame's creation event includes its initial links, do not transact linked new rows independently. After validation, connect each imported frame to its current and desired peers, including peers omitted from the CSV. Commit each connected component through `FrameStore` as one import unit. Lock existing members in ascending frame ID order. Each changed frame receives at most one version advance and one Frame Change for that unit.

Reject any row whose desired links would add or remove a link on a frame identified by a rejected row in the same upload. Apply this rule until no more rows are rejected. Existing links may be kept. A rejected row without a readable `frame_id` supplies no frame ID to protect.

Every created or updated frame and all affected link peers are saved through `FrameStore` in the same transaction as their immutable Frame Changes. Import changes use source `CSV_IMPORT`, the actor captured at submission, the Import Job ID, and the application's write timestamp as `changed_at`. Created frames record their initial values and updated frames record field-level before and after values. Unchanged and invalid rows have no history. Routing all mutations through this boundary preserves the seam needed by the later search-synchronization design, but does not select or implement that mechanism.

A completed report contains job status and timestamps; total, created, updated, unchanged, invalid, and warning counts; a summary; at most 100 safe structured issues; and an `issuesTruncated` flag. Each issue contains its CSV row number, parsed frame ID when available, severity, stable code, optional field, and message, but never the full row. Use `SUCCEEDED` when processing completes without invalid rows, `COMPLETED_WITH_ERRORS` when processing completes with invalid rows, and `FAILED` for an interrupted or unexpected job-level failure. Warnings alone do not prevent `SUCCEEDED`.

Represent this with a new Flyway migration rather than editing the original schema migration. The migration widens `import_job.status` and replaces its check constraint to allow `COMPLETED_WITH_ERRORS`; adds the captured `actor`; replaces the coarse succeeded/failed counters with unsigned `created_rows`, `updated_rows`, `unchanged_rows`, `invalid_rows`, and `warning_count` columns while retaining `total_rows`; and adds the capped `issues` JSON value plus a non-null `issues_truncated` flag. Retain the existing job timestamps, summary, and optimistic version. The import endpoint does not yet exist, so the superseded counters contain no feature data that needs semantic conversion.

### 2026-11-29 — History design

**Status:** Accepted

Keep the application-written `frame_change` table. Append one immutable Frame Change per changed frame version through `FrameStore`, in the same MariaDB transaction as the frame mutation. Each event stores the actor, change timestamp, source, optional Import Job ID, and a JSON array of business-field diffs. This matches the prototype timeline, which groups `field`, `from`, and `to` values under one actor and timestamp. Creation events record initial values, and a symmetric link change produces an event for each affected frame.

Use a shared `ChangeDetector` with an explicit ordered list of business fields for UI and CSV writes. The store appends link diffs after those fields. Preserve the stored `field`, `before`, and `after` properties. The history API returns `field`, `label`, `from`, and `to`, resolving labels from the field list when history is read. Unknown historical fields use their stored key as the label.

The CSV worker passes the submitter captured at upload, the `CSV_IMPORT` source, and the Import Job ID when writing each import unit. The store samples one history timestamp after acquiring the frame locks and shares it across every event in the write. An import unit and its history commit or roll back together, and unchanged or invalid rows produce no events.

The Java diff logic can be tested independently, and existing MariaDB integration tests cover rollback, import attribution, and repeat imports. A reviewer can trace a Frame Change from the application write through the transaction to the timeline. The cost is maintaining the list of audited fields and routing every frame mutation through `FrameStore`.

**Rejected alternatives**

- **Hibernate Envers.** Transactional entity revisions would still need to be compared and assembled into timeline entries, including changes to references and links. Import attribution would require custom revision metadata and explicit context from the worker. Revisit if querying complete frame snapshots at past revisions becomes a primary requirement.
- **MariaDB triggers.** Triggers can capture row changes in the same transaction, including direct SQL writes. Grouping changes across tables into one Frame Change and passing the import actor and job ID safely through pooled database sessions would add complexity. Revisit if other systems routinely write directly to the frame tables and those writes must be audited.

### 2026-11-29 — Frame search with OpenSearch

**Status:** Accepted

Serve `GET /api/frames` from OpenSearch. Keep MariaDB authoritative for frame details, writes, history, and import outcomes. Use a transactional outbox and one background indexer in the backend process. This keeps OpenSearch off the write path and gives the indexer durable work to retry after an outage or restart without adding a service to Compose.

**Search contract and mapping**

- Accept bounded `q`, repeatable `environment`, `region`, `status`, and `type` filters, and school-distance bounds. `type` selects `DisplayType`. Values within one filter are ORed. Different filters are ANDed.
- Index one document per frame under its immutable business frame ID. Version the explicit mapping and analyzers in the repository. Use keywords for exact filters, frame ID lookup, and External Reference values. Use analyzed text for site name, address, town, and description, a date for `updatedAt`, and numeric fields for frame ID sorting and school distance. Preserve stored values for display and derive a compact, case-normalized postcode for matching.
- Search frame ID, site name, address, town, postcode, description, and External Reference values. The stored site name represents the imported station or airport under the existing station-first rule. Rank exact identifiers and phrases ahead of fuzzy matches. Bound the query length, token count, and fuzzy expansions. Allow a lower-ranked single-edit match for a numeric frame ID or full postcode when there is no exact identifier match.
- Sort by relevance when `q` is supplied and by newest update otherwise. Allow explicit sorting by update time or numeric frame ID in either direction and use ascending frame ID to break ties. Use an OpenSearch Point in Time and `search_after` for pagination. Bind the opaque cursor to the query, filters, and sort. Return `400 Bad Request` for expired or mismatched cursors so the client can start a fresh search.
- Return `items`, exact `total`, `limit` from 1 through 100 (default 50), nullable `nextCursor`, and `facets` from the same index snapshot. For each facet, count across all pages using the query and every filter except its own selections. Include known enum values and selected regions even when their counts are zero. Return `200 OK` with an empty list when there are no hits.
- Accept inclusive `minSchoolDistance` and `maxSchoolDistance` in metres. Explicit sort values use `updatedAt:asc`, `updatedAt:desc`, `frameId:asc`, or `frameId:desc`. A search cursor expires two minutes after its snapshot opens.

**Outbox delivery and availability**

- In `FrameStore.save` and `FrameStore.importGroup`, enqueue the business frame ID and version in a Flyway-managed outbox in the same transaction as each changed frame and its immutable Frame Change. Include affected link peers. Unchanged, invalid, and rolled-back writes create no outbox work.
- Poll pending rows in bounded batches using an execution loop independent of the CSV import worker. Read each frame and its version from the same committed snapshot, build a complete document, and bulk-index outside the MariaDB transaction. Set the strict OpenSearch external version to the version actually read plus one so frame version `0` starts at external version `1`. Acknowledge each successful bulk item or confirmed external-version conflict individually. Retries and out-of-order delivery therefore converge to the latest state. A future hard delete must advance the version and leave a durable tombstone excluded from hits and facets.
- Retry transient failures with bounded backoff. For a permanent failure, correct its cause and rebuild the index from MariaDB. The rebuild re-indexes current frame versions, including frames with permanently failed outbox entries. Retain those entries and their last errors for inspection after the rebuild. Track backlog, oldest pending work, and permanent failures. Use oldest pending age as the freshness proxy. It measures time waiting in the outbox. Time from commit to search visibility after refresh is unmeasured in this exercise. Direct frame reads provide read-after-write access, and an Import Job can finish before its changes become searchable.
- Apply a single two-second deadline to a search, including snapshot creation and any additional OpenSearch queries. Return `503 Service Unavailable` as a `ProblemDetail` titled `Search is temporarily unavailable` with code `SEARCH_UNAVAILABLE` on timeout, an unavailable index, or an incomplete result. Count each unavailable request once. An available index can serve results while the outbox catches up. Create, edit, import, detail, and history continue against MariaDB. OpenSearch is the sole search implementation.

**Startup rebuild and drift repair**

- Keep the backend startup dependency on MariaDB and remove the Compose startup dependency on OpenSearch. On every backend startup, schedule a rebuild in the background and retry when OpenSearch is unavailable. Use the same rebuild procedure to repair drift or adopt a new mapping.
- Create a fresh physical index and register it with the worker before reading MariaDB in bounded frame-ID batches through `FrameStore.findBatchAfter`. Keep serving a usable active index through a stable alias. During backfill, deliver outbox updates to the candidate and any active index. Acknowledge after each target has accepted the update or already holds the same or a newer version. This covers writes the scan can miss, including imports with IDs behind its cursor. External versions keep backfill from overwriting newer updates.
- After backfill and catch-up, finish the in-flight batch, refresh the candidate, and verify frame IDs, versions, and representative document contents. Atomically move the alias to the verified index or install it if this is the first build. Writes committed during cutover remain in the outbox for the worker to deliver to the new index. Persist rebuild state and use the alias to resolve the active index after a restart or an ambiguous swap response. If the candidate fails, keep the active index in service and retry the rebuild. Retain the previous index until its outstanding search cursors expire.

**Rejected alternatives**

- **OpenSearch writes in the request.** Couples write latency and availability to OpenSearch. Indexing before commit can expose rolled-back state. Indexing after commit can leave a saved frame unindexed if the second write fails.
- **`@TransactionalEventListener(AFTER_COMMIT)`.** Publishes only after a successful commit, but an in-memory event can be lost before it reaches OpenSearch. Async execution leaves that failure window open.
- **Change data capture.** Captures writes outside the application, but requires a binlog connector, offset and retention management, and reconstruction across the frame tables. Revisit if other systems write directly to the inventory or several consumers need the stream.

**Verification**

Exercise the design against real MariaDB and OpenSearch. Cover exact and mistyped queries, postcode normalization, nullable drafts, filter counts, stable cursor paging through concurrent edits, and expiry. Verify atomic rollback, no-op writes, link peers, partial bulk failures, duplicate and out-of-order deliveries, and recovery from the persisted state left by a crash after indexing but before acknowledgement. Start the backend with OpenSearch down and verify that search returns `503` while edits and imports commit. Restore OpenSearch and verify automatic catch-up. Rebuild with concurrent writes and repair a corrupted document. Start a fresh worker from the persisted states immediately before the alias moves and immediately after it moves but before the previous generation is retired.

### 2026-11-29 — Frontend approach and scope

**Status:** Accepted

Use Direction A from the [design system](../design-system/README.md). A filter sidebar and a wide inventory table support scanning and comparing frames. Give frame detail, editing, and the history timeline dedicated space. Direction B keeps the list visible while an operator inspects successive frames, but narrows the editor and makes frame switching during an unsaved edit more complex.

**User workflows and scope**

- Deliver frame search, add, edit, user-driven CSV upload, and frame history. Keep search text and filters in the URL so returning from a frame restores the search and operators can bookmark or share it. Give CSV upload a visible entry point and show the job outcome, row counts, and reported issues, including partial success.
- Share one sectioned form between add and edit, with Identity, Site and position, Location, Format, Commercials, and Status sections. Use **Create draft** and **Save changes** as the respective actions. Display status as read-only and require a reason for Pending, Maintenance, and Blocked. Drafts can be incomplete, and routine edits can jump directly to the relevant section. The prototype's five-step wizard adds navigation and a review step without a corresponding lifecycle transition.
- Defer the map view, master data screens, external-ID editing, and saved-search management. Keep location details and read-only external references on frame detail, and keep external-reference values searchable. Use `/api/meta/options` for format choices and region and town suggestions. Carry existing external references in the full edit payload because an empty list clears them.

**Server state, form state, and validation**

- Use TanStack Query with typed `fetch` functions in `src/api/`. It provides shared caching and targeted invalidation for search, detail, options, and history, and manages import polling until the job reaches a terminal state. With plain `fetch` and component state, each workflow would manage those refresh and polling behaviours itself.
- Preserve 64-bit integer values on JSON reads and writes. Use `number` for safe integers and `bigint` for larger values in the frontend. Both use numeric JSON tokens on the wire. Use decimal strings for route IDs.
- After a save, show authoritative frame detail while the search projection catches up. Use the detail response's `ETag` for `If-Match` and fetch the frame again after a successful edit to obtain its current `ETag`. On `412 Precondition Failed`, preserve unsaved values so the operator can review the current frame before retrying.
- When a refetch returns a newer version and its `ETag`, adopt both if the edit form has no unsaved changes. If changes remain, keep the draft and show the conflict banner. An edit reverted to the original values counts as clean.
- Use controlled inputs for the shared form's fixed field set. A form library would become useful if dynamic fields or tracking touched and changed fields became substantial. Give immediate feedback for simple input errors such as an incomplete coordinate pair. The backend owns field and business validation. Display `ProblemDetail` field errors next to the corresponding inputs and show other failures at form level.

**Recent imports**

Keep the ten most recent accepted CSV submissions from this browser in local storage. Store the job ID, filename, and submission time. Use the job-by-ID API for the current report, including for links from frame history. This keeps the recent list available after a reload using the existing import API.

**Audit attribution**

Offer an editable **Acting as** name in the top bar for audit attribution. Trim the name and validate that it is nonblank, fits the 100-character limit, and can be sent as a browser request header. Store the saved name in local storage and default to **Guest** when there is no valid saved name. Send the active name, including Guest, as `X-User` on create, edit, and CSV upload. Each Import Job retains the actor active at submission.

### 2026-11-29 — Runtime and containers

**Status:** Accepted

Use `docker compose up --build` as the reviewer entry point. Build the frontend with Node and serve the static output from nginx. Fall back to the React entry point for browser routes, and proxy `/api` on the same origin with the path, query string, and incoming `X-Request-ID` intact. Allow an 11 MiB API request body so Spring can enforce the 10 MiB CSV file limit with room for multipart overhead. When nginx generates a `502` because it cannot reach the backend, return an API Problem Detail with code `BACKEND_UNAVAILABLE` and the echoed or generated request ID. Keep Vite and its API proxy for local development. A separate browser origin would add CORS configuration for editing and import headers.

Build Spring Boot with a Java 21 JDK and run the JAR on a Temurin 21 JRE as a dedicated non-root user with an owned CSV staging directory. Start with a 384 MiB maximum heap. Leave container memory limits unset for the reviewer stack and measure the build, full import, and index rebuild before considering limits.

Publish UI port 3000 and API port 8080 on loopback. The optional debug overlay publishes MariaDB port 3306 and OpenSearch port 9200 on loopback for host-side tools. Use project-scoped container and volume names so a separate Compose project can test the stack with fresh data.

Start MariaDB and single-node OpenSearch independently. Spring waits for MariaDB to initialize, and nginx waits for Spring's database-backed readiness check. Give each service a startup grace period and keep search readiness separate from backend readiness. Accept yellow or green for OpenSearch cluster health. Disable index memory mapping and memory locking in the reviewer stack to avoid host tuning for this data set.

### 2026-11-29 — Testing and observability

**Status:** Accepted

Use the smallest test layer that can prove each behaviour. Give real datastore coverage to atomic frame and history changes, idempotent CSV imports, and search recovery. Use structured container logs, Spring Boot Actuator, and Micrometer for the exercise.

**Test layers**

- **Backend unit.** Prove domain rules and transformations with small fixtures. Cover status reasons, coordinate pairs and bounds, London-local timestamp conversion, preservation of leading zeroes, duplicate frame IDs, link planning, and no-op detection.
- **Web slice.** Prove the HTTP contract with Spring MVC and stubbed application services. Cover strict JSON and multipart binding, create and upload response headers, edit preconditions, and safe `ProblemDetail` responses with stable codes and request correlation.
- **Testcontainers integration.** Use real MariaDB for Flyway, persistence mappings, one-winner concurrent edits, and atomic frame, history, and outbox writes. Import the supplied CSV and verify that repeat imports leave frames, versions, and history unchanged. Cover partial success and interrupted jobs. Use real OpenSearch for ranking, facets, stable cursors, retry and replay, and catch-up after an outage. Verify that search returns `503` during the outage and that edits and imports still commit.
- **Frontend.** Use Vitest and Testing Library with controlled HTTP responses. Cover loading, empty, and error states, URL-backed search and cursor recovery, preservation of unsaved input on `412`, import polling and terminal reports, and navigation from a history event to its Import Job report.
- **Compose smoke.** On fresh volumes, upload the supplied CSV through nginx, verify the import result and frame detail, poll for search visibility, and check that an edit appears in history. Keep a short browser pass for upload, navigation, and direct-route reload. Use bounded polling for asynchronous operations.

Run the backend tests and the frontend lint, build, and tests for changes in those areas. Run the Compose smoke before submission and after changes to packaging, proxying, or startup. On pushes and pull requests to `main`, GitHub Actions runs the app checks and the Compose smoke in two separate `ubuntu-latest` jobs. The Compose job prints the container logs on failure.

**Logs and request correlation**

- Use Spring Boot's ECS JSON console logging. Emit one INFO summary when the import worker records a terminal outcome, with job ID, status, processing duration, and aggregate counts. Emit one INFO event for each committed Frame Change with business frame ID, version, and changed field names.
- Exclude personal data, `X-User` values, credentials, request and response bodies, CSV rows, filenames, field values, raw search terms, query strings, and exception messages that can echo input. nginx access entries contain the method, path, status, and duration. Use frame history for actors and field diffs, and Import Job reports for row issues.
- Accept an `X-Request-ID` of 1–128 ASCII letters, digits, or the characters `.`, `_`, `:`, and `-`. Generate a UUID when the header is missing or invalid. Echo the ID in the response header and use the same value for `ProblemDetail.traceId` and request MDC. Carry the submission request ID and Import Job ID in the worker MDC for the duration of the job.

**Metrics**

- **Imports.** Count created, updated, unchanged, and invalid rows from each persisted terminal report. Record elapsed processing time for each job the worker runs.
- **Search.** Time search service calls, including unavailable searches. Keep the existing unavailable counter, outbox depth, oldest pending age, and permanent failure gauges. Oldest pending age is the freshness proxy. Commit-to-search visibility after refresh is a known measurement limit.
- Use bounded labels such as route, status, and outcome. Keep request IDs, job IDs, and frame IDs in logs.

**Health**

- `/api/health` reports HTTP reachability with service name, status, and timestamp. `/actuator/health/liveness` reports process liveness independently of dependencies.
- `/actuator/health/readiness` returns `200` when the application and MariaDB are ready and `503` otherwise. The database probe waits at most three seconds, inside Compose's four-second HTTP budget. Overlapping probes share one check on the existing pool. Application requests retain their configured Hikari timeouts.
- `/actuator/health/search` returns `200` when there is a usable active index, including during a rebuild, and `503` until the first index is ready or during an outage. A search outage leaves database-backed readiness intact. Report projection lag through metrics and keep dependency probes bounded.

## AI review log

### 2026-11-29 — Frame API review follow-up

Reviewed `93636d2...d74ff00`. In MariaDB, two edits with the same tag and a new External Reference of the same kind produced `200` and `500`. Hibernate attempted the child inserts before the versioned frame update, and MariaDB deadlocked one transaction. Ordered frame-row locks now make this regression return `200` and `412` with one committed edit and one update event. The review also led to the decision to version and audit both endpoints of a changed link.

New creation events record initial business values. Editable-state equality determines no-ops independently of the audit field list. Strict JSON parsing is scoped to frame writes, field validation runs before numeric narrowing, and unexpected failures return a traceable problem response. The options service owns suggestion filtering and retains the spelling and spacing of stored values.

Verification included forced database contention, link additions and removals, stale peer tags, rollback on history failure, field validation, and a debug-log check for raw exception messages. The backend suite passed all 91 tests against the existing MariaDB test setup.

### 2026-11-29 — History ordering under contention

Reviewed `079189b`. An import waiting for a row lock could record a later frame version with an earlier history timestamp. The store now samples the history timestamp after acquiring the frame locks. The contention test measures the time while the import is blocked and verifies the imported change follows the preceding edit.

### 2026-11-29 — Import no-op detection

Reviewed `079189b`. An empty audit diff controlled whether an import wrote an update, so omitting a field from the audit list could silently suppress writes. The UI and import paths now share the same normalised editable-state comparison. The detector runs after the write decision to describe the changed fields.

### 2026-11-29 — Import complexity review

aislop flagged the size of `CsvFrameReader` and `JpaFrameStore` and the length of `importGroup`. Commit `c472b27` split CSV header validation, row mapping, and link grouping into package-private helpers. Commit `ae535c7` broke `importGroup` into named private steps. The steps stay in `JpaFrameStore` because imports and UI saves share link loading, version handling, and Frame Change and outbox writes.

Verification checked the public API, CSV issue codes and ordering, and database query and flush order. All 176 backend tests and 44 frontend tests passed using the existing test files. Frontend lint and build also passed.

With `design-system` excluded, aislop scored 87 before and 91 after, with warnings falling from eight to six. The full repository scored 61 before and 63 after, with warnings falling from 27 to 25. The reader file-size and import method-length warnings cleared. `JpaFrameStore` still exceeds the 600-line file limit.
