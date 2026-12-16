# Distinct-owner increment verification

Authority: actual evidence for this additive test-only snapshot. Exact commands, timestamps, environments/output and exit codes belong to FINAL_VERIFICATION.json; raw source hashes to SOURCE_MANIFEST.json. Prior PASS records are unchanged and INHERITED EVIDENCE only.

Run existing commands from root (Maven/backend and npm/frontend working directories recorded in JSON): node --check backend/src/test/s1-01-smoke.mjs; node --test backend/src/test/fixture-safety.test.mjs; backend/mvnw.cmd -o -q verify; npm run typecheck; npm run lint; npm run build; node --test tools/verification/*.test.mjs; node tools/verification/check-s1-docs.mjs; node --test tools/provider-probe/*.test.mjs; git diff --check. Start existing Vite with npm run dev -- --host 127.0.0.1 --port 5178 --strictPort.

Actual acceptance from backend:

~~~powershell
.\src\test\run-s1-01-acceptance.ps1 -BackendPort 8080 -Frontend http://127.0.0.1:5178 -Browser 'C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe'
~~~

This uses existing fixture preflight and cleanup only. Never run destructive SQL against development DB/volume. Fresh fixture identity/metadata and distinct-owner PASS assertion are retained in sanitized command output. Gitleaks scans read-only candidate/bundle plus finalized metadata, offline provider reliability19 remain SIMULATED, no live provider.

Source freeze excludes only this run's generated SOURCE_MANIFEST.json and FINAL_VERIFICATION.json to avoid recursion; all other previous evidence is included and hash-preserved. Exact path inventory/before-after hashes are in final results. Owner review PENDING / release NOT_RELEASED. No stage/commit/push/merge/release under this increment.
