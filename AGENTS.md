## Project
Frame inventory service for out-of-home (OOH) media. Required features: add a frame, edit a frame, search frames, bulk upload frames from CSV, and view frame history.

## Starting state
- `src/backend` is a bare Spring Boot 3.5, Java 21, Gradle application. It exposes only `GET /api/health`, has web and Actuator dependencies, and has one context-load test. It has no domain or persistence implementation.
- `src/frontend` is a React 19, Vite, TypeScript application. It only calls `/api/health`; the design system and feature UI are not integrated. It has lint and build scripts but no test runner yet.
- `docker-compose.yml` starts the frontend, backend, MongoDB, MariaDB, OpenSearch, and OpenSearch Dashboards. None of the data services is connected to the application. The supplied services are options, not architecture decisions.
- The product design system is under `design-system/`. The legacy data extract is `data/inventory_frame.csv`.
- The completed stack must run with `docker compose up --build`.

## Decisions
- `docs/DECISIONS.md` is the source of truth for product rules, domain modelling, architecture, and infrastructure choices.
- Read the relevant decisions before designing or implementing a feature. If a required rule is absent or ambiguous, ask the user rather than guessing. Record the agreed decision in `docs/DECISIONS.md` before relying on it in code or in this file.

## How to work
- Propose a short plan before writing code for anything bigger than one file. Wait for approval.
- Work in small slices. One concern per change. Don't touch unrelated files.
- Changes under `src/backend/src/main` require tests. Run `./gradlew test` in `src/backend` before saying you're done. Documentation-only or configuration-only changes do not require new tests, but must keep existing tests green.
- Frontend: run `npm run lint && npm run build` in `src/frontend` before saying you're done. Once Vitest is configured, also run `npm test`.
- Never add a dependency without saying why. No Lombok, no MapStruct, no UI component libraries.
- Never commit secrets. Configuration comes from environment variables.

## Backend conventions
- Package by feature under `com.global.ct.frameinventory`; use `common/` only for genuinely shared code.
- Controllers are thin. Business rules live in services. Persistence models never cross the service boundary; use Java records as DTOs.
- Validate input with Bean Validation at the boundary. Errors use RFC 9457 `ProblemDetail` via one `@RestControllerAdvice`.
- Keep domain and service code independent of the chosen persistence technology.
- A frame change and its history entry must be saved as one operation.
- Preserve legacy CSV values until an agreed domain rule says how to interpret them.
- Integration tests exercise the selected datastore rather than an in-memory substitute.

## Frontend conventions
- Authoritative design-system sources are `design-system/README.md`, `design-system/SKILL.md`, `design-system/tokens.css`, `design-system/styles.css`, `design-system/fonts/`, `design-system/shell.jsx`, and `design-system/direction-a.jsx`.
- Ignore `design-system/direction-b.jsx`, `design-system/tweaks-panel.jsx`, `design-system/preview/`, and `design-system/scraps/`.
- When frontend feature work is set up, copy the authoritative design-system assets into `src/frontend/src/design-system/`. Adapt the shell and direction examples into production TypeScript components rather than importing the root JSX files.
- Use existing design-system classes (`btn`, `chip`, `tbl`, `field`, `surface`, `page-head`, `timeline`, `banner`, and others). Use variables from `tokens.css`; do not hard-code colours or font sizes.
- Sentence case everywhere ("New frame", not "New Frame"). No emoji. Adapt inline SVG icons from `shell.jsx` into `components/Icon.tsx`.
- All API calls go through `src/api/` with typed functions. Server state uses TanStack Query.
- Show loading, empty, and error states on every screen.

## Guardrails
- Don't catch `Exception` and swallow it. Don't log personal data or full CSV rows.
- Don't change `data/inventory_frame.csv`.
