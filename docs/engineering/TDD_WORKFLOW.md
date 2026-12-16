# TDD Workflow

Purpose: operational behavior-increment testing. Scope/authority: engineering execution/evidence, not business semantics. Audience: agents and reviewers. Related: [workflow/gates/status](DEVELOPMENT_WORKFLOW.md), [layers](TEST_STRATEGY.md), [increment record](templates/TDD_INCREMENT.md).

## Applicability

| Change | Required procedure |
|---|---|
| New behavior | Meaningful RED → smallest GREEN → REFACTOR |
| Bug fix | Reproducing regression test before fix |
| Refactoring | Passing behavioral baseline before structural changes; regression afterward |
| Database migration | Actual engine, isolated verified fixture; constraints, compatibility and rollback/recovery |
| Configuration | Validation plus integration/smoke at changed boundary |
| Documentation | Semantic review plus documentation validation |
| AI behavior | Versioned dataset/rubric, prompt/model/spec identity and regression comparison |
| Security | Reproducible security tests before implementation, denial and side effects |

Documentation/configuration/non-behavioral work may have business RED N/A with task-specific reason and alternate verification. New validator behavior still needs test-first. Missing framework/environment is a blocker to resolve, not permission to call implementation-first test-first. Preserve existing approved historical deviations; do not reconstruct RED by deleting working behavior. Owner resolution is required for a new exception that would weaken an applicable behavior-first gate.

## One increment

1. SPECIFICATION/CONTEXT: identify behavior, approved contract/AT refs, risk and affected boundary; pass Ready.
2. TEST DESIGN: select layer/selector, controlled fixture, expected observable assertion and side effects. Include relevant negative/boundary cases. Do not implement the whole feature against a batch of unwitnessed tests.
3. RED: write test, execute exact selector, confirm it reached the intended assertion and failed for missing/wrong behavior. Retain command/output/source identity/cause before implementation. Compilation, missing dependency, database outage and broken environment are setup failures, never RED. A passing new regression over existing code is verification, not RED.
4. GREEN: smallest approved implementation; rerun same test. Do not weaken assertions, skip tests or broaden scope.
5. REFACTOR: improve structure only where justified; respect domain boundaries and avoid speculative abstraction. Record none if no useful refactor. Rerun affected tests.
6. REGRESSION/VERIFY: test dependent behavior and the slice boundary according to risk. At task completion run required full-task regression on frozen identified inputs.
7. EVIDENCE: [increment record](templates/TDD_INCREMENT.md), actual outcomes, known failures and limits; next increment only after this cycle is resolved or independently safe.

## Test design checklist

Choose relevant positive, negative, invalid/null/empty, numeric/text/time boundary, state transition, replay/mismatch, authorization/ownership, rollback, concurrent writes, retry/restart, external failure and consistency cases. Assert observable outputs and durable side effects, not private method choreography. Use fake Clock and barriers/latches where ordering matters. Explicitly identify omitted layers and why; not every change needs every layer. Store records per meaningful behavior, not each edit.
