# Jelly AI development rules

Start with [Implementation Status](docs/IMPLEMENTATION_STATUS.md) and the [canonical index](docs/specs/jelly_ai_design_v02/00_README.md). Inspect branch/full HEAD, staged/unstaged/untracked state and preserve existing work before edits. Source authority follows responsibility and effective approval scope, not a global document rank.

Assemble [core/task context](docs/engineering/CONTEXT_GUIDE.md), record source identities in the [manifest](docs/engineering/templates/CONTEXT_MANIFEST.yaml), verify applicable approvals and pass [Ready](docs/engineering/DEVELOPMENT_WORKFLOW.md#definition-of-ready). Review contracts, ownership and downstream impact through [Specification Engineering](docs/engineering/SPECIFICATION_ENGINEERING.md). Stop affected work on ambiguity or stale context; only the owner approves product/contract changes.

Follow [Engineering Standards](docs/engineering/ENGINEERING_STANDARDS.md), behavior-level [TDD](docs/engineering/TDD_WORKFLOW.md) and [Test Strategy](docs/engineering/TEST_STRATEGY.md). Execute appropriate verification, retain actual results/snapshot and disclose unrun, simulated, inherited and partial evidence. Update status and produce a [handoff](docs/engineering/templates/HANDOFF.md); check [Done](docs/engineering/DEVELOPMENT_WORKFLOW.md#definition-of-done).

Keep credentials server-side and out of source, bundles, logs and context. Use synthetic data/mock providers while real-data use is blocked. Preserve database volumes and owner changes. Respect task stop conditions; no stage/commit/push/merge unless explicitly authorized. An illustrative walkthrough is not operational proof; the post-refactoring pilot requires separate owner approval before S1-02 implementation.
