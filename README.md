# Frame Inventory

Monorepo scaffold for the frame-inventory take-home exercise. Bring the whole stack up with one command:

```bash
docker compose up --build
```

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

Once the stack is up:

- Open <http://localhost:3000> &mdash; the page calls `/api/health` and prints the JSON response.
- Hit the backend directly: <http://localhost:8080/api/health>.
- Check `/actuator/health/search` for search readiness, then try `/api/frames?q=Waterloo&limit=20`. Search returns `503` until OpenSearch can serve the frame index. Frame writes, imports, detail, and history use MariaDB throughout.

The backend rebuilds the search index in the background on startup. To repair the projection, restart the backend. The new index replaces the active one after verification. Inspect `/actuator/metrics/frame.search.unavailable` for failed search requests.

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
