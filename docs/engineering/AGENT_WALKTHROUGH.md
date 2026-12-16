# Illustrative Agent Walkthrough

Purpose: demonstrate procedure, not operational proof. Scope/authority: example only; no product approval or executed evidence. Audience: agents/reviewers. Related: [workflow](DEVELOPMENT_WORKFLOW.md), [TDD](TDD_WORKFLOW.md), [manifest](templates/CONTEXT_MANIFEST.yaml).

## Example only — anonymous protected GET

TASK: an anonymous request must not access an approved protected API. This is an approved-task example, not a claim that S1-01 is implemented on this baseline; never remove existing working behavior to recreate RED. All results below are hypothetical, NOT RUN in this walkthrough.

1. CONTEXT MANIFEST: inspect branch/HEAD/index/delta, load task, CT-01/09, BR-02/18 and D13 effective scope from current sources. Record paths/hashes, tests, synthetic constraint and exclusions.
2. AUTHORITATIVE SPECIFICATION/APPROVAL: confirm route, anonymous status/envelope and precedence are actually approved. If missing/conflicting, DRAFT and ask owner; do not invent 401/403 semantics or implement around ambiguity.
3. ACCEPTANCE: under an approved contract, Given no session, When protected GET is called, Then required denial/envelope occurs and no state is created. Specify selector and negative/authorized controls.
4. TEST DESIGN: use existing Spring Security Test/MockMvc dispatcher/filter boundary, synthetic data and relevant side-effect assertions. Command example from backend: .\mvnw.cmd -o -q '-Dtest=SecurityConfigurationTest#plannedAnonymousContract' test (planned selector; create the approved test first).
5. RED: on a genuine new approved missing behavior, execute the new selector and preserve the reached assertion failure. Existing behavior may already PASS; label it regression, never RED. Setup/compile errors must be repaired before observing a behavior RED.
6. GREEN: only after actual RED implement the smallest approved denial; rerun same selector. Do not change expected status to match accidental implementation.
7. REFACTOR/REGRESSION: improve structure if useful; rerun security controls and affected auth/CSRF tests.
8. VERIFICATION/EVIDENCE: execute required slice checks on identified inputs, retain commands/output/hash and partial coverage. Do not claim full AT-06/22 from this one case.
9. HANDOFF: status, source identity, changes, actual results, omissions, questions and next action. Do not commit without permission.

## Separate operational pilot

Documentation completion and this example are not proof the engineering workflow works in a feature. After refactor, owner must separately review/approve a real pilot task and approved missing behavior or bug (not deleting current behavior), its contracts/data/scope and execution authorization before S1-02 implementation. Pilot must actually assemble context, interpret spec, validate contract, retain real RED/GREEN/REFACTOR, regression, verification and handoff. No pilot implementation or S1-02 readiness promotion is authorized by this document.
