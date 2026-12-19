# S2 verification and handoff

The [task](../../tasks/S2_MEMORY_INTEGRITY.md) covers six slices on base cc4cf8cb140acec988a48cb3f844082edf5aa1d6. The SHA-256 of the accepted private manifest is 693487b16155c814b95b6815cfc08e7a0824d2ddce09cdcc1bcbaaecfa85d0be for 132 backend and frontend inputs. Git normalizes line endings. The branch includes the synthetic policy fixture and approved specifications. Raw logs, private environment paths, message references, machine receipts and archives stay local.

| Scope | Evidence |
| --- | --- |
| R1 authorization and atomic lineage | PolicyConsentTest and AtomicLineageTest passed, including scope, safe labels and mixed-owner rollback. |
| R2 synthesis and manual protection | DerivedSupportTest, ExplicitMemoryTest and CancelledUpgradeTest passed, including conservative recovery through V14. |
| R3 privacy | PrivacyRestoreTest passed 40 cases including child halt after commit before acknowledgement and older database restore. V1 through V4 match the parent. EDIT_RESTRICTED confirms suppression only. |
| Final corrections | OwnerReferenceChainTest and the S2 Edge driver verified terminal job handling, intentional re-share, generic inaccessible preview errors and stale conflicts. Four positive and ten empty mock admissions matched durable digests and exact expected direct support. The prior stale job's specific cause is unknown. |
| Regression | Eleven PostgreSQL 17.7 suites passed 228 cases. Offline Maven verify, frontend dependency inspection, lint and build passed. Node passed 123 tests plus the separate browser case in a Git checkout. S1-01 through S1-04 HTTP and Edge flows passed after one integrated retry. Gitleaks 8.30.0 found no leaks in the candidate scan. |

The first same-owner concurrency run observed one nonzero exit. The complete retry passed. G1 held both JVMs at the database lock in each of three further pairs on fresh owner graphs. All six exited successfully and each pair left one account, settings row and timeline. The original cause is unknown. The isolated executable passed restart, health and authenticated smoke checks.

Reproduce from a Git checkout using the guarded runners in backend/src/test with a fresh disposable PostgreSQL 17.7 fixture, local dependencies and loopback Edge. Run the S1-04 acceptance runner with -MemoryControls for the S2 product chain. Do not point verification at a persistent database. Independent review closed R1 through R3, F1 through F3 and G1. [Owner acceptance](runs/owner-closure/OWNER_ACCEPTANCE.md) is limited to synthetic/mock use.
