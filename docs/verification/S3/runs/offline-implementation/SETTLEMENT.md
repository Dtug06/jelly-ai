# Gate 1 accounting recovery

Continues the V22 snapshot in [GREEN](GREEN.md). All runs used `./backend/src/test/run-s1-04-postgres.ps1 -Tests 'S3SettlementTest'` with separate guarded offline fixtures. Times are UTC starts on 2026-12-20. Hashes are SHA-256.

Initial S3SettlementTest ABB173CF471159186DB1894A683F65F583DB72C940EB32A700BB2AEBEF9AB400

- 09:34:27.758 RED exit 1, line 32 expected 17000 observed 14000. Report 85D3301F8F650A18EB9104DB5940DFD61B3A6C1365E5DF5017F58DA04DB6003E.
- 09:35:05.838 GREEN exit 0. AttemptLifecycle 2BCED9249995494C101135B1992E5D1F4FF2739BDE2CD3E52844A197928321CB. Report 73B7908130EE13B0C1FB273F37FB7260640AEBA3AE3D7D693B209B4F77D0F486.

Expanded S3SettlementTest 79A0C1CA3405B5994DC55527ED77D22C69A019F93557AA85A1F993C238260286

- 09:35:46.081 RED exit 1, line 38 stub declined the late correction. Report F736AD95944A43C6521ACCF08B7CBFC2EF7C1A025E6AAAE4ECA638231EA40791.
- 09:36:32.496 GREEN exit 0 one passed zero skipped. AttemptLifecycle 0B02157ACB2829CEE84BEF4818D24952D2956870FDB71D11C95BF28E19C66355. Report 78EF4E5C2FFD4FD9F0B061EEB1EA16D1E3BA50883733685AD593B14D8B2B0958.

The fixture inserts first usage and second intent directly after a synthetic first handoff. A fresh lifecycle cancels and charges 3000 + 14000. Late proof reduces the second charge to 4000 once. Duplicate inert, conflict flagged, no assistant message or reopening. This does not demonstrate orchestration, process crash, midnight or independent review.

## UTC rollover regression

Unchanged production snapshot. Same guarded S3SettlementTest command on 2026-12-20 at 09:38:03.148 UTC (rollover) and 09:38:37.881 UTC (rollover plus concurrent last allowance). Both exited 0. Final test 0E8C2C76A6A30510B516665ECC0881B9F463E76BC86890FD07DB0BA300FAE1F8 and Surefire report 06843E294AC6A30E82CB8CEB9A238C5C03381E32E9CD08F2B3394A80EF4DB1F8, one passed zero skipped.

Fixture-only JDBC search path supplies synthetic PostgreSQL time. Two same-key senders at 23:59:59 UTC shared one 56000 hold with 84000 already used. At midnight replay returned the original receipt without creating a new day. Worker admission used the old day. A fresh authorized retry reserved 56000 on the new day. The late correction moved the original day from 101000 to 91000 while the new day retained zero usage and the full hold. Second call still seeded directly. No wall clock changes.

## Continuation admission

Same guarded command on 2026-12-20, test 3D305991DADBF33663B0AC093BD184EC6FD29489084B33F2D65880E2B559E870. Replaced direct SQL seeding of first proof and second intent with lifecycle calls.

- 09:39:50.861 UTC RED exit 1 line 84, stub declined second start. Report 299D0289A999307F4831FF722DA7A6DEE73EAE537D114671696BC472DFB4DA83.
- 09:40:34.987 UTC GREEN exit 0 one pass zero skipped, AttemptLifecycle 09E5CCB6D452F2B1B8689A1E0F26CCBA3B348C2AB7FAC339BFA7AAD8D9036EFF. Report E9435528BBC8381E386A2E7FFC4E3F99E39CA9EB50A8C07916E26442F9209F1C.

Two synthetic FutureTasks, fabricated continuation envelope and proof, no tool orchestration. Verified second start, duplicate rejection, no start after cancellation and loss of local state, same midnight correction. Full typed result lineage and worker integration remain open.

## Four synthetic calls

Guarded `./backend/src/test/run-s1-04-postgres.ps1 -Tests 'S3RoundTest'` on 2026-12-20 with test 3FC1696A0597CB3626EEB3442176B55459914E49E0F576D90F20C0676004494A.

- 09:41:55.814 UTC RED exit 1 line 42 finalization stub returned false. Report 9AA5921164A176FB8E98CB1E7908E13936403D5B6334226B44ADB5C3186CC057.
- 09:42:56.119 UTC GREEN exit 0 one passed zero skipped. AttemptLifecycle FE01084367D11AE7A4FAE6BE5258DCAE74FF446601E85EDA9AF04FE2201AA2CD. Report 9D17DD3A4DB38F5AD0F919207995D4630ED711741C1BF01F42FCE8A15A9E09C6.

Synthetic FutureTasks and known usage only. Three continuation envelopes at 12000 bytes, final UTF-8 response at 2000 bytes, fifth call declined, four proofs, one final message despite duplicate completion, exact aggregate debit and no remaining hold. No worker or browser claim.

09:43:48.185 UTC same snapshot, guarded runner with `-Tests 'S3ProofTest'` exit 0 one passed zero skipped. Report 4F5357F59031EC9D1783C1B7C73C8DA7BD29E11D2B182A1BF49A6AFE07FC20BC.
