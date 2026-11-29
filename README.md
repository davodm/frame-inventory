# Frame Inventory

Give Docker at least 4 GB of memory. From the repository root, run:

```bash
docker compose up --build
```

Open [http://localhost:3000](http://localhost:3000). In **Import CSV**, choose [`data/inventory_frame.csv`](data/inventory_frame.csv) and click **Upload CSV**. Wait for the report. A fresh database reports 1,000 created frames.

Search can return `503` briefly on first start while the backend builds the first search index.

## What's included

- Search the inventory by text and filters, with facet counts and paginated results.
- Create a draft and edit existing frame attributes.
- Upload CSV files through the app and see job progress, row counts, and validation issues. Reimporting the bundled file immediately reports 1,000 unchanged rows.
- View a frame's change history, including the actor, field changes, and links to import reports.

## Architecture

The React and TypeScript frontend is served by nginx, which proxies `/api` to the Java 21 and Spring Boot backend. MariaDB is the source of truth for frames, history, and import jobs. Spring Data JPA handles persistence and Flyway owns the schema.

Each frame change writes the frame, its audit event, and an outbox entry in one MariaDB transaction. A background worker reads the outbox and updates OpenSearch, the search read model. On startup the worker rebuilds a candidate index from MariaDB, catches up on writes, and checks frame IDs and versions before switching the search alias. [Search synchronization and rebuild decisions](docs/DECISIONS.md#2026-11-29--frame-search-with-opensearch)

The UI and API listen on loopback ports 3000 and 8080. The optional [debug overlay](compose.debug.yaml) also binds MariaDB and OpenSearch to loopback on ports 3306 and 9200. [Runtime and container decisions](docs/DECISIONS.md#2026-11-29--runtime-and-containers)

## Main decisions and trade-offs

- **Frame persistence.** One versioned JPA entity maps the frame and its location, format, and commercial tables. The shared version covers edits to any group. Loading the entity brings those groups together, which favors aggregate reads over selective fetching. [Persistence model](docs/DECISIONS.md#2026-11-28--frame-persistence-model) · [JPA mapping](docs/DECISIONS.md#2026-11-29--jpa-mapping-for-the-frame-aggregate)
- **Edits and audit history.** New UI frames start as drafts. Edits use `ETag` and `If-Match` so concurrent writers cannot silently overwrite each other. If someone else saves first, the editor preserves unsaved input and asks the operator to review the current frame. Field diffs are stored with the frame mutation, and the application maintains the list of audited fields. [API conventions](docs/DECISIONS.md#2026-11-29--api-conventions) · [History design](docs/DECISIONS.md#2026-11-29--history-design) · [Edit form decisions](docs/DECISIONS.md#2026-11-29--frontend-approach-and-scope)
- **Imports.** One worker processes jobs serially. Independent valid groups can commit even when other rows are invalid. Linked changes commit together, and unchanged rows leave versions and history intact. A restart marks interrupted jobs failed. The operator can submit the file again. [CSV import decisions](docs/DECISIONS.md#2026-11-29--csv-import)
- **Search availability.** Keeping OpenSearch off the write path lets create, edit, import, detail, and history continue during a search outage. Search is eventually consistent. Read frame detail to see a committed change while the index catches up. [Search architecture](docs/DECISIONS.md#2026-11-28--search-architecture) · [Outbox and availability decisions](docs/DECISIONS.md#2026-11-29--frame-search-with-opensearch)

## Tests and smoke check

GitHub Actions runs the backend and frontend checks and a separate Compose smoke job on pushes and pull requests to `main`. The Compose job prints the container logs on failure. [CI workflow](.github/workflows/ci.yml)

From the repository root, run the backend suite with Java 21 and Docker running. The tests start MariaDB and OpenSearch through Testcontainers.

```bash
(cd src/backend && ./gradlew test)
```

Run the frontend checks with Node.js 22 or a newer supported version.

```bash
(cd src/frontend && npm ci && npm test && npm run lint && npm run build)
```

With Compose running, run the smoke script from a second terminal. It requires Bash, `curl`, and `jq`. It uploads the supplied CSV through nginx, checks the import report and search visibility, then creates and edits a draft and checks its history. Use a fresh stack for the initial-import check. The script writes data to the target stack.

```bash
bash scripts/smoke.sh
```

Set `SMOKE_FRONTEND_URL` and `SMOKE_BACKEND_URL` if you use different host ports. For a browser check, search for **Waterloo** after importing, open a result's history, and reload that page directly. [Test coverage](docs/TEST-COVERAGE.md)

Use `docker compose ps` to check container status. The backend exposes separate checks for MariaDB readiness and search availability. [Backend readiness](http://localhost:8080/actuator/health/readiness) · [Search readiness](http://localhost:8080/actuator/health/search)

<details>
<summary>Local development and measured Docker memory</summary>

With the Compose frontend stopped, run the Vite dev server with `npm ci` and `npm run dev` in `src/frontend`. Vite proxies to the backend on loopback port 8080.

To run Spring Boot outside Compose, start MariaDB and OpenSearch with the debug overlay. These are the default local connection settings.

```bash
docker compose -f docker-compose.yml -f compose.debug.yaml up -d mariadb opensearch
cd src/backend
SPRING_DATASOURCE_URL=jdbc:mariadb://localhost:3306/frames \
SPRING_DATASOURCE_USERNAME=app \
SPRING_DATASOURCE_PASSWORD=app \
OPENSEARCH_URL=http://localhost:9200 \
./gradlew bootRun
```

On Docker Desktop's ARM64 VM, an uncached build peaked at 1,144 MiB of sampled BuildKit memory and 2,838 MiB in the builder's cgroup including filesystem cache. Runtime peaks below were sampled about every two seconds, excluding inactive filesystem cache. The rebuild used 1,002 frames and an empty OpenSearch volume.

| Service | Full CSV import | Index rebuild |
| --- | ---: | ---: |
| nginx | 15.7 MiB | 15.3 MiB |
| Spring Boot | 474.8 MiB | 436.7 MiB |
| MariaDB | 129.4 MiB | 130.2 MiB |
| OpenSearch | 959.3 MiB | 941.3 MiB |

Compose leaves container limits unset. The Spring Boot and OpenSearch maximum heaps are 384 MiB and 512 MiB. The ARM64 stack was checked with fresh volumes, including browser reloads, the debug overlay, proxy request limits, and search recovery.

</details>

## How I worked with AI

I started by reading the brief and the starter repo and getting the basics clear: what a frame is, what the four features need, and what the provided infrastructure was for. Then I opened `data/inventory_frame.csv` myself to get a feel for the data before involving the agent. I set up Codex with a clean profile and made sure Entire was capturing sessions before writing any code. Almost every change in this repo went through Codex, and you can see every session in the checkpoints. I also used a separate chat assistant outside the repo to plan steps and sanity-check Codex's proposals.

My first Codex sessions were read-only. I asked it to explain the repo, then to review my AGENTS.md. I took three of its five suggestions, deferred the ID rules until I'd designed the data model, and turned down a separate contract document in favour of `docs/DECISIONS.md`. For the data, I had Codex write `scripts/profile_csv.py` so the findings came from a script anyone can rerun, not from me eyeballing the file.

From then on I used the same loop for anything that mattered: Codex explores the options with evidence, I check it, I decide, Codex records the decision in `DECISIONS.md`, and only then does it implement, starting with a test. For search, I added an explicit gate so the sync with OpenSearch was designed before any of it was built.

Corrections went both ways:

- Codex's first data model was over-engineered (legacy timestamp columns, legacy_* fields), and I cut it back.
- I wanted `site_no` to be numeric. The profile showed 681 alphanumeric values, so Codex was right and it stayed text.
- In the import design I caught that linked rows reference frames further down the file and would fail the foreign keys if each row had its own transaction. I also caught that copying `modified_date` on updates could move `updatedAt` backwards.
- Code reviews found an import that could appear below the edit it overwrote in history, and a case where the audit field list silently decided whether an update was saved. Both were reproduced against MariaDB and fixed test-first.

I ran several review rounds as the work went on and treated the findings as claims to verify, not instructions. In the final review I checked all ten findings against the code, downgraded one that was overstated, and fixed the rest one commit at a time, each with a failing test first. I also ran aislop as a quality gate (87 -> 91) and split the two largest classes without changing behaviour.

Note: Codex's safety filter blocked a session while it was finishing the upload row limit, probably because of how the memory problem was described. I ran both test suites on the staged change myself and committed it by hand.

The reasoning behind each choice is in `docs/DECISIONS.md`, and its AI review log lists the main corrections.

## Entire checkpoints

Install the Entire CLI and use a full clone of this repository. From the repository root, list available checkpoints and open a published example. [Entire CLI](https://github.com/entireio/cli)

```bash
entire checkpoint list
entire checkpoint explain 0500ebfacf7a89086c80ed29d45c69b47b1ac0ca
```

Pass a checkpoint ID or commit SHA to open a different entry. Commits with captured sessions have an `Entire-Checkpoint` trailer. This repository stores checkpoint data in Git refs under `refs/entire/checkpoints/`. [Entire checkpoint storage](https://github.com/entireio/cli#agent-sessions)

## Known limitations

- Recovery from a permanent search outbox failure requires a full index rebuild. Correct the cause, then run `docker compose restart backend` to rebuild from MariaDB. Failed rows and their last errors stay in the outbox for inspection. [Search recovery decision](docs/DECISIONS.md#2026-11-29--frame-search-with-opensearch)
- ARM64 Compose was verified. AMD64 runtime verification remains open after an executable-format error in the local test environment.

See the [requirements check](docs/REQUIREMENTS-CHECK.md) for evidence, submission status, and the remaining verification steps.
