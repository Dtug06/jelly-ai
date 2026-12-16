# Context Engineering

Purpose: assemble correct task context and transfer it safely. Scope/authority: engineering source discovery and freshness; product approvals remain with owner. Audience: agents/reviewers. Related: [workflow](DEVELOPMENT_WORKFLOW.md), [spec quality](SPECIFICATION_ENGINEERING.md), [manifest](templates/CONTEXT_MANIFEST.yaml).

## Authority by responsibility and scope

| Source | Owns | Does not establish |
|---|---|---|
| Product foundation | Intended product outcomes and exclusions | Implemented behavior |
| Domain/business rules | Business semantics and invariants | Approval of every proposed mechanism |
| Approved ADR/decision | Architecture within effective approval scope | Unrelated product/contract changes |
| API/module contracts | External/internal interface semantics | Different domain ownership |
| Data contracts | Persistence constraints and atomicity | Unapproved retention/product policy |
| Acceptance criteria | Observable outcomes | Execution proof |
| Task specification | Approved slice and executable plan | New product authority |
| Source and executable tests | Actual implemented behavior | Silent override of approved intent |
| Verification evidence | What actually ran on which snapshot | General product acceptance |
| Implementation Status | Navigation and progress | Owner approval |

Canonical index: [v0.2](../specs/jelly_ai_design_v02/00_README.md); subject sources 01 product, 02 identity, 03 domain, 04 architecture, 05 memory, 06 context, 07 data, 08 interfaces, 09 security, 10 acceptance. [ADRs](../adr/0001-foundation.md) and [existing S1 register](../tasks/S1_DECISION_REGISTER.md) carry scoped approval. Check each source's status; proposed text remains proposed. No global rank resolves every subject conflict.

## Assemble

1. Core: AGENTS, engineering standards/workflow, canonical index, Implementation Status, active task and Git state (branch/full HEAD/index/working/untracked/remote reference freshness).
2. Task-specific: objective; applicable PR/BR/CT/AT; approved decisions/ADRs with provenance; dependencies; affected modules/data owners/invariants; contracts; relevant source/tests; security/privacy; out-of-scope behavior. Expand along dependencies, not the entire repo.
3. Complete [context manifest](templates/CONTEXT_MANIFEST.yaml) with source paths and revisions/hashes instead of copied content. Record unavailable inputs explicitly. No credentials, raw private logs or personal content.
4. Evaluate [Ready](DEVELOPMENT_WORKFLOW.md#definition-of-ready); select the next dependency-safe increment only after the gate.

## Freshness and conflict

Refresh on changed canonical spec/decision/contract, dependency/module, security constraint or repository identity/delta. Compare loaded source hashes and Git state at resumption and before implementation/final verification. Unrelated changes require impact assessment, not automatic adoption. Mark affected context STALE; reassemble and recheck Ready before dependent work. Preserve independent progress.

A conflict record names exact paths/sections and revision/hash, subject/approval scopes, inconsistent statements, affected PR/BR/CT/AT, modules, persistence, tests and downstream tasks. Propose resolution; seek owner decision for product/contract/approval ambiguity. Code/tests cannot silently decide intended behavior. An existing uncommitted change must be preserved, not reset to simplify context.

## Handoff

Persist objective/status/revision, completed/pending work, changed/pre-existing/shared files, owner approvals, questions, exact commands/results/failures, debt and next action using [handoff](templates/HANDOFF.md). Conversation memory is supplementary. The next session reads sources and rechecks freshness; a stale handoff is not authorization.

## Actual task records

Use docs/verification/<TASK-ID>/CONTEXT_MANIFEST.yaml as the default actual manifest. Store accompanying impact, grouped increments, handoff and final verification according to [record storage](DEVELOPMENT_WORKFLOW.md#task-record-storage), which owns required/conditional/optional rules. Templates are shapes, not actual context. An actual manifest must name source revisions/hashes and working-tree delta; presence of fields is not proof of freshness. Preserve older executed records before advancing current pointers. Existing S1-01 artifacts are not relocated.
