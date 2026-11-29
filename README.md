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
| frontend              | 3000      | 3000           | Vite dev server, proxies `/api` to the backend         |
| backend               | 8080      | 8080           | Frame API and search health                            |
| mariadb               | 3306      | 3306           | Authoritative frame and history data                   |
| opensearch            | 9200      | 9200           | Frame-search read model; security disabled locally     |

### Credentials

| Service               | User       | Password       | Database         |
|-----------------------|------------|----------------|------------------|
| mariadb               | `app`      | `app`          | `frames`         |
| opensearch            | n/a (security disabled)                                |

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
docker compose up -d mariadb opensearch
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

```bash
cd src/frontend
npm install
npm run dev
```
