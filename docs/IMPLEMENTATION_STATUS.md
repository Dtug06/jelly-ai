# Implementation status

- **Engineering documentation:** Process/templates and documentation validator are available; [publishing report](verification/ENGINEERING_REFACTOR_REPORT.md) records the isolated main-based scope. This does not implement or approve S1 tasks. Existing task/decision status below remains the baseline; operational pilot approval is separate.

- **Active implementation task:** None. [S1-01](tasks/S1-01_PRIVATE_AUTH_TIMELINE.md) is the recommended first task and remains DRAFT pending D12/D13. See the [walking skeleton](tasks/S1_WALKING_SKELETON.md) and [decision register](tasks/S1_DECISION_REGISTER.md) for dependencies.
- **Development System:** Documentation prepared. Start with [AGENTS.md](../AGENTS.md) and follow the [workflow](engineering/DEVELOPMENT_WORKFLOW.md). No S1 behavior or acceptance tests were implemented in this documentation batch.
- **Data gate:** Synthetic development and mock provider allowed. Real personal data BLOCKED. See [foundation evidence](verification/S0.3_FOUNDATION_REVIEW.md) and [provider evidence](verification/S0.2_PROVIDER_CAPABILITIES.md).
- **Handoff:** Recheck S1-01 readiness after owner decisions. Baseline normalization records proposals for Evidence ownership, attempt lifecycle and delivery, and policy boundaries in the existing [decision register](tasks/S1_DECISION_REGISTER.md). Use the repository history to identify the initial baseline revision.
- **Initial baseline verification (2026-12-15):** Docker Engine 29.7.2 and Compose config verified. Existing PostgreSQL 17.7 container healthy on loopback port 55432. Backend connected and Flyway history contained zero entries. Backend and Vite proxy health both returned UP, and a non-health route returned 403. Maven Wrapper verify passed two security tests. Frontend typecheck, lint and build passed with one Fast Refresh warning. Nine offline probe parser tests passed and 19 simulated reliability fixtures passed. Inventory includes nine backend files. Clean-checkout and remote verification are separate from these workspace results.

- **Verification index:** [S0.3 foundation and simulated reliability](verification/S0.3_FOUNDATION_REVIEW.md) · [S0.2 live provider observations](verification/S0.2_PROVIDER_CAPABILITIES.md). Run the offline probe regression as documented in the [probe README](../tools/provider-probe/README.md).

<details>
<summary>Historical implementation status snapshots</summary>

S0.3 reviewed the foundation and reproduced the gpt-6-sol synthetic happy path. Independent reliability fixtures passed, with production transport behavior still untested. The foundation is ready for synthetic S1 after review of the applicable proposed decisions. Real personal data remains blocked. See `verification/S0.3_FOUNDATION_REVIEW.md`, ADR 0002 and the S1 plan and decision register. S1 implementation has not started.

Latest S0.2 probe of ModelAPI.vn `gpt-6-sol` succeeded for basic generation, incremental streaming, one structured JSON example and one tool call with continuation. Failure scenarios, schema enforcement, token accounting accuracy and provider privacy remain unverified. Details are recorded in `verification/S0.2_PROVIDER_CAPABILITIES.md`.

S0.1 technical scaffolding has been verified locally. No product domain behavior, authentication, chat, memory, external tools or AI provider integration is implemented. The v0.2 design is a draft pending owner review; proposed decisions are not implemented facts.

S0.2: Compose and examples now default to local port 55432; PostgreSQL is healthy, existing Flyway history remains empty, direct and proxied health return UP, and a non-health endpoint returns 403. `mvnw verify` passed two security tests; frontend typecheck, build and lint passed (one Fast Refresh warning). Vite 8.4.3 and typescript-eslint 8.76.0 replace versions flagged by npm audit; the resulting audit reported zero vulnerabilities. ESLint 9.39.1 remains an unsupported-version technical debt item. No domain schema was added.

On 2026-12-15, Gitleaks 8.30.0 scanned all 37 tracked-or-unignored candidate files from a read-only copy with network disabled and found no matches; the index contained no staged files. No real `.env` file was present, and `.env` variants are ignored. The checked-in password is an explicitly labeled local example. This is a static scan, not proof that no secret exists. The resolved Maven tree was checked against OSV for 127 package entries with no advisory matches returned. PostgreSQL 17.7 is behind current PostgreSQL 17 patch releases; schedule a tested patch update without recreating the existing volume.

The owner-selected ModelAPI.vn `gpt-6.2-sol` was probed with synthetic requests. Basic generation, native schema and tool calls timed out; a stream ended without content. A subsequent `deepseek-v4-flash` probe returned 503 for all four capability requests. The latest `deepseek-v4.1-flash` probe returned 401 for chat requests using the environment key; `/v1/models` returned 200 and listed the model. A matching PowerShell streaming request also returned 401. The owner reports a separate interactive CMD test succeeds with the same key and model; the discrepancy remains unresolved. Privacy terms remain unknown. See `verification/S0.2_PROVIDER_CAPABILITIES.md` for details. Provider and privacy gates remain open; S1 has not started.

</details>
