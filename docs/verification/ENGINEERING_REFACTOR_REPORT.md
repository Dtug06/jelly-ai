# Engineering Development System — Isolated Publishing Report

Purpose: describe the engineering-only projection onto the actual main baseline. Authority: process/audit evidence, not product approval. Audience: owner and agents. Related: [workflow](../engineering/DEVELOPMENT_WORKFLOW.md), [context](../engineering/CONTEXT_GUIDE.md), [test strategy](../engineering/TEST_STRATEGY.md).

## A. Audit and separation

Base identity: origin/main at 5f5db436874c628341fceb60bc74ab9a4a3ac79c, inspected after fetch. The original engineering pre-refactor snapshot, engineering after snapshot and subsequent cleanup were verified by hashes before publishing. Parent engineering fingerprint e7c1ff994f56943d746304fd7a4b8fd29b402ef2202ffe336081507d35874a1a; cleanup fingerprint 8c3c6fd3679d112cbbcd7d47a783afcd7d97b4e0a37e1ea4aa3ced6e649d0d64. Original preservation packages and complete feature audit remain external owner-review artifacts. The full feature patch was not blindly applied to main.

Main contains the foundation, draft S1 tasks and proposed D12/D13. This branch publishes engineering procedures only. No S1-01/F5 implementation, source manifests, final verification snapshots, acceptance records, lifecycle promotion, or changed D08–D20 approval state is included. Existing main product specs/tasks/ADRs and verification records remain unchanged. Shared README/status were reconciled from main, not copied from the feature. The product-specific verify-s1 driver is excluded. Test Strategy names future database/browser fixture requirements rather than linking to unavailable S1 scripts. Checker handles main's legacy readiness-only task table only when its current collective DRAFT declaration is explicit; structured lifecycle tables use the workflow policy. Unclear legacy status fails closed for human reconciliation.

## B. Documentation architecture

AGENTS navigates context, Ready, approved contracts, TDD, verification and handoff. Context Guide owns source responsibility/scope, core/task assembly and freshness. Development Workflow owns Ready/Done, lifecycle axes, storage and evidence terms. Engineering Standards keeps implementation conventions. Specification Engineering owns traceability/contracts/impact. TDD Workflow owns increments/applicability, Test Strategy owns layers/commands/CI roadmap, templates own record shapes. Walkthrough is illustrative only.

## C. Context Engineering

Required revision-aware manifest, scoped authority, invalidation and conflict analysis are documented. Sources are referenced, not copied. Actual records default to docs/verification/<TASK-ID>/ with context, conditional impact/grouped TDD increments, handoff and final verification; existing historical artifacts are not moved. Ambiguous product intent stops affected implementation.

## D. Specification Engineering

PR→BR→CT→AT→task→test→implementation→evidence references remain canonical. No requirement IDs or product decisions are created. Machine contracts require actual consumers; change impact includes persistence, compatibility, tests, downstream tasks and owner approvals.

## E. TDD and tests

Behavior increments require actual RED/GREEN/REFACTOR; build/infrastructure failure is not RED. Documentation uses semantic validation; new validator behavior uses Node built-in tests. Test source includes negative controls and future matching decision/task transitions. Main has JUnit/Spring Security Test but no product PostgreSQL runner, browser journey or component-test framework; these are implementation prerequisites, not claimed capabilities. No new dependencies are added.

## F. Governance

Workflow defines independent implementation, owner review and release axes. COMPLETE does not imply accepted, DONE or released. PASS/FAIL/NOT RUN/BLOCKED/SIMULATED PASS/INHERITED EVIDENCE/PARTIAL remain separate. Current-snapshot evidence cannot be inherited from the feature. CI is a staged recommendation, not a pipeline change.

## G. Operational walkthrough

The anonymous-access example is explicitly hypothetical. Its planned selector does not exist until an approved behavior test is written. A real pilot requires separate owner approval; no pilot or S1-02 code runs in this publication.

## H. Validation and limits

