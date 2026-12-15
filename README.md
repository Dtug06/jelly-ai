# Jelly AI

Jelly AI is a private, conversation-first AI companion. This repository contains only the S0.1 technical foundation, not product functionality. The draft design is in `docs/specs/jelly_ai_design_v02/`.

Development starts at [AGENTS.md](AGENTS.md). [Implementation Status](docs/IMPLEMENTATION_STATUS.md) lists readiness and links to the next task and verification evidence.

## Stack and layout

Java 21, Spring Boot 4.2.0, Maven Wrapper 3.9.16; React 19.2.0, TypeScript 5.9.3, Vite 8.4.3 and npm; PostgreSQL 17.7, Flyway and Docker Compose. `backend/` contains the API, `frontend/` the smoke-test UI, and `docs/` the specs, ADRs and status. No business schema is created.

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

Open the local URL printed by Vite. The default API base is same-origin, with Vite proxying `/actuator` to port 8080. `VITE_API_BASE_URL` can override it; avoid exposing secrets in Vite variables. The health request shows actual status or an error.

## Build and verify

```powershell
Set-Location backend
.\mvnw.cmd verify
Invoke-RestMethod http://127.0.0.1:8080/actuator/health
Set-Location ../frontend
npm run typecheck
npm run lint
npm run build
```

Health returns only a status; database health is included by Actuator. Flyway is enabled and will manage schema migrations when real migrations are added. The backend denies all other requests. This is a local foundation, not production authentication.

If Docker cannot connect, start Docker Desktop and check `docker compose ps`. If port 55432 is occupied, change `POSTGRES_PORT` and `DB_URL`. If dependency downloads fail, check network/proxy access to Maven Central and npm. If the backend cannot connect, compare `.env` and the explicit shell variables. Changing PostgreSQL credentials after first initialization does not rewrite the persisted database; do not delete its volume without explicit authorization.
