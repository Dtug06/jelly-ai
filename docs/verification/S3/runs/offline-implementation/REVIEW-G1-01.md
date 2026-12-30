# Gate 1 independent review · HOLD

20 December 2026. Independent read-only reviewer agent gate1_review, separate context. Freeze ID is the SHA-256 of [the candidate manifest](CONTEXT_MANIFEST.yaml) at review time, FD82AB5313F922C9155A9F604E5CF2C4F55DB065F27D15876F6110444C8E33BB. Detached HEAD 55c11cb1e0e5043f8a17454258f642632a4d49ab.

The reviewer matched all 18 backend identities, the readiness manifest, 20 inherited identities including the status prefix, the current status and all 19 Surefire report hashes. The reviewer read the code and retained evidence without executing tests or accessing the network. The reviewer accepted the additive V18–V23 structure, migration comparison and injected rollback coverage. Independent final execution remains outstanding.

## Required corrections before gate 2

1. **Major, first-call accounting.** AttemptLifecycle.java lines 44–58, 120–125, 212–225 and 237–241. A denied publication can lose the observed UNKNOWN output length. A shorter KNOWN result can then reduce the original charge. Proof identity is minted during settlement and malformed known evidence can escape review. Demonstrate a two-byte response, cancellation and restart. Reject a one-byte proof, flag review and retain 14000. Apply a matching bound proof once without publication. Check duplicate and reused identities.
2. **Major, recovery and byte limits.** S3HoldTest and S3SettlementTest use cancellation instead of recovery. Exercise repeated recovery from fresh lifecycle instances after lease expiry before intent, after intent, after certified closure and after handoff. Expect charges 0, 14000, 0 and 14000 with no replay or remaining reservation. Extend S3RoundTest with 12001 input bytes and 2001 output bytes. Prevent excess input crossing and excess output publication.
3. **Medium, contention.** Existing allowance races use identical keys. Race distinct keys with 56000 left. Verify a single reservation, correct API precedence on the other request and accounting stability on replay.

Retain focused RED/GREEN and regression evidence. Submit the changed candidate for independent delta review. No downstream clearance.
