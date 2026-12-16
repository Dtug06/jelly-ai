# Publication candidate change impact

Purpose/scope: isolate reviewed S1-01 on current-main ancestry, retain original checkout and refresh current evidence. No new business behavior or contract.

- Before: original feature HEAD 5f5db436874c628341fceb60bc74ab9a4a3ac79c plus verified working tree. After base: origin/main e335b46ddbb3f8be8165527df5f778ef164154f2. Verified input patch SHA-256: 1e4b95a43d93d62827cae6ff2d7dba7ccfc86ac4f9784ef2372ad8f3ce1be53a.
- Recovery: original 97 candidate hashes, index SHA, full status and branch recorded externally in publication/ORIGINAL_PRESERVATION.json. Original checkout/index remain untouched. External before/after snapshot and complete reconciliation patch retained.
- Reconstruction: apply checked patch to current-main worktree, restore Windows-converted bytes from verified snapshot, compare all97 files. Fresh task/status pointers and run records are intentional differences; application, migrations, tests and historical verification stay identical to original.
- Authority: scoped D12/D13 approvals in existing task/register remain effective. Current owner request explicitly authorizes review, ordinary technical corrections, and stage/commit/push only after gates; no merge. No product decision changed.
- References: PR-01/02; BR-01/02/18; CT-01/09; CT-07 downstream. AT-05/06/22 remain PARTIAL.
- Ownership/transactions: unchanged Accounts/settings and Conversation/timeline; application provisioning coordinates the same transaction/advisory lock. Database/default/backfill/migration change N/A: no new behavior/schema.
- Downstream: S1-02 DRAFT and not implemented; no pilot import. Anonymous protected-mutation auth-before-CSRF dependency remains documented for S1-02.
- Verification: full candidate Maven, fixture, frontend, offline provider, actual PostgreSQL/HTTP/browser, docs, secret and boundary checks. No old PASS reused. Final source IDs and commands in current manifest/verification.
- Ready: scope/approvals/references/contracts/ownership/assertions/test environment/security boundaries known; no blocking ambiguity. Git normalization is explicitly checked against staged blobs at publication, never silently confused with raw-byte identity.
