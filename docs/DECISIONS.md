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

- Store geographic location as a MariaDB `POINT` using longitude as X and latitude as Y. The CSV's latitude-first `POINT` text is reordered during import.
- Map CSV `created_date` and `modified_date` to frame `created_at` and `updated_at`, interpreting the source values as `Europe/London` local time and storing UTC.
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
- Expose one datastore-neutral `FrameStore` write operation that saves a frame and appends its history event in the same transaction.
- Store coordinates in a nullable `POINT`. Do not create a spatial index until coordinates become required, because MariaDB spatial indexes require a non-null column.
- Map the legacy `station` or `airport` value into one nullable `site_name`, preferring `station` when both are present. Keep the address separate.
- Seed the nine format-to-size-group definitions found in the supplied CSV through Flyway.
- Record import jobs with `PENDING`, `RUNNING`, `SUCCEEDED`, or `FAILED` lifecycle state, timestamps, row counts, and a summary. Do not store uploaded CSV rows.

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

The mechanism itself—for example an outbox, change-data capture, or synchronous indexing—remains undecided.

## AI review log

