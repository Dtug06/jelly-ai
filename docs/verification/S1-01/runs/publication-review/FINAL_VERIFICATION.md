# Publication-candidate verification

Purpose/authority: actual regression on isolated current-main candidate, not owner acceptance/release. FINAL_VERIFICATION.json retains exact commands, timestamps, outputs, environments and result status; SOURCE_MANIFEST.json identifies frozen raw-byte inputs. Both belong to this run. Prior S1-01 records remain historical and are never relabeled current PASS.

## Exact reproduction

Prerequisites: Java21, Node22, cached Maven/npm dependencies, Docker Desktop Linux engine, postgres:17.7 and zricethezav/gitleaks:v8.30.0 images, installed Edge. In root:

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

In another backend PowerShell:

~~~powershell
.\src\test\run-s1-01-acceptance.ps1 -BackendPort 8080 -Frontend http://127.0.0.1:5178 -Browser 'C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe'
~~~

The exact full-run driver is retained externally as publication/run-verification.mjs; each invocation is also in machine results. Fixture refuses preexisting name, validates actual image/version/loopback mapping/tmpfs/identity/empty initial DB before destructive SQL and cleans only its own inspected container. Never reuse a development volume. Gitleaks uses read-only candidate/bundle copies, --network none and --redact=100; generated final metadata is scanned separately after finalization.

## Acceptance and limits

[Behavior traceability](../../TRACEABILITY.md) maps actual assertions. Current functional and security/data-integrity acceptance requires actual PASS in this run, protected-file hash equality, final independent re-review and Git boundary checks. Backend tests include actual HTTP-envelope dispatch tests; PostgreSQL/barrier/browser are real integration, not mocks. Offline provider reliability19 are SIMULATED PASS, not live transport.

AT-05/06/22 remain PARTIAL; no foreign resource route lookup, nonempty history/pagination, real personal data, live provider, deployment/proxy acceptance, S1-02 or operational pilot. Browser smoke is not exhaustive component/accessibility coverage. Mockito dynamic-agent, ESLint support/Fast Refresh warnings remain disclosed debt. Manifest template validator is not full YAML/freshness proof; current source hashes are separately compared.

## Publication identity and gates

Context records precommit HEAD/base e335b46ddbb3f8be8165527df5f778ef164154f2. Commit SHA cannot be embedded in its own content. Postcommit PUBLISH_RECEIPT.json is external and binds final Git SHA/tree/blob inventory to these frozen raw source hashes, actual results and remote branch. Staging may normalize CRLF/LF under Git attributes; every staged blob must be raw-equal or differ only by CRLF/LF, with raw historical evidence retained in original checkout/external snapshot. No acceptance claim relies on unnoticed normalization.

DoR: approved objective/IDs/contracts/ownership/security/fixtures and fresh context available; no blocking semantics. DoD: actual verification plus traceability, accepted historical process deviation, synchronized current pointers, no unresolved blocking/major review finding and publication handoff. Overall owner acceptance remains PENDING, release NOT_RELEASED. No main merge.
