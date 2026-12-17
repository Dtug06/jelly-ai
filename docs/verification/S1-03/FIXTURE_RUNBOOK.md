# S1-03 isolated fixture entry points

Synthetic/mock only. Never point these commands at an operating database. The runners refuse occupied fixture names and independently inspect PostgreSQL 17.7 image identity/version, unique fixture label, empty database, loopback mapping, tmpfs and absence of persistent mounts before SQL writes. They clean only their own created container. Maven is offline and Docker uses the installed image.

From the repository root, with cached Maven/Node dependencies:

```powershell
backend/src/test/run-s1-03-postgres.ps1
backend/src/test/run-s1-03-postgres.ps1 -Tests 'S103PostgresTest#checksEligibilityAtCutoff'
```

For the normal entry fixture first package the current backend offline (package alone is not verification), build the unchanged frontend, then run:

```powershell
cd backend
.\mvnw.cmd -o -q -DskipTests package
cd ../frontend
npm run build
cd ..
backend/src/test/run-s1-03-acceptance.ps1 -Browser 'C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe'
```

The normal fixture uses actual local Spring/HTTP/session/CSRF, PostgreSQL, the built frontend and a dedicated headless Edge profile. It sends through the ordinary UI/API, forces the assistant mock to fail, waits for the scheduled Memory worker, checks authenticated job metadata and an owner-scoped database fixture read of the returned block/root. It repeats across JVM restarts and tests a real foreign principal, auto-off, nonretroactive ingest and a visibly expired synthetic source. Policy changes in this external fixture occur only while its backend is stopped; in-flight shared OwnerFence transitions are tested in-process by S103PostgresTest. Synthetic source aging is an explicit fixture state setup, not a production mutation API.

Only the synthetic-memory profile starts Memory. jelly.memory.fixture-bindings accepts explicit server-owned ownerUUID:sourceUUID:case bindings, or @ followed by an absolute local fixture-registry file. The file is bounded to 4096 bytes, reloaded during authorization, and may contain only the same finite registered cases. The fixture writes it atomically after an ordinary POST has committed its newly allocated source ID. No caller supplies a fixture label or chooses an allowlist entry. Removal, mismatch, unknown case or unreadable/oversized configuration fails closed. No settings write, block-text, Vault, recall or privacy endpoint is added.

The additive V4 rehearsal exists only in JUnit temporary storage on the disposable fixture. No V4 runtime migration is shipped. V1/V2 remain immutable. Historical acceptance is separate from current execution, and all wider AT coverage remains partial.
