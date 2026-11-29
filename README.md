# Frame Inventory

From the repository root, start the frame-inventory stack with Docker Compose.

```bash
docker compose up --build
```

Open <http://127.0.0.1:3000> once the services are healthy. The first build downloads the base images and application dependencies. The direct API is available at <http://127.0.0.1:8080/api/health>.

## Modules

| Module    | Stack                               | Path            |
|-----------|-------------------------------------|-----------------|
| backend   | Java 21, Spring Boot 3.5, Gradle    | `src/backend/`  |
| frontend  | React 19, Vite, TypeScript          | `src/frontend/` |

## Services

`docker compose up` starts the application and its selected dependencies:

| Service               | Host port | Container port | Notes                                                  |
|-----------------------|-----------|----------------|--------------------------------------------------------|
| frontend              | 3000      | 80             | nginx serves the frontend build and proxies `/api`    |
| backend               | 8080      | 8080           | Frame API and search health                            |
| mariadb               |           | 3306           | Authoritative frame and history data                   |
| opensearch            |           | 9200           | Frame-search read model, security disabled locally     |

Published ports bind to `127.0.0.1`. For direct database and OpenSearch access from the host, run `docker compose -f docker-compose.yml -f compose.debug.yaml up --build` to also publish ports 3306 and 9200.

### Credentials

| Service               | User       | Password       | Database         |
|-----------------------|------------|----------------|------------------|
| mariadb               | `app`      | `app`          | `frames`         |
| opensearch            | n/a (security disabled)                                |

## Observed memory use

Measured on Docker Desktop with a Linux ARM64 VM and 15.6 GiB available to Docker. The uncached build of both application images peaked at **1,144 MiB** of sampled BuildKit memory. The builder's cgroup peak was **2,838 MiB**, including filesystem cache.

Runtime peaks were sampled with `docker stats` at roughly two-second intervals, excluding inactive filesystem cache. The rebuild started with an empty OpenSearch volume and 1,002 frames in MariaDB, including the 1,000 imported frames.

| Service | Full CSV import | Index rebuild |
|---|---:|---:|
| nginx | 15.7 MiB | 15.3 MiB |
| Spring Boot | 474.8 MiB | 436.7 MiB |
| MariaDB | 129.4 MiB | 130.2 MiB |
| OpenSearch | 959.3 MiB | 941.3 MiB |

Compose leaves container memory limits unset. The Spring Boot and OpenSearch maximum heaps are 384 MiB and 512 MiB respectively.

## Smoke test

1. Check service health with `docker compose ps`. Check [backend readiness](http://127.0.0.1:8080/actuator/health/readiness) and [search readiness](http://127.0.0.1:8080/actuator/health/search). Search returns `503` until the first index is ready. Writes, imports, detail, and history use MariaDB throughout.
2. In the UI, open **Import CSV**, select [inventory_frame.csv](data/inventory_frame.csv), and upload it. Expect 1,000 created rows on a fresh database and 1,000 unchanged rows if you immediately upload the same file again.
3. Open **Frames**, search for **Waterloo**, and open a result. View its history and reload that page to check the direct browser route. Create a draft, edit it, and verify the new history entry.

The backend rebuilds the search index in the background on startup. To repair the projection, restart the backend. The new index replaces the active one after verification. Inspect `/actuator/metrics/frame.search.unavailable` for failed search requests.

The stack was verified on fresh ARM64 volumes, including proxy request limits, search recovery, browser reloads, and the debug overlay. The live test used alternate loopback ports to leave existing services running. The checked-in port mappings were verified with `docker compose config`. All base images publish AMD64 variants, but the local Docker VM returned an executable-format error when running AMD64 containers, so AMD64 runtime verification remains open.

## Running modules without Docker

### Backend

Start MariaDB and OpenSearch when running the backend outside Compose:

```bash
docker compose -f docker-compose.yml -f compose.debug.yaml up -d mariadb opensearch
```

The values below match the local Compose service. Supply different environment
variables for another database.

```bash
cd src/backend
SPRING_DATASOURCE_URL=jdbc:mariadb://localhost:3306/frames \
SPRING_DATASOURCE_USERNAME=app \
SPRING_DATASOURCE_PASSWORD=app \
OPENSEARCH_URL=http://localhost:9200 \
./gradlew bootRun
```

### Frontend

Start the backend on `127.0.0.1:8080`. If it runs in Compose, start the backend service without the nginx frontend so Vite can use port 3000.

```bash
cd src/frontend
npm install
npm run dev
```
