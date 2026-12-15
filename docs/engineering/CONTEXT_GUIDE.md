# Development Context Guide

Start at [AGENTS.md](../../AGENTS.md). Load approved specifications, accepted ADRs and open decisions, the active task, relevant code and tests, then status and verification evidence. Use [Implementation Status](../IMPLEMENTATION_STATUS.md) to find the active task. If none is Ready, work on preparation or unblock a decision.

| Information | Canonical owner |
|---|---|
| Product requirements and scope | [01 Product Foundation](../specs/jelly_ai_design_v02/01_PRODUCT_FOUNDATION.md) |
| Identity and behavior | [02 Character & Behavior](../specs/jelly_ai_design_v02/02_CHARACTER_BEHAVIOR.md) |
| Business rules and domain ownership | [03 Domain Model](../specs/jelly_ai_design_v02/03_DOMAIN_MODEL.md) |
| Architecture, memory and runtime context | [04 System Architecture](../specs/jelly_ai_design_v02/04_SYSTEM_ARCHITECTURE.md), [05 Memory Architecture](../specs/jelly_ai_design_v02/05_MEMORY_ARCHITECTURE.md), [06 Runtime Context](../specs/jelly_ai_design_v02/06_CONTEXT_ENGINEERING.md) |
| Data invariants and schema | [07 Data Architecture](../specs/jelly_ai_design_v02/07_DATA_ARCHITECTURE.md) |
| API and module contracts | [08 API and Tool Contracts](../specs/jelly_ai_design_v02/08_API_TOOL_CONTRACTS.md) |
| Security, privacy and recovery | [09 Security and Reliability](../specs/jelly_ai_design_v02/09_SECURITY_RELIABILITY.md) |
| Acceptance, traceability and release | [10 Implementation Preparation](../specs/jelly_ai_design_v02/10_IMPLEMENTATION_PREPARATION.md) |
| Decision status and architecture decisions | [v0.2 decision register](../specs/jelly_ai_design_v02/00_README.md) and [ADRs](../adr/) within accepted scope. The [S1 register](../tasks/S1_DECISION_REGISTER.md) tracks implications and approvals. |
| Progress and evidence | [Implementation Status](../IMPLEMENTATION_STATUS.md) indexes progress. Executable tests define checks and [verification records](../verification/) establish what ran and what passed. |

Loading order helps discovery. Each source has authority over its own subject. A task narrows scope within the approved spec. Source code shows current behavior. If authoritative sources conflict, stop the affected implementation, record the discrepancy, map effects across product rules, domain ownership, data, context, contracts and acceptance, and obtain an owner decision. Preserve unrelated progress.

## Load and refresh

1. Check Git branch, current revision or unborn HEAD, working tree and staged changes. Recheck the spec revision, ADR status and task status even when resuming from an earlier session.
2. Record the active ID, objective and outcome, PR/BR/CT/AT references, required decision statuses, dependencies, affected modules, available implementation and tests, data and security constraints and scope exclusions. Apply the [readiness gate](DEVELOPMENT_WORKFLOW.md).
3. Read the smallest relevant source/test set and expand along actual dependencies. Keep credentials, personal data and raw sensitive logs out of context. Use synthetic fixtures while the real-data gate is blocked.

## Handoff

Record spec and contract revisions, decision ID/status, current effective behavior, proposed change, affected rules/contracts/tasks, approval scope and evidence, and effective revision. Use Git SHA when available and `unborn HEAD` otherwise. Apply only approvals effective for the active task. When a canonical source or approval scope changes, recheck dependent tasks against the readiness gate before resuming implementation. Record approval in the existing register and synchronize affected canonical sources together.

Record task ID/status, important changes, test commands and outcomes, decisions, blockers, remaining scope, downstream dependencies and commit SHA if one exists. Reference the task, code and verification record from Implementation Status. Report blocked and unrun tests explicitly.
