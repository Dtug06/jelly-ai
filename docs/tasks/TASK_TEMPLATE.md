# TASK-ID — Outcome

Use the [development workflow](../engineering/DEVELOPMENT_WORKFLOW.md) for readiness and completion. Write observable behavior. For an inapplicable section, use N/A and explain why.

1. **Metadata** — ID, status (DRAFT, READY, IN PROGRESS, BLOCKED or DONE), approved spec revision, task owner if assigned.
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
