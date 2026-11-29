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
| backend               | 8080      | 8080           | Spring Boot, exposes `GET /api/health`                 |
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

## Running modules without Docker

### Backend

Start MariaDB first when running the backend outside Compose:

```bash
docker compose up -d mariadb
```

The values below match the local Compose service. Supply different environment
variables for another database.

```bash
cd src/backend
SPRING_DATASOURCE_URL=jdbc:mariadb://localhost:3306/frames \
SPRING_DATASOURCE_USERNAME=app \
SPRING_DATASOURCE_PASSWORD=app \
./gradlew bootRun
```

### Frontend

```bash
cd src/frontend
npm install
npm run dev
```
