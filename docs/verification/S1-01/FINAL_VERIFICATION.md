# S1-01 reconciled verification

Purpose/authority: actual checks on reconciled source, not owner acceptance. Machine results in FINAL_VERIFICATION.json own timestamps, exits, sanitized output and snapshot identity; SOURCE_MANIFEST.json owns raw-byte source hashes. Read both before relying on this record. Historical root S1 verification files remain INHERITED EVIDENCE and are not counted as current PASS.

## Reproduction

Use Java 21, cached Maven dependencies for offline mode, Node 22, Docker Desktop Linux engine with postgres:17.7 and zricethezav/gitleaks:v8.30.0 cached, and installed Microsoft Edge. From root:

~~~powershell
node --test tools/verification/*.test.mjs
node tools/verification/check-s1-docs.mjs
node --test backend/src/test/fixture-safety.test.mjs
node --test tools/provider-probe/*.test.mjs
Set-Location backend
.\mvnw.cmd -o -q verify
Set-Location ../frontend
npm run typecheck
npm run lint
npm run build
npm run dev -- --host 127.0.0.1 --port 5178 --strictPort
~~~

In another root PowerShell, with frontend running:

~~~powershell
Set-Location backend
.\src\test\run-s1-01-acceptance.ps1 -BackendPort 8080 -Frontend http://127.0.0.1:5178 -Browser 'C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe'
~~~

The runner refuses occupied fixture name, creates a random-identity/password database in dedicated tmpfs on loopback port 55439, inspects image/version/actual port/host binding/no persistent storage and initial empty database before Flyway or destructive SQL, pins operations to inspected ID, then removes only its own fixture. Never point this at development PostgreSQL or reuse a persistent volume. Frontend/backend ports must be free.

Run git diff --check, candidate snapshot Gitleaks with --redact=100 and --network none, and before/after source/hash checks. Exact invocation, source inventory, protected comparison, environment and outcomes are retained in JSON. The external review artifact also holds the verification driver and binary patch application proof. Generated JSON is excluded from source fingerprint to avoid recursion; its own SHA-256 is in the external export inventory.

## Interpretation and limits

- Maven/API security, actual PostgreSQL concurrency/rollback/restart and real browser assertions validate [traceability](TRACEABILITY.md), not merely a count.
- Offline parser execution is real; 19 provider reliability scenarios are SIMULATED PASS and are not live transport evidence.
- Functional and security/data-integrity conclusions apply only to approved synthetic S1-01 and the exact successful run fingerprint.
- AT-05/06/22 stay PARTIAL. No actual foreign resource lookup, non-empty history, S1-02, real provider, real personal data or deployment acceptance.
- Historical TDD gaps remain owner-accepted deviations; current regression does not prove original test-first development.
- Documentation checker validates structural relationships/links; template top-level checks are not full YAML validation or proof of freshness. Actual context source hashes are separately compared by this run.
- No new migration or application behavior, publication or operational pilot.

## Ready/Done assessment

Ready: objective/scope, references, scoped D12/D13 approvals, contracts/dependencies, module/data ownership, executable acceptance, fixture strategy, synthetic/security constraints and fresh context are recorded. No blocking semantic ambiguity.

Implementation completion requires successful current results, unchanged protected-file hashes, synchronized task/lifecycle and reviewable current-main diff. Handoff remains COMPLETE/PENDING/NOT_RELEASED only with that evidence. Overall DONE/final owner acceptance is pending owner review; no release or Git authorization implied.
