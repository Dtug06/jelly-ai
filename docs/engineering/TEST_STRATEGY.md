# Test Strategy

Purpose: risk-based selection and executable conventions. Scope/authority: test engineering, not product acceptance thresholds. Audience: agents/reviewers. Related: [TDD procedure](TDD_WORKFLOW.md), [gates/evidence](DEVELOPMENT_WORKFLOW.md), [spec traceability](SPECIFICATION_ENGINEERING.md).

## Layers and selection

| Layer | Responsibility |
|---|---|
| Unit | Pure business/time/budget/validation rules with controlled dependencies |
| Component | Spring or React behavior at one component boundary |
| Module | Public owning-module contracts/invariants, no consumer access to repositories |
| Contract | Producer/consumer request/result/error fixtures |
| Integration | Real collaborating persistence/transport and rollback/recovery |
| API | HTTP parsing/status/envelope/headers/auth at dispatcher/filter boundary |
| E2E | Critical normal-entry journeys across client/backend/database |
| Security | Denial/precedence, isolation, credential/cookie/CSRF and safe failure |
| Concurrency | Deterministic barriers/leases, atomicity and durable uniqueness |
| AI evaluation | Probabilistic semantics measured separately from deterministic software |

Per increment run the narrow failing selector, same GREEN selector, then affected regression selected by dependency/impact. At task completion run all required slice boundary, regression/security and data-integrity checks. Do not rerun a full pyramid for every edit or equate counts to acceptance.

## Backend and database

Existing Java 21/Spring Boot Maven project provides JUnit/Mockito/Spring Test and Spring Security Test via test starters. Use existing MockMvc/security patterns for controller/filter behavior and fake Clock for timed rules. From backend: .\mvnw.cmd -o -q verify (offline requires cached dependencies); focused selectors use -Dtest=Class#method test. Fail setup explicitly if cache/environment is absent.

No Testcontainers dependency is currently present; do not prescribe adding it without a concrete task. The merged engineering baseline did not contain an isolated product PostgreSQL runner. S1-01 supplies an inspected disposable fixture; see its [current verification](../verification/S1-01/runs/owner-closure/FINAL_VERIFICATION.md) for commands and actual results. A consuming implementation task must provide an equivalent isolated PostgreSQL fixture before database-dependent behavior. Inspect image/version, actual mapped loopback port, identity, tmpfs/no persistent mounts and fresh empty database before Flyway or destructive SQL. Pin Docker operations to inspected ID; refuse occupied/unsafe fixture. Never use H2 for PostgreSQL constraints/locks/transactions or modify development volumes. Validate minimum forward migration, existing-row compatibility, forced rollback, restart and barrier-coordinated concurrency as applicable. Provider adapters use deterministic mock HTTP for framing/error/disconnect, not a live LLM.

## Frontend

Current scripts: npm run typecheck, npm run lint, npm run build from frontend. These do not prove user behavior. The merged engineering baseline did not contain authentication/browser acceptance. S1-01 supplies a browser journey; see its current task verification above. A consuming UI task must provide an executable browser journey through the real client/backend. New UI behavior needs executable interaction tests for validation, loading/empty/error/success, retry/navigation and accessible labels/keyboard use. No component-test framework exists today: choose/approve a framework in the consuming frontend task before dependent implementation, not in this documentation batch. Do not claim unsupported automated accessibility or component coverage.

## AI evaluation

Ordinary software integration uses deterministic mocks. Version each synthetic dataset and record expected meaning/source evidence, rubric, provider/model, prompt/spec revisions, actual output, criterion failures and comparison with prior baseline. Assess grounding, relevance, unsupported claims, identity/autonomy, privacy and tool correctness; equivalent wording may pass. Rubric thresholds require owner approval, not arbitrary coverage numbers.

Live provider tests require explicit authorization and request/token/time/cost bounds, sanitized output and actual provider capability/privacy checks. One response proves no reliability. Current real-personal-data gate remains BLOCKED. node --test tools/provider-probe/*.test.mjs runs parser tests plus [19 simulated reliability fixtures](../../tools/provider-probe/reliability.test.mjs); simulated outcomes are not product adapter transport proof.

## Documentation and future CI

Current batch: node --test tools/verification/*.test.mjs; node tools/verification/check-s1-docs.mjs; git diff --check; candidate secret scan and scope/hash checks. Documentation source-authority/meaning review remains human responsibility where automation cannot decide.

No .github CI pipeline exists at audit. Recommended separate implementation stages: (1) reproducible build/typecheck/lint/unit/doc/secret checks; (2) executable contracts and safe actual PostgreSQL/Flyway integration; (3) browser/security/concurrency release jobs with prerequisite reporting. Formatting/static analysis use existing tools; propose additions only for actual gaps. Do not modify CI here, add arbitrary coverage percentages or substitute build success for functional acceptance.
