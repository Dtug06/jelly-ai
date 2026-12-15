# Test Strategy

## Deterministic software tests

Use unit tests for rules, API and module contract tests for boundaries, PostgreSQL integration tests for constraints, transactions and concurrency, and security tests for auth and owner scoping. Use a mock HTTP server for adapter framing, error responses and disconnects. Use a mock model provider for the end-to-end slice and exercise restart, failure and replay through normal entry points. Keep ordinary tests independent of live providers.

Use an injected fake Clock, synthetic fixtures and PostgreSQL/Testcontainers when database semantics matter. Avoid H2 for PostgreSQL semantics. Coordinate races with barriers or latches. The [19 reliability fixtures](../../tools/provider-probe/reliability.test.mjs) describe expected failures and outcomes. Their result in [S0.3](../verification/S0.3_FOUNDATION_REVIEW.md) is SIMULATED. Actual adapter transport coverage remains NOT RUN.

## AI evaluation

On each run report the sample count and failure counts by rubric criterion. Deterministic integration includes transaction rollback, persisted idempotent replay and restarted-worker recovery when the slice introduces those behaviors. A flaky failure remains visible pending diagnosis and meaningful rerun.

Use versioned synthetic datasets with expected behavior and expected evidence/source references. For each case record model/provider, prompt/spec revision, rubric, actual result and failure classification. Include positive cases and negative controls for identity consistency, following instructions, memory grounding and synthesis, recall and context relevance, unsupported claims, privacy-sensitive behavior and tool-use quality. Assess meaning and grounding using the rubric. Accept equivalent wording. Measure a baseline before proposing pass thresholds for owner approval.

Live provider runs are opt-in and bounded by request count, output tokens and time. Record sanitized evidence. Separate live observations, simulations and deterministic product-test outcomes. Real personal data remains blocked pending the privacy and provider gates.

## Traceability and evidence

Extend the [canonical PR → BR → CT → AT references](../specs/jelly_ai_design_v02/10_IMPLEMENTATION_PREPARATION.md) in each task with Task → Executable Test → Evidence. Name planned test scenarios before implementation. After execution record actual selectors, commands, environment/data type, status and limits. Separately report specification coverage, implemented behavior, executed tests and verified acceptance. Test names and partial scenario coverage do not confer full AT acceptance.
