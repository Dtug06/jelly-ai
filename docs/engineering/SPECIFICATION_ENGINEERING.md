# Specification Engineering

Purpose: turn approved intent into testable contracts and impact records. Scope/authority: engineering spec quality; canonical product semantics remain unchanged. Audience: agents, authors and reviewers. Related: [authority](CONTEXT_GUIDE.md), [task template](../tasks/TASK_TEMPLATE.md), [impact template](templates/CHANGE_IMPACT.md).

## Readiness and traceability

PR → BR → CT → AT → Task → Test Design → Executable Test → Implementation → Verification Evidence. Use actual canonical IDs, never invent or repurpose IDs. Engineering tasks may mark product IDs N/A with reason; references must not imply product approval. Keep four separate coverage views: specification scope, implementation present, tests executed and acceptance verified.

A ready spec defines objective/scope/exclusions, actors/preconditions, inputs/outputs, rules/invariants, normal/alternative/failure flows, state transitions, interface/data contracts, ownership, transactions/concurrency, security/privacy, observability, acceptance and dependencies as applicable. N/A needs rationale. Proposed alternatives are questions, not effective parallel specs. Effective behavior must have approval evidence/revision/scope in the existing decision register.

## Contract engineering

| Contract | Minimum testable content | Machine form when consumed |
|---|---|---|
| HTTP | Method/path, auth/CSRF, request/result/errors, precedence, retry/cache/idempotency/version semantics | Existing DTO + executable fixtures/contract tests; OpenAPI only with actual tooling consumer |
| Module | Owning service, inputs/outputs, authorization/invariants, transaction/error obligations | Types/public API + module tests |
| Database | Keys/FKs/checks, owner scope, uniqueness, atomicity/locking, migration/default/backfill/recovery | Flyway + actual PostgreSQL tests |
| Job/event | Durable lifecycle, claim/lease, replay, ordering, retry/deadline, terminal outcome | Typed records and controlled restart/concurrency fixtures |
| Provider | Transport mapping, normalization, completion/failure, deadlines/cancel, usage unknown, safe errors | Mock HTTP/adapter tests and provider-neutral types |
| LLM structured output | Shape, allowed refs/operations, ownership/policy/business validation and rejection | JSON Schema only if runtime/tests consume it; semantic rubric separately |

Do not create duplicate schemas or speculative contracts. Contract fixtures must verify producer/consumer at their real boundary. A proposed adapter/capability is not established by one successful model response.

## Change impact and approval

Before dependent edits, fill [impact](templates/CHANGE_IMPACT.md): exact old/new sources/revisions, PR/BR/CT/AT, contracts/modules/data, migration/default/backward compatibility, tests, downstream tasks, docs and owner approvals. Stop unresolved affected semantics. On approval synchronize canonical sources, existing register, task/fixtures and affected docs together; preserve historical evidence. Never silently change product behavior in a process refactor.
