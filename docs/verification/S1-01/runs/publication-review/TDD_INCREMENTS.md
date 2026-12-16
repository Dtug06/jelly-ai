# Publication review increments

Authority: process applicability and observed evidence, not approval.

## R1 reconstruction integrity

Independent SHA-256 comparison failed against original inventory after Git checkout/apply (line-ending conversion), before correction. This is an operational preservation check, not business RED. Smallest fix: restore verified snapshot bytes. GREEN: all97 candidates match; independent reviewer compared36 application/history entries, zero mismatches. No application/test implementation or refactoring changed. Full regression on current publication source follows in FINAL_VERIFICATION.json.

## R2 context/navigation

Documentation-only: business RED N/A with semantic/link/hash verification. Fresh manifest identifies actual branch/base/current sources, owner approvals and allowed publication scope. Prior executed records are untouched. Existing validator behavior is not newly developed or claimed test-first here.

## Historical TDD deviation

See [preserved historical process record](../../TDD_INCREMENTS.md) and [original acceptance](../../../S1-01_IMPLEMENTATION.md). Missing original RED remains accepted deviation; no historical evidence recreated. Current regression proves present assertions only.
