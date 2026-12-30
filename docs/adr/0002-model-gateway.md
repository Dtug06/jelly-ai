# ADR 0002 — Model Gateway

Status: Accepted within approved synthetic S1-02 offline mock scope; real adapter/tool-loop scope remains Proposed. Approval: [existing Decision Register](../tasks/S1_DECISION_REGISTER.md#effective-s1-02-decision-packet). Governing contracts: CT-02, CT-04, CT-05, CT-06, CT-07, CT-09 and BR-25.

## Proposed future adapter context (outside current mock implementation)

Expose a provider-neutral generation port for Conversation and Memory. A future ModelAPI.vn adapter would own HTTP, SSE, provider DTOs, usage mapping and normalization into text, tool proposal, terminal outcome or failure. Domain modules consume only the port. Provide a deterministic mock adapter for end-to-end and failure tests. Keep deadline and cancellation explicit. EOF after partial output is a failure and cannot produce a committed assistant result.

Configure endpoint and separate Conversation and Memory model IDs on the backend. Use gpt-6-sol as the development probe default for both, with independent overrides. Read credentials from backend environment or a secret store. Keep raw payloads and credentials out of frontend, source control and telemetry. Represent absent usage as unknown.

Memory validates schema, evidence, consent and version before any write. Conversation validates tool names, arguments, ownership and loop budget before dispatch. Tools execute only in backend application code. Provider DTOs and claims never authorize domain mutations. Cancellation closes local work, with upstream termination and billing unverified.

Use one adapter selected by configuration. A different model or endpoint requires explicit configuration. Automatic fallback and a multi-provider routing framework are outside scope. This keeps the initial implementation small while leaving transport replacement possible through the port.

Observed twice: text generation, SSE text and completion, one valid JSON Schema example, tool call with continuation, token fields and invalid-key rejection. Unverified: schema enforcement, streamed tools, cancellation, reliability under load, pricing and privacy. No capability has been established as unsupported.

## Effective synthetic S1-02 scope

Fixture discriminator kind is COMPLETE/FAILURE/CANCELLED; usage.kind is KNOWN with inputUnits/outputUnits or UNKNOWN with no count claim. Complete accepts a well-formed string (including empty finished text; no unapproved minimum output length); input blank rejection is a separate user-input rule.

One provider-neutral generate(request,absoluteDeadline,cancelSignal) returns a typed Complete{text,usage}, Failure{code,usage} or Cancelled{usage}; no provider DTO/domain mutation. Request carries bounded normalized identity/runtime/current-input context and zero tools. Usage is KNOWN with validated input/output mock units or UNKNOWN; unit is UTF8 byte, not real token. Mock scenarios deterministically cover complete success, error, partial EOF without finish, timeout, cancel and unexpected tool proposal (deny/fail, never execute). Output is not visible/persisted as assistant until final valid Complete and guarded finish commit. One invocation/attempt, zero automatic retry; explicit retry creates another attempt.

Current adapter selection is offline deterministic mock only, no endpoint/provider credentials required or live network. A future provider/tool-loop adapter remains replaceable through this port under separate owner capability/privacy/budget approval; no automatic fallback, no second orchestrator or state machine. Trusted Clock is context, not fabricated tool execution. Adapter neither authorizes recall nor writes Evidence/Conversation/usage records; application coordinates lineage/reservation/finish. Canonical numerical and quota semantics: [Context06](../specs/jelly_ai_design_v02/06_CONTEXT_ENGINEERING.md#approved-s1-02-context-and-mock-budget) and [Data07](../specs/jelly_ai_design_v02/07_DATA_ARCHITECTURE.md#approved-s1-02-additive-migration-outline).

Earlier provider observations above are historical/inherited capability evidence, not current runtime verification or approval for personal data. Mock wiring cannot establish provider reliability, cancellation billing, model token counts, persona quality or schema enforcement.

## Approved synthetic S1-03 Memory operation

The scoped Memory operation has a deterministic typed offline adapter and its own guarded accounting. It returns a plan or typed outcome and performs no domain writes. See [approved specification](../tasks/S1-03_DECISION_PACKET.md).

## S3 offline decision • 2026-12-19

[§12 A–C](../specs/jelly_ai_design_v02/12_S3_OFFLINE.md) extends CT-06 only for opted-in synthetic Conversation with scripted complete tool batches. Default one-call and Memory paths remain unchanged. Real adapters remain proposed.
