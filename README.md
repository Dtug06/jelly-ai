# Jelly AI

Jelly AI is a private, conversation-first AI companion. The design and canonical source index are in `docs/specs/jelly_ai_design_v02/`. Implementation, branch, review and release status are recorded in [Implementation Status](docs/IMPLEMENTATION_STATUS.md).

Development starts at [AGENTS.md](AGENTS.md). [Implementation Status](docs/IMPLEMENTATION_STATUS.md) lists readiness and links to the next task and verification evidence.

## Stack and layout

Java 21, Spring Boot 4.2.0, Maven Wrapper 3.9.16; React 19.2.0, TypeScript 5.9.3, Vite 8.4.3 and npm; PostgreSQL 17.7, Flyway and Docker Compose. `backend/` contains the API, `frontend/` the smoke-test UI, and `docs/` the specs, ADRs and status. Database schema changes are managed through explicit Flyway migrations.

Prerequisites: Java 21 and `JAVA_HOME`, Node.js 22.12+ (or 20.19+), npm, Git and a running Docker Desktop/Compose. Spring Boot 4.2 supports Java 21; Vite 8 supports the Node versions stated above.

## Local setup (PowerShell)

From the repository root, copy the example and edit the local password:

```powershell
Copy-Item .env.example .env
notepad .env
docker compose --env-file .env up -d
docker compose --env-file .env ps
```

Compose reads `.env`, but Spring does not. In the backend terminal explicitly set matching values (use the actual password from your local `.env`):

```powershell
$env:DB_URL = 'jdbc:postgresql://127.0.0.1:55432/jelly_ai'
$env:DB_USER = 'jelly_local'
$env:DB_PASSWORD = 'your-local-password'
$env:SPRING_PROFILES_ACTIVE = 'local'
Set-Location backend
.\mvnw.cmd spring-boot:run
```

Adjust DB name, port and username if you changed `.env`. For Linux, export the same four variables, change into `backend` and run `sh ./mvnw spring-boot:run` (or `./mvnw spring-boot:run` when executable). When the first staging operation is authorized, verify `git ls-files --stage -- backend/mvnw` records mode `100755`. The Compose setup is loopback-only local development. Deployment proxy, TLS and session configuration require separate design and verification. Never commit `.env` or real credentials.

In another terminal:

```powershell
Set-Location frontend
npm ci
npm run dev
```

Open the local URL printed by Vite. The default API base is same-origin, with Vite proxying `/actuator` and `/api` to port 8080. `VITE_API_BASE_URL` can override it; avoid exposing secrets in Vite variables. The health request shows actual status or an error.

## Build and verify

For local synthetic owner provisioning, with the same database variables and local profile set, package the backend using `mvnw.cmd package`. Set `JELLY_OWNER_USERNAME`, `JELLY_OWNER_DISPLAY_NAME` and `JELLY_OWNER_PASSWORD` in a private process environment, then run `java -jar target/jelly-ai-backend-0.0.1-SNAPSHOT.jar provision-owner` from `backend`. Remove the password from that environment after provisioning. Repeating the command for the same complete owner preserves credentials and timeline. Inconsistent existing state requires an explicit operator repair outside this slice. Back up before repairing and verify all three owner records together. Start the backend and open Vite on loopback to sign in. Production auth API requests require HTTPS. Configure `JELLY_SESSION_TIMEOUT` as a Spring duration (default 60m). Login throttle settings are `jelly.auth.max-failures`, `jelly.auth.failure-window` and `jelly.auth.block-duration`. Sessions and throttle counters are process-local and reset on restart.

```powershell
Set-Location backend
.\mvnw.cmd verify
Invoke-RestMethod http://127.0.0.1:8080/actuator/health
Set-Location ../frontend
npm run typecheck
npm run lint
npm run build
```

Health returns only a status; database health is included by Actuator. Flyway is enabled. Authentication and read-only history contracts are documented in the canonical API specifications. Deployment and personal-data use require verified security/privacy gates; consult Implementation Status before use.

If Docker cannot connect, start Docker Desktop and check `docker compose ps`. If port 55432 is occupied, change `POSTGRES_PORT` and `DB_URL`. If dependency downloads fail, check network/proxy access to Maven Central and npm. If the backend cannot connect, compare `.env` and the explicit shell variables. Changing PostgreSQL credentials after first initialization does not rewrite the persisted database; do not delete its volume without explicit authorization.

## Engineering workflow

Use [AGENTS](AGENTS.md), [context](docs/engineering/CONTEXT_GUIDE.md), [workflow/gates](docs/engineering/DEVELOPMENT_WORKFLOW.md), [specification engineering](docs/engineering/SPECIFICATION_ENGINEERING.md), [TDD](docs/engineering/TDD_WORKFLOW.md) and [test strategy](docs/engineering/TEST_STRATEGY.md). Run documentation validation with `node --test tools/verification/*.test.mjs` and `node tools/verification/check-s1-docs.mjs`. The [walkthrough](docs/engineering/AGENT_WALKTHROUGH.md) is illustrative; an operational pilot must be approved separately.
