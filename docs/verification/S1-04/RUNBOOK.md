# S1-04 fixture runbook

Run only from <repo> on review-branch. Baseline 0e41711c7acc8cb6ea53742dfc3eba5c0d1e6ad8. Synthetic/mock only; no publication, release or real providers/data.

- Backend offline: Push-Location backend; ./mvnw.cmd -o verify; Pop-Location.
- Actual PostgreSQL: backend/src/test/run-s1-04-postgres.ps1; existing run-s1-02-postgres.ps1 and run-s1-03-postgres.ps1 run separately.
- Normal entry/restart: backend/src/test/run-s1-04-acceptance.ps1; run existing S1-03 acceptance and S1-01 acceptance with -Frontend integrated-s102 separately.
- Frontend: npm run typecheck, lint, build from frontend; pinned dependencies were materialized with npm ci --offline --ignore-scripts. No dependency versions changed.
- Node: node --test backend/src/test/*.test.mjs; tools/verification/*.test.mjs; tools/provider-probe/*.test.mjs. Documentation: node tools/verification/check-s1-docs.mjs.

The S1-04 runner intentionally reuses the unchanged S1-03 fixture guard/name jelly-s1-03-verify, loopback55441, cached postgres:17.7 and tmpfs PGDATA with no persistent mounts. It refuses an existing named container and removes only its created identity. Run sequentially with S1-03. S1-02 uses its own guarded fixture on55440. No production/dev database is allowed.

S104FixtureBridgeTest is test-only and skipped without an explicit matching disposable fixture identity. After the initial empty-database guard, it rechecks running identity/label, pinned image, loopback, tmpfs/no binds, database and PG170007 before explicit certification/revocation/toggles. Backend is stopped during those external transitions. It invokes the same internal exact-content and shared-fence grant boundary; no application policy route, startup grant or production registry exists. Source IDs are allocated by normal UI sends, then explicitly bound by this trusted harness. The existing Memory binding file never grants recall. In-flight revocation is separately tested in-process under one injected OwnerFence.

V4 adds metadata, message integrity revision and constrained purpose/attempt lineage only; it never backfills grants, bodies or prompts. Preserve V1–V3 raw bytes and historical verification. Existing S1-02 fixture cleanup now deletes new child metadata before attempts; S1-03's temporary corrective rehearsal is V5 because V4 is now the feature migration. No V5 ships. Use forward correction only, never edit a migration after application outside disposable development fixtures.

Final source/JAR identities, exact results and limits: [handoff](HANDOFF.md). A PASS here remains synthetic scope and does not grant owner acceptance or release.
