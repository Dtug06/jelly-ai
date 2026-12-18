# S1-04 — Authorized Memory Recall & Restart Continuity

Implementation: COMPLETE
Owner review: ACCEPTED
Release: NOT_RELEASED
Owner approval evidence: [Scoped owner acceptance, 18 December 2026](../verification/S1-04/runs/owner-closure/OWNER_ACCEPTANCE.md)

Goal: after restart, the same authenticated owner continues the conversation using eligible recent USER Evidence and derived Memory. The deterministic mock must demonstrably receive both in its actual envelope. Preserve accepted S1-01–S1-03 behaviors. Baseline main `0e41711c7acc8cb6ea53742dfc3eba5c0d1e6ad8` ([PR #4](https://github.com/Dtug06/jelly-ai/pull/4)). [Effective R1–R4/M1–M3](S1-04_RECALL_DECISION_PACKET.md), [owner approval and exact-content condition](../verification/S1-04/OWNER_APPROVAL.md), [readiness and execution plan](../verification/S1-04/DEFINITION_OF_READY.md), [acceptance fixture declarations](fixtures/S1-04/scenarios.json).

Use Conversation for authenticated owner, message integrity, admission, lease and atomic completion; Evidence for purpose-bound USER provenance; Memory for current authorized block/root views; Context for fixed selection and packing; Gateway for a typed deterministic mock with no tools. No new public API, real data, provider, search service, generic policy engine, Vault/Core feature or production workflow. No staging, commit, push, merge, deployment or release. New V4 only; preserve V1–V3 bytes and legacy rows.

Trace: PR-03/05/06/07; BR-08/10/12/13/20/21/22/25; CT-01/02/03/06/07/08/09. AT-04/09/11/15/16/28 are partial wherever broader product cases are not exercised. No live or runtime PASS is implied by READY. Treat any material departure from the packet as a blocker; not a license to expand scope.

Current execution evidence: [single handoff](../verification/S1-04/HANDOFF.md), [runbook](../verification/S1-04/RUNBOOK.md) and [traceability](../verification/S1-04/TRACEABILITY.md). Owner review ACCEPTED; NOT_RELEASED. Readiness/approval records remain historical declarations.
