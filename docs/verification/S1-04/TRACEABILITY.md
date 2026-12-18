# S1-04 approved scenario trace

This maps the unchanged [approved declarations](../../tasks/fixtures/S1-04/scenarios.json) to executable selectors. Mapping alone is not PASS; final results and narrower TDD receipts are in the [handoff](HANDOFF.md). No earlier RED exception is applied.

| Declaration / scope | Executed selector or normal-entry check |
|---|---|
| paired-restart / R4,M1–M3 | S1-04 HTTP/Edge runner: A/B UI sends, S1-03 A, paired and Vietnamese follow-ups after JVM restart; mock digest/kind/handle/count, exact lineage/history |
| independent-revoke-restart / R1,M1 | revokesOnlyOnePurposeDurablyWithoutReloadRestoringIt; authorizesEachPurposeWithoutReadingExpiredBodyAndRejectsIdentityDrift; HTTP separate revoke/restart controls |
| attestation-expiry / R1,M1 | attestsOnlyExactEligibleAuthorizedUtf8AndNeverBackfillsExpiredRoots; doesNotCreateAttestationIfRawAuthorizationExpiresDuringVerification; derivedAndValidationNeverReadExpiredRawAndIrrelevantCandidatesNeverReadBodies |
| negative-source-authorization / R1 | authorizesEachPurposeWithoutReadingExpiredBodyAndRejectsIdentityDrift; composesOldDerivedAndDistinctRecentBeforeLimitsWithCorrectionAndCurrentRootOmission; boundsCatalogAndRechecksRawUtcEqualityFutureAndCatalogDrift; HTTP foreign principal |
| recall-off-retry / R1,R3 | normalCompletionAndManualRetryKeepCurrentOnlyAndNeverRedispatchAfterRestart; HTTP recall-off/history and manual retry after enabling recall |
| relevance-before-limits / R2,M2 | composesOldDerivedAndDistinctRecentBeforeLimitsWithCorrectionAndCurrentRootOmission; physical body-read counter; RecallPackingTest stable ties/root preference/snippet dedup/caps |
| correction-current-root / R2,M2 | RecallCatalogTest exact whole patterns/Vietnamese/quoted controls; compose selector current-root omission and unrelated B |
| budget-byte-admission / R2,M2 | RecallPackingTest whole-item UTF-8 omit/continue, mandatory identity/time/input, exact bytes, two/lane and four total; RecallGatewayTest actual request |
| binding-exact-set / R3,M3 | normalAdmissionBindsExactEnvelopeAndOnlyAdmittedLineageWithoutPromptStorage; rejectsMissingAdditionalChangedOrUnboundFrozenLineageBeforeActualHandoff; rejectsSubstitutedSameSizeEnvelopeAndPreservesExactBindingOnRenewal; deniesChangedFrozenSetAtTerminalButSettlesKnownKeyedUsageExactlyOnce |
| temporal-policy-barriers / R3,M3 | rechecksTemporalLimitAfterFinalSqlAndCommitBeforeActualHandoff; rollsBackExpiredTerminalPublicationAndSettlesKnownUsageAfterLastWrite; sharedFenceAllowsRevocationDuringWaitAndPreventsStalePublicationWithKnownSettlement; existing S1-02 deadline/lease/recovery regressions |
| v4-and-regression / R1–R4 | additiveV4PreservesV3AndCreatesConstrainedRecallStorage; databaseBindingCannotPointAtAnotherAttemptReservation; compositeOwnershipPurposeAndMetadataConstraintsRollbackWithoutChangingVerifiedSource; all S1-01/02/03 gates |

PostgreSQL selectors belong to S104PostgresTest. Bridge checks are separately executed within the HTTP fixture, not counted as new product tests or as no-env Maven DB execution. Broader AT-04/09/11/15/16/28 remain partial for real data/providers, privacy/consent/restore, general semantic retrieval, Core/Vault, distributed/all-crash or production coverage.
