# Final owner-accepted publication verification

Purpose/authority: actual final candidate verification, not a replacement for historical evidence or a release claim. FINAL_VERIFICATION.json owns commands, timestamps, exit results, sanitized output and environment; SOURCE_MANIFEST.json owns raw-byte source identity. Only those two generated JSON files are excluded from recursive source hashing. Final metadata is separately scanned; postcommit/merge SHA mapping and platform observations live in an external closure receipt to avoid self-referential commits.

## Reproduction and user entry point

Java21, Node22, cached Maven/npm packages, Docker Desktop Linux with postgres:17.7 and Gitleaks8.30.0, installed Edge. Existing commands: node --check backend/src/test/s1-01-smoke.mjs; node --test backend/src/test/fixture-safety.test.mjs; backend Maven .\mvnw.cmd -o -q verify; frontend npm run typecheck, npm run lint, npm run build; node --test tools/verification/*.test.mjs; node tools/verification/check-s1-docs.mjs; node --test tools/provider-probe/*.test.mjs; git diff --check. Exact per-command working directories are in results.

Start existing frontend from frontend with npm run dev -- --host 127.0.0.1 --port 5178 --strictPort. From backend:

~~~powershell
.\src\test\run-s1-01-acceptance.ps1 -BackendPort 8080 -Frontend http://127.0.0.1:5178 -Browser 'C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe'
~~~

Normal-entry acceptance uses real Vite/Edge/backend, not a simulated UI. Existing runner refuses occupied fixture, inspects actual PostgreSQL image/version/loopback mapping/tmpfs/no persistent mounts/identity/empty DB before destructive SQL, uses inspected container ID, then removes only its own fixture. Never use dev DB or volume. Gitleaks scans read-only current candidate/built frontend and finalized metadata with network disabled.

## Limits and completion

[Owner acceptance](OWNER_ACCEPTANCE.md), [traceability](TRACEABILITY.md) and [inherited independent review](INDEPENDENT_REVIEW.md). Final local PASS requires actual execution on current source plus preservation/scope checks. Git staging EOL normalization must be raw-equal or CRLF/LF-only versus tested inputs, with mapping to exact committed blobs/tree retained externally. Required PR checks/reviews are inspected separately and never replaced by local evidence; ordinary SHA-guarded native merge must enforce platform rules.

Unverified: production deployment/proxy/TLS, live provider/privacy, real personal data, exhaustive frontend component/accessibility, populated history/foreign resource routes, later task behavior. CLI policy rejection is inferential, not direct exception-type proof. AT-05/06/22 remain PARTIAL. Historical RED deviation and tool warnings retained. Owner accepted approved synthetic slice only; release NOT_RELEASED.
