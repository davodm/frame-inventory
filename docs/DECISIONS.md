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

