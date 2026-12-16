# TASK-ID — Outcome

Purpose: define a demonstrable task. Scope/authority: slice planning within approved sources, not new product authority. Audience: agents/owners/reviewers.

Use the [development workflow](../engineering/DEVELOPMENT_WORKFLOW.md) for readiness and completion. Write observable behavior. For an inapplicable section, use N/A and explain why.

1. **Metadata** — ID, implementation/review/release axes per the [canonical lifecycle](../engineering/DEVELOPMENT_WORKFLOW.md#canonical-task-lifecycle), approved spec revision, task owner if assigned. Record owner/release evidence when claiming acceptance/release; do not equate implementation completion with DONE.
2. **Objective and outcome** — user-visible or otherwise demonstrable result.
3. **Required context** — canonical PR/BR/CT/AT, applicable ADR and relevant source/tests.
4. **Required decisions** — IDs/status, effective behavior and revision, proposal references, affected contracts/tasks, approval evidence/scope and unresolved items.
5. **Dependencies** — prerequisites with readiness evidence and downstream consumers.
6. **Module ownership** — owning module, collaborators and allowed dependencies.
7. **Business rules and invariants** — references and the subset exercised.
8. **Normal flow** — actor, inputs, operations and outputs.
9. **Alternative and failure flows** — expected denial, replay, rollback and recovery behavior.
10. **API/internal contracts** — canonical references, consumed and produced behavior, errors and compatibility.
11. **Data changes and transaction boundaries** — owned state, constraints, atomic operation and external I/O.
12. **State transitions** — preconditions, terminal states and concurrent transitions.
13. **Security constraints** — identity, owner scope, authorization, secrets, logging and data classification.
14. **Acceptance** — Given/When/Then scenarios with AT references and partial/full coverage.
15. **Executable test plan and TDD increments** — planned selectors and layers, behavior RED, minimal GREEN, refactor and regression.
16. **Migration/recovery** — migration compatibility, failure and forward recovery.
17. **Out of scope** — explicit boundaries and destination for deferred work.
18. **Definition of Ready** — evidence for the workflow gate and current blockers.
19. **Definition of Done** — task-specific outcomes and required evidence for the workflow gate.
20. **Implementation evidence and handoff** — status, important changes, actual commands/selectors/results, decisions, blockers, remaining scope, downstream dependencies and commit SHA if available.

## Engineering records

Reference a [context manifest](../engineering/templates/CONTEXT_MANIFEST.yaml), [impact analysis](../engineering/templates/CHANGE_IMPACT.md) where applicable, meaningful [TDD increments](../engineering/templates/TDD_INCREMENT.md) and [handoff](../engineering/templates/HANDOFF.md). Keep records together per task; do not create one file per edit. Use [Ready/Done and status vocabulary](../engineering/DEVELOPMENT_WORKFLOW.md), not duplicated gate definitions. Separate specification, implementation, executed tests and verified acceptance coverage.

For future tasks store actual records under docs/verification/<TASK-ID>/ according to [task record storage](../engineering/DEVELOPMENT_WORKFLOW.md#task-record-storage). Use top-level Implementation:, Owner review:, Release: metadata with canonical values. Product approval/state is never inferred from a template.