Required publication checks: node --test tools/verification/*.test.mjs; node tools/verification/check-s1-docs.mjs; local links/anchors; git diff --check; Gitleaks; approved-file inventory, main-source equality and original-worktree hash checks. Actual outputs and source hashes are retained in the external publishing record. A successful publication must pass all required checks before staging/commit/push. Product regression/LLM/database tests are NOT RUN because implementation is unchanged and outside this publication.

Parser limits remain explicit: common Markdown/reference links/anchors and structural template fields are automated; full YAML schema/freshness, prose approval authenticity, complex Markdown, semantic duplication and business meaning require human review. Original feature test-first evidence and product acceptance are not republished as branch proof.

## I. Per-document disposition

The original feature audit is preserved externally. The following main-based files are each reviewed for purpose/authority, completeness, operationality, consistency, traceability and maintainability. KEEP sources retain their original subject authority; engineering changes are guidance, never product approval.

### AGENTS.md

- Identity: main baseline blob; baseline SHA-256 ac291f0375259fd8b9ef5bbd4506e8b2b6e7790c996d4cc379630709f9c630fc.
- Purpose: Jelly AI development rules.
- Authority: engineering guidance/navigation.
- Completeness: operational process/navigation improved without changing product scope.
- Operationality: linked procedures/templates and executable documentation checks.
- Consistency: unchanged task/decision/product states are the baseline; no feature acceptance imported.
- Traceability: existing source references preserved; engineering changes link owning workflow.
- Maintainability: single process responsibility with related links.
- Disposition: REVISE — independently approved engineering change.

### README.md

- Identity: main baseline blob; baseline SHA-256 f7115847a5a835179251c9d6ed47d9d0202a9798dd1cae2281531353bf0efd1b.
- Purpose: Jelly AI.
- Authority: engineering guidance/navigation.
- Completeness: operational process/navigation improved without changing product scope.
- Operationality: linked procedures/templates and executable documentation checks.
- Consistency: unchanged task/decision/product states are the baseline; no feature acceptance imported.
- Traceability: existing source references preserved; engineering changes link owning workflow.
- Maintainability: single process responsibility with related links.
- Disposition: REVISE — independently approved engineering change.

### docs/IMPLEMENTATION_STATUS.md

- Identity: main baseline blob; baseline SHA-256 2368ab19851dc23a8d8701efeace010af7e83c7e867f29d94d2554d342d3af26.
- Purpose: Implementation status.
- Authority: engineering guidance/navigation.
- Completeness: operational process/navigation improved without changing product scope.
- Operationality: linked procedures/templates and executable documentation checks.
- Consistency: unchanged task/decision/product states are the baseline; no feature acceptance imported.
- Traceability: existing source references preserved; engineering changes link owning workflow.
- Maintainability: single process responsibility with related links.
- Disposition: REVISE — independently approved engineering change.

### docs/adr/0001-foundation.md

- Identity: main baseline blob; baseline SHA-256 489a1b14248af62e0e547b092f4e4c8559a733f203612ac4fab0594fa52a177e.
- Purpose: ADR 0001: Greenfield foundation.
- Authority: architecture only within recorded accepted/proposed scope.
- Completeness: retained baseline content; proposed semantics still require owner review.
- Operationality: load only relevant source; do not infer implementation from a design.
- Consistency: unchanged task/decision/product states are the baseline; no feature acceptance imported.
- Traceability: existing source references preserved; engineering changes link owning workflow.
- Maintainability: preserve source/history rather than duplicate or rewrite.
- Disposition: KEEP — outside engineering publication edits.

### docs/adr/0002-model-gateway.md

- Identity: main baseline blob; baseline SHA-256 39e6e732260be04bf90c86ea9eca255e62da0032a1ec380a5b2b7753be919886.
- Purpose: ADR 0002 — Model Gateway.
- Authority: architecture only within recorded accepted/proposed scope.
- Completeness: retained baseline content; proposed semantics still require owner review.
- Operationality: load only relevant source; do not infer implementation from a design.
- Consistency: unchanged task/decision/product states are the baseline; no feature acceptance imported.
- Traceability: existing source references preserved; engineering changes link owning workflow.
- Maintainability: preserve source/history rather than duplicate or rewrite.
- Disposition: KEEP — outside engineering publication edits.

### docs/engineering/CONTEXT_GUIDE.md

- Identity: main baseline blob; baseline SHA-256 d0db70b2fd6ccb726264d77948ff01dd6d1d58680550f7a4d46a8e41e8683885.
- Purpose: Context Engineering.
- Authority: engineering guidance/navigation.
- Completeness: operational process/navigation improved without changing product scope.
- Operationality: linked procedures/templates and executable documentation checks.
- Consistency: unchanged task/decision/product states are the baseline; no feature acceptance imported.
- Traceability: existing source references preserved; engineering changes link owning workflow.
- Maintainability: single process responsibility with related links.
- Disposition: REVISE — independently approved engineering change.

### docs/engineering/DEVELOPMENT_WORKFLOW.md

- Identity: main baseline blob; baseline SHA-256 8e12cd6328cd4802db7954cd7032086a593179dfd417acf3baae51ea8d742521.
- Purpose: Development Workflow.
- Authority: engineering guidance/navigation.
- Completeness: operational process/navigation improved without changing product scope.
- Operationality: linked procedures/templates and executable documentation checks.
- Consistency: unchanged task/decision/product states are the baseline; no feature acceptance imported.
- Traceability: existing source references preserved; engineering changes link owning workflow.
- Maintainability: single process responsibility with related links.
- Disposition: REVISE — independently approved engineering change.

### docs/engineering/ENGINEERING_STANDARDS.md

- Identity: main baseline blob; baseline SHA-256 e0bd3b5aeb472547c2a4edc4fe838340fc63750cc03ceebe5688d61754387b11.
- Purpose: Engineering Standards.
- Authority: engineering guidance/navigation.
- Completeness: operational process/navigation improved without changing product scope.
- Operationality: linked procedures/templates and executable documentation checks.
- Consistency: unchanged task/decision/product states are the baseline; no feature acceptance imported.
- Traceability: existing source references preserved; engineering changes link owning workflow.
- Maintainability: single process responsibility with related links.
- Disposition: REVISE — independently approved engineering change.

### docs/engineering/TEST_STRATEGY.md

- Identity: main baseline blob; baseline SHA-256 ed8f1214975954fc7d28ac25344b153922f8407dc37273a17eb69b66d95084cd.
- Purpose: Test Strategy.
- Authority: engineering guidance/navigation.
- Completeness: operational process/navigation improved without changing product scope.
- Operationality: linked procedures/templates and executable documentation checks.
- Consistency: unchanged task/decision/product states are the baseline; no feature acceptance imported.
- Traceability: existing source references preserved; engineering changes link owning workflow.
- Maintainability: single process responsibility with related links.
- Disposition: REVISE — independently approved engineering change.

### docs/specs/jelly_ai_design_v02/00_README.md

- Identity: main baseline blob; baseline SHA-256 1bde2470b4dd34cad9fd7acf2e05b288e0ff4950e866ff2fc14d4484a9c047d8.
- Purpose: Jelly AI — System Design v0.2.
- Authority: canonical subject source with existing approval scope.
- Completeness: retained baseline content; proposed semantics still require owner review.
- Operationality: load only relevant source; do not infer implementation from a design.
- Consistency: unchanged task/decision/product states are the baseline; no feature acceptance imported.
- Traceability: existing source references preserved; engineering changes link owning workflow.
- Maintainability: preserve source/history rather than duplicate or rewrite.
- Disposition: KEEP — outside engineering publication edits.

### docs/specs/jelly_ai_design_v02/01_PRODUCT_FOUNDATION.md

- Identity: main baseline blob; baseline SHA-256 0ba15540ba5d28fc582a8bb66f55786ab65df598c1fb22c2ac7254c752255415.
- Purpose: 01 — Product Foundation.
- Authority: canonical subject source with existing approval scope.
- Completeness: retained baseline content; proposed semantics still require owner review.
- Operationality: load only relevant source; do not infer implementation from a design.
- Consistency: unchanged task/decision/product states are the baseline; no feature acceptance imported.
- Traceability: existing source references preserved; engineering changes link owning workflow.
- Maintainability: preserve source/history rather than duplicate or rewrite.
- Disposition: KEEP — outside engineering publication edits.

### docs/specs/jelly_ai_design_v02/02_CHARACTER_BEHAVIOR.md

- Identity: main baseline blob; baseline SHA-256 5c4ed3388df4a5d01206c8dc8bd0ca7060521d585ce6abf344a45f575c5cfe4b.
- Purpose: 02 — Character & Behavior Specification.
- Authority: canonical subject source with existing approval scope.
- Completeness: retained baseline content; proposed semantics still require owner review.
- Operationality: load only relevant source; do not infer implementation from a design.
- Consistency: unchanged task/decision/product states are the baseline; no feature acceptance imported.
- Traceability: existing source references preserved; engineering changes link owning workflow.
- Maintainability: preserve source/history rather than duplicate or rewrite.
- Disposition: KEEP — outside engineering publication edits.

### docs/specs/jelly_ai_design_v02/03_DOMAIN_MODEL.md

- Identity: main baseline blob; baseline SHA-256 8ce1c3a1e565129ef34b49cb9de37f4d17753cd5dc356d0cd7dff64a0d199e64.
- Purpose: 03 — Domain Modeling & Business Rules.
- Authority: canonical subject source with existing approval scope.
- Completeness: retained baseline content; proposed semantics still require owner review.
- Operationality: load only relevant source; do not infer implementation from a design.
- Consistency: unchanged task/decision/product states are the baseline; no feature acceptance imported.
- Traceability: existing source references preserved; engineering changes link owning workflow.
- Maintainability: preserve source/history rather than duplicate or rewrite.
- Disposition: KEEP — outside engineering publication edits.

### docs/specs/jelly_ai_design_v02/04_SYSTEM_ARCHITECTURE.md

- Identity: main baseline blob; baseline SHA-256 447db053c8c61c19b8ac182d25787a0172033b88cd465255f8f82361c550dc13.
- Purpose: 04 — System Architecture.
- Authority: canonical subject source with existing approval scope.
- Completeness: retained baseline content; proposed semantics still require owner review.
- Operationality: load only relevant source; do not infer implementation from a design.
- Consistency: unchanged task/decision/product states are the baseline; no feature acceptance imported.
- Traceability: existing source references preserved; engineering changes link owning workflow.
- Maintainability: preserve source/history rather than duplicate or rewrite.
- Disposition: KEEP — outside engineering publication edits.

### docs/specs/jelly_ai_design_v02/05_MEMORY_ARCHITECTURE.md

- Identity: main baseline blob; baseline SHA-256 bbcdcfef59458e46d277ad3a9f115d340d3e0c007c721ba0a21655b1ce7b1378.
- Purpose: 05 — Memory Architecture.
- Authority: canonical subject source with existing approval scope.
- Completeness: retained baseline content; proposed semantics still require owner review.
- Operationality: load only relevant source; do not infer implementation from a design.
- Consistency: unchanged task/decision/product states are the baseline; no feature acceptance imported.
- Traceability: existing source references preserved; engineering changes link owning workflow.
- Maintainability: preserve source/history rather than duplicate or rewrite.
- Disposition: KEEP — outside engineering publication edits.

### docs/specs/jelly_ai_design_v02/06_CONTEXT_ENGINEERING.md

- Identity: main baseline blob; baseline SHA-256 f05e96e358485e9a39dfb1ed97f149c7e32faf0a4da987b773e555d98c9e032a.
- Purpose: 06 — Context Engineering.
- Authority: canonical subject source with existing approval scope.
- Completeness: retained baseline content; proposed semantics still require owner review.
- Operationality: load only relevant source; do not infer implementation from a design.
- Consistency: unchanged task/decision/product states are the baseline; no feature acceptance imported.
- Traceability: existing source references preserved; engineering changes link owning workflow.
- Maintainability: preserve source/history rather than duplicate or rewrite.
- Disposition: KEEP — outside engineering publication edits.

### docs/specs/jelly_ai_design_v02/07_DATA_ARCHITECTURE.md

- Identity: main baseline blob; baseline SHA-256 e4c559c175a54f56130bd23e8815f0f44adddfa6bb7458db3ddc0158bee026c9.
- Purpose: 07 — Data Architecture.
- Authority: canonical subject source with existing approval scope.
- Completeness: retained baseline content; proposed semantics still require owner review.
- Operationality: load only relevant source; do not infer implementation from a design.
- Consistency: unchanged task/decision/product states are the baseline; no feature acceptance imported.
- Traceability: existing source references preserved; engineering changes link owning workflow.
- Maintainability: preserve source/history rather than duplicate or rewrite.
- Disposition: KEEP — outside engineering publication edits.

### docs/specs/jelly_ai_design_v02/08_API_TOOL_CONTRACTS.md

- Identity: main baseline blob; baseline SHA-256 655a54315666c58d4a01133d29651e519e04ffca7979c81949cf31821f94bc62.
- Purpose: 08 — API & Tool Contracts.
- Authority: canonical subject source with existing approval scope.
- Completeness: retained baseline content; proposed semantics still require owner review.
- Operationality: load only relevant source; do not infer implementation from a design.
- Consistency: unchanged task/decision/product states are the baseline; no feature acceptance imported.
- Traceability: existing source references preserved; engineering changes link owning workflow.
- Maintainability: preserve source/history rather than duplicate or rewrite.
- Disposition: KEEP — outside engineering publication edits.

### docs/specs/jelly_ai_design_v02/09_SECURITY_RELIABILITY.md

- Identity: main baseline blob; baseline SHA-256 d514dc122b3a43229a1693ac1f6a86264f4edd868790391092adbc5e7a711d34.
- Purpose: 09 — Security & Reliability.
- Authority: canonical subject source with existing approval scope.
- Completeness: retained baseline content; proposed semantics still require owner review.
- Operationality: load only relevant source; do not infer implementation from a design.
- Consistency: unchanged task/decision/product states are the baseline; no feature acceptance imported.
- Traceability: existing source references preserved; engineering changes link owning workflow.
- Maintainability: preserve source/history rather than duplicate or rewrite.
- Disposition: KEEP — outside engineering publication edits.

### docs/specs/jelly_ai_design_v02/10_IMPLEMENTATION_PREPARATION.md

- Identity: main baseline blob; baseline SHA-256 ca434272897564d325e6ebfe7db0b31eb84429eea6b78bb2eb455813f8774829.
- Purpose: 10 — Implementation Preparation & Evaluation.
- Authority: canonical subject source with existing approval scope.
- Completeness: retained baseline content; proposed semantics still require owner review.
- Operationality: load only relevant source; do not infer implementation from a design.
- Consistency: unchanged task/decision/product states are the baseline; no feature acceptance imported.
- Traceability: existing source references preserved; engineering changes link owning workflow.
- Maintainability: preserve source/history rather than duplicate or rewrite.
- Disposition: KEEP — outside engineering publication edits.

### docs/tasks/S1-01_PRIVATE_AUTH_TIMELINE.md

- Identity: main baseline blob; baseline SHA-256 875016dc480f298cd5cefbe0662e39239ba3cc2121d98061d085b0e5aa246151.
- Purpose: S1-01 — Private owner authentication and one timeline.
- Authority: task/decision scope, not new approval.
- Completeness: retained baseline content; proposed semantics still require owner review.
- Operationality: load only relevant source; do not infer implementation from a design.
- Consistency: unchanged task/decision/product states are the baseline; no feature acceptance imported.
- Traceability: existing source references preserved; engineering changes link owning workflow.
- Maintainability: preserve source/history rather than duplicate or rewrite.
- Disposition: KEEP — outside engineering publication edits.

### docs/tasks/S1_DECISION_REGISTER.md

- Identity: main baseline blob; baseline SHA-256 ae09f814707f7c797f4314061376e3d0717a87f09d0049af782d16df945d0669.
- Purpose: Open decisions for S1.
- Authority: task/decision scope, not new approval.
- Completeness: retained baseline content; proposed semantics still require owner review.
- Operationality: load only relevant source; do not infer implementation from a design.
- Consistency: unchanged task/decision/product states are the baseline; no feature acceptance imported.
- Traceability: existing source references preserved; engineering changes link owning workflow.
- Maintainability: preserve source/history rather than duplicate or rewrite.
- Disposition: KEEP — outside engineering publication edits.

### docs/tasks/S1_WALKING_SKELETON.md

- Identity: main baseline blob; baseline SHA-256 1e666450175133b9171386b2a533edebc4b13de11d1224c9bc631c66f8fd6e05.
- Purpose: S1 Walking Skeleton plan.
- Authority: task/decision scope, not new approval.
- Completeness: retained baseline content; proposed semantics still require owner review.
- Operationality: load only relevant source; do not infer implementation from a design.
- Consistency: unchanged task/decision/product states are the baseline; no feature acceptance imported.
- Traceability: existing source references preserved; engineering changes link owning workflow.
- Maintainability: preserve source/history rather than duplicate or rewrite.
- Disposition: KEEP — outside engineering publication edits.

### docs/tasks/TASK_TEMPLATE.md

- Identity: main baseline blob; baseline SHA-256 15b1eeafcdb8764e708a81f33b1b9918f3e81a7a47ac2f24282aa78c7bd70793.
- Purpose: TASK-ID — Outcome.
- Authority: task/decision scope, not new approval.
- Completeness: operational process/navigation improved without changing product scope.
- Operationality: linked procedures/templates and executable documentation checks.
- Consistency: unchanged task/decision/product states are the baseline; no feature acceptance imported.
- Traceability: existing source references preserved; engineering changes link owning workflow.
- Maintainability: single process responsibility with related links.
- Disposition: REVISE — independently approved engineering change.

### docs/verification/S0.2_PROVIDER_CAPABILITIES.md

- Identity: main baseline blob; baseline SHA-256 8aae881620e70365887f42caa84681b72beaf649d4f0275a90a7486dda4b5586.
- Purpose: S0.2 — Provider capability verification.
- Authority: historical observations for original inputs.
- Completeness: retained baseline content; proposed semantics still require owner review.
- Operationality: load only relevant source; do not infer implementation from a design.
- Consistency: unchanged task/decision/product states are the baseline; no feature acceptance imported.
- Traceability: existing source references preserved; engineering changes link owning workflow.
- Maintainability: preserve source/history rather than duplicate or rewrite.
- Disposition: KEEP — outside engineering publication edits.

### docs/verification/S0.3_FOUNDATION_REVIEW.md

- Identity: main baseline blob; baseline SHA-256 fc1974fc46c1ed9a71cdba5de55542b76f606749ffd93120eb0a4a79cfe6ce0f.
- Purpose: S0.3 Foundation review — 2026-12-15.
- Authority: historical observations for original inputs.
- Completeness: retained baseline content; proposed semantics still require owner review.
- Operationality: load only relevant source; do not infer implementation from a design.
- Consistency: unchanged task/decision/product states are the baseline; no feature acceptance imported.
- Traceability: existing source references preserved; engineering changes link owning workflow.
- Maintainability: preserve source/history rather than duplicate or rewrite.
- Disposition: KEEP — outside engineering publication edits.

### tools/provider-probe/README.md

- Identity: main baseline blob; baseline SHA-256 c78657838bccd908872e4d38425e6dbf5bf8bbacab2976da9056f6631e5a2a82.
- Purpose: Provider protocol probe.
- Authority: engineering guidance/navigation.
- Completeness: retained baseline content; proposed semantics still require owner review.
- Operationality: load only relevant source; do not infer implementation from a design.
- Consistency: unchanged task/decision/product states are the baseline; no feature acceptance imported.
- Traceability: existing source references preserved; engineering changes link owning workflow.
- Maintainability: preserve source/history rather than duplicate or rewrite.
- Disposition: KEEP — outside engineering publication edits.

## J. Publication and handoff

Exact staged inventory/commit/remote SHA must be checked after verification. Explicit owner authorization permits staging only reviewed engineering files, commit message docs: publish engineering development system, and a normal push to the isolated documentation branch. No merge, PR, main push, release tag or force push. The original feature working tree remains untouched. Owner review follows publication; product approvals and operational pilot remain outstanding.
