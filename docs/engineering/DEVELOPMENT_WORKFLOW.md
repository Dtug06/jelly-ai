# Development Workflow

Purpose: actionable execution and quality gates. Scope/authority: engineering process, not product approval. Audience: agents, engineers and reviewers. Related: [context](CONTEXT_GUIDE.md), [specification](SPECIFICATION_ENGINEERING.md), [TDD](TDD_WORKFLOW.md), [tests](TEST_STRATEGY.md).

## Execution

SPECIFICATION → CONTEXT → TEST DESIGN → RED → GREEN → REFACTOR → REGRESSION → VERIFICATION → EVIDENCE.

Find the active task in Implementation Status; inspect Git and assemble context before selecting an increment. Apply the [TDD applicability matrix](TDD_WORKFLOW.md#applicability). Complete one meaningful behavior increment before starting the next dependency. Run affected tests per increment and required full-task regression at completion. Stop affected work on conflicting semantics, stale context, missing approval or unexplained workspace changes; continue independent authorized work. No implementation beyond the task boundary.

## Definition of Ready

Every gate requires a source/evidence reference or explicit N/A with reason. Missing semantics/approval keeps a task DRAFT. An unavailable prerequisite is BLOCKED; identify the dependency, not a fabricated product rule.

| Gate | Verifiable condition |
|---|---|
| Objective and scope | Observable outcome and explicit exclusions in task |
| References | Applicable PR/BR/CT/AT IDs exist and match behavior; engineering-only product references may be justified N/A |
| Decisions | Required approvals have provenance, effective revision and scope covering this behavior |
| Contracts/dependencies | Consumed/produced contracts identified; prerequisite evidence available |
| Ownership | Module/data owners, invariants and transaction boundaries identified where applicable |
| Acceptance | Given/When/Then or observable assertions include relevant failure paths |
| Test strategy | Layers, planned selectors/commands, fixtures and environment prerequisites named |
| Security/privacy | Data gate, authorization and secret handling sources identified |
| Ambiguity | No blocking question; nonblocking assumptions have rationale and resolution owner |
| Context | Context manifest FRESH; current Git state/snapshot checked |

READY does not authorize publication or override an explicit no-implementation instruction. Pending owner review is distinct from DONE and release readiness.

## Definition of Done

All applicable conditions must be evidenced: behavior-to-spec compliance mapping; required TDD increments or justified applicability exception; actual required tests and regression on the identified source snapshot; synchronized contracts/task/docs; no in-scope unresolved blocker; verification commands/selectors/environment/timestamps/results/limitations; updated status and complete handoff; boundary/diff checks for unintended changes. Test count, typecheck alone and a walkthrough cannot establish acceptance. Disclose owner-accepted process deviations without claiming missing test-first evidence.

Documentation-only uses semantic review and documentation tests; configuration uses validation/smoke; see TDD applicability. N/A never means unexecuted testing is PASS. Report specification coverage, implementation coverage, executed-test coverage and verified acceptance separately.

## Evidence vocabulary

Every executed record identifies assertion, command/selector, environment, timestamp, source snapshot/hash and actual result. Record infrastructure failures separately from business assertion failures.

| Status | Meaning and required evidence |
|---|---|
| PASS | Applicable assertion actually executed and met on named snapshot; retain result, not just test name/count |
| FAIL | Executed check did not meet expectation; retain output/cause. Setup failure is verification failure, never valid business RED |
| NOT RUN | No execution; reason and acceptance consequence required |
| BLOCKED | Unsatisfied prerequisite prevents progress/check; identify affected scope, blocker and unblock condition |
| SIMULATED PASS | Simulation met expectation; name simulated boundary and actual fixture result; not real integration proof |
| INHERITED EVIDENCE | Reference original result/snapshot and relevance; never current-snapshot PASS |
| PARTIAL | Enumerate verified subset and missing scenarios of the larger requirement |

Current PASS requires execution on current identified inputs. A prior manifest may support impact assessment, not relabel old acceptance. Freeze verification inputs before final commands and check hashes before/after. Keep generated evidence outside recursive input hashes with explicit exclusions; finalize/scan metadata too. Preserve original failures and explain meaningful reruns. Never overwrite historical evidence to claim a newer snapshot was tested.

## Handoff and publication

Use the [handoff template](templates/HANDOFF.md). Update status with the actual gate outcome and residual limitations. Record shared/pre-existing/new changes separately. Publish only with existing owner authorization; never infer commit/push/merge permission from DONE.

## Canonical task lifecycle

This section alone owns lifecycle vocabulary and permitted implementation transitions. Implementation, owner review and release are independent recorded axes. COMPLETE means implementation/verification complete, not accepted or released. Overall DONE is a derived conclusion only when implementation is COMPLETE, owner review ACCEPTED with approval provenance, and DoD has no blocker; release is not implied. RELEASED additionally requires a release evidence reference. Git merge and deployment are not inferred from implementation or review.

DRAFT lacks ready semantics/approvals; READY passes DoR; IN_PROGRESS executes; BLOCKED cannot progress due to a named prerequisite; COMPLETE has the required implementation/verification. Review states describe not submitted, awaiting owner, requested revisions or explicit acceptance. On requested revisions resume through IN_PROGRESS and verify again. A task may be complete before submission. No automatic approval or release occurs.

The following machine-readable policy is authoritative for values, combinations, defaults for legacy DRAFT-only records and transition edges; code consumes it rather than maintaining a second vocabulary. Repeated current records must agree on all axes. Review/release evidence authenticity and DoD completion require human review. Transition checks require a prior record; a static document cannot prove history.

<!-- lifecycle-policy -->
```json
{
  "implementation": [
    "DRAFT",
    "READY",
    "IN_PROGRESS",
    "BLOCKED",
    "COMPLETE"
  ],
  "review": [
    "NOT_REQUESTED",
    "PENDING",
    "CHANGES_REQUESTED",
    "ACCEPTED"
  ],
  "release": [
    "NOT_RELEASED",
    "RELEASED"
  ],
  "defaults": {
    "review": "NOT_REQUESTED",
    "release": "NOT_RELEASED"
  },
  "allowedReview": {
    "DRAFT": [
      "NOT_REQUESTED"
    ],
    "READY": [
      "NOT_REQUESTED"
    ],
    "IN_PROGRESS": [
      "NOT_REQUESTED",
      "CHANGES_REQUESTED"
    ],
    "BLOCKED": [
      "NOT_REQUESTED",
      "CHANGES_REQUESTED"
    ],
    "COMPLETE": [
      "NOT_REQUESTED",
      "PENDING",
      "CHANGES_REQUESTED",
      "ACCEPTED"
    ]
  },
  "transitions": {
    "DRAFT": [
      "READY",
      "BLOCKED"
    ],
    "READY": [
      "IN_PROGRESS",
      "BLOCKED",
      "DRAFT"
    ],
    "IN_PROGRESS": [
      "COMPLETE",
      "BLOCKED"
    ],
    "BLOCKED": [
      "DRAFT",
      "READY",
      "IN_PROGRESS"
    ],
    "COMPLETE": [
      "IN_PROGRESS"
    ]
  },
  "releaseRequires": {
    "implementation": "COMPLETE",
    "review": "ACCEPTED"
  }
}
```

### Task record storage

For future tasks use docs/verification/<TASK-ID>/ with CONTEXT_MANIFEST.yaml, CHANGE_IMPACT.md, TDD_INCREMENTS.md, HANDOFF.md and FINAL_VERIFICATION.md. Context, final verification and handoff are required. Change impact is conditional on requirements/decisions/contracts/dependency or structural effects; otherwise record N/A and reason in final verification. TDD_INCREMENTS.md is required for meaningful behavioral/security/validator increments; documentation-only/non-behavioral tasks may record justified N/A instead. One increment section per meaningful behavior is grouped in that task-level file. Extra sanitized fixtures/output artifacts are optional and linked, not mandatory per edit.

Actual context records identify revision/hash/working-tree delta and freshness; content references canonical sources instead of duplicating them. Never store secrets, personal content or sensitive logs. Existing S1-01 evidence stays in its original location. Never overwrite executed evidence: on a new snapshot preserve the prior record first under history/<snapshot-id>/ and link supersession, or create a distinct run directory under runs/<snapshot-id>/. Stable task-level records index the current revision and preserved history. Pilot remains separately authorized.
