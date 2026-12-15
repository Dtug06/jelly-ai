# ADR 0002 — Model Gateway

Status: Proposed for owner review. Scope: S1 with synthetic data. Governing contracts: CT-02, CT-04, CT-05, CT-06, CT-07, CT-09 and BR-25.

Expose a provider-neutral generation port for Conversation and Memory. A ModelAPI.vn adapter owns HTTP, SSE, provider DTOs, usage mapping and normalization into text, tool proposal, terminal outcome or failure. Domain modules consume only the port. Provide a deterministic mock adapter for end-to-end and failure tests. Keep deadline and cancellation explicit. EOF after partial output is a failure and cannot produce a committed assistant result.

Configure endpoint and separate Conversation and Memory model IDs on the backend. Use gpt-6-sol as the development probe default for both, with independent overrides. Read credentials from backend environment or a secret store. Keep raw payloads and credentials out of frontend, source control and telemetry. Represent absent usage as unknown.

Memory validates schema, evidence, consent and version before any write. Conversation validates tool names, arguments, ownership and loop budget before dispatch. Tools execute only in backend application code. Provider DTOs and claims never authorize domain mutations. Cancellation closes local work, with upstream termination and billing unverified.

Use one adapter selected by configuration. A different model or endpoint requires explicit configuration. Automatic fallback and a multi-provider routing framework are outside scope. This keeps the initial implementation small while leaving transport replacement possible through the port.

Observed twice: text generation, SSE text and completion, one valid JSON Schema example, tool call with continuation, token fields and invalid-key rejection. Unverified: schema enforcement, streamed tools, cancellation, reliability under load, pricing and privacy. No capability has been established as unsupported.
