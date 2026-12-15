# Development Workflow

**SPECIFY → CONTEXT → PLAN → RED → GREEN → REFACTOR → VERIFY → RECORD**

- **SPECIFY** — Define one demonstrable vertical outcome in the [task template](../tasks/TASK_TEMPLATE.md). Link canonical PR, BR, CT, AT and decision IDs.
- **CONTEXT / PLAN** — Follow the [context guide](CONTEXT_GUIDE.md), pass the readiness gate and plan behavior increments with expected evidence. Record relevant failure paths and regression scope.
- **RED** — Add and run a test before implementing each new behavior. Record the command and failure showing the behavior is missing. Treat setup, compilation and dependency failures as blockers until a meaningful behavior assertion can run.
- **GREEN** — Implement the smallest approved behavior with validation, authorization and invariants intact. Rerun the same test and record the result.
- **REFACTOR** — Improve clarity while preserving behavior. Rerun affected tests. Repeat RED–GREEN–REFACTOR for the next behavior.
- **VERIFY** — Apply the [test strategy](TEST_STRATEGY.md). Check the unit, API and module contracts, integration, PostgreSQL constraints, transaction boundaries, concurrency, security, module boundaries and regression applicable to the slice. Demonstrate the vertical outcome through its normal entry point.
- **RECORD** — Capture evidence and handoff. Mark coverage, implementation, executed tests and verified acceptance separately. Mark partial AT coverage explicitly.

Choose verification by change: new business behavior uses RED/GREEN/REFACTOR, bug fixes start with a failing regression test, contract changes require contract verification, refactoring uses affected regression, configuration uses smoke or integration checks, documentation uses semantic consistency review, and AI behavior uses a versioned evaluation corpus and rubric. Record behavior/AT, selector, meaningful RED and cause where applicable, GREEN, affected regression and integration result together. Preserve flaky failures and diagnose them; retries alone cannot turn a failure into evidence. Documentation-only work has no RED requirement.

## Definition of Ready

The objective and exclusions are clear, applicable decisions are approved, dependencies are available, business rules and contracts are identifiable, data invariants and transaction boundaries are defined where relevant, and acceptance is executable. Failure paths and security constraints are specified. A blocked decision leaves dependent work in DRAFT. Preparation and independent checks can proceed.

## Definition of Done

In-scope Given/When/Then acceptance passes with evidence. New behavior has valid RED/GREEN evidence. Required regression passes. Architecture and scope remain aligned with approvals. Update docs and Implementation Status, disclose limitations and provide a reviewable diff. For documentation-only work, record behavior TDD as N/A with a reason and verify consistency, links and applicable scope checks.
