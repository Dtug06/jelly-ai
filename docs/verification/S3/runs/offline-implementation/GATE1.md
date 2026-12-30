# Gate 1 implementation checkpoint

## Claim and invalidation delta

2026-12-20 UTC, guarded `./backend/src/test/run-s1-04-postgres.ps1 -Tests 'S3FenceTest'`, test 60281D55D41FB42CFA8EAC4461BE12B53C3CA0AEF160E3976668E7AA7DA8D83E.

- 09:50:35.011 RED exit 1 line 49, finish returned true despite privacy invalidation. Report 549A67E66878376A3A3C63282FA59DE3B55C0A31789DDE86D8984B20BC5B3F5F.
- 09:51:16.258 GREEN exit 0 one pass zero skipped, AttemptLifecycle CD70071544FE2D6C9F47611AE990FC0AF0C60B78FA44BA06DF439CBDA4FC3B01. Report EBD4A69EA7E6115E2437A2B156ABE3635E19FB93BE0F7F59B005AE9BD79122F2.

Two lifecycle instances competed for one claim. Only the winner prepared work. Injected epoch advance before start prevented crossing with zero debit. A second attempt crossed a synthetic FutureTask before direct SQL privacy invalidation. Completion charged verified usage without publication. Direct state injection isolates each guard and does not test the journal recovery workflow.

## V23 delta after the seven-class run

2026-12-20 UTC, same guarded runner with `-Tests 'S3UnknownTest'`, test 6C9E1F5F80A189532050236CED67C9C200DBB5FCA6A47462786E13AB61C7F663.

- 09:47:47.406 RED exit 1 line 39 unknown usage prevented completion. Report 1E0677A36502542C55832800F0A8ADA6D3EA0D266E55AF1456AF566AE9CBCAE8.
- 09:48:26.006 GREEN exit 0 one pass zero skipped. Report C4F9BE0B2A8AFDF4501909C5545D2EFE8CEEEFDB34F2ECC47CA2B6A391F34B4F. V23__observed_output.sql E5DA11EE9C9A86B3946379485A568703BBDE6FBF248D4F32CCF13824A2016E0B and AttemptLifecycle.java 644229EBD57697792BCB01E7A44E560307D5450E0F3A69F94EEFC8202126C3CC.
- 09:48:52.719 same runner with `-Tests 'S3RoundTest'` exit 0 report 9612C847A7F06F3D1CFD5AEDA24DF09952156789176E0BA1719B58C66E4F3110.

Synthetic final response with unknown usage charged 14000 on top of proven first usage. Rejected one-byte proof against two observed UTF-8 bytes. Matching proof charged 3002 once without changing completed snapshot. Previous suite below is historical.

## V22 verification

Detached 55c11cb1e0e5043f8a17454258f642632a4d49ab plus [readiness delta](../offline-ready/CONTEXT_MANIFEST.yaml) and the backend files below. Local author verification, independent review pending. No downstream gate passed.

Ran `./backend/src/test/run-s1-04-postgres.ps1 -Tests '<class>'` separately for every selector below with free port preflight. Each had a fresh tmpfs fixture, one JUnit method passed, no failures, errors or skips. Exit 0. Report SHA-256 after UTC start.

```text
S3AdmissionTest 2026-12-20T09:45:36.1179800Z 0ACBE123F5BE6E8694247162333ECD8A12272528B114A0F759464F0082759830
S3AllowanceTest 2026-12-20T09:45:45.8022664Z 00C2C5FD5EAA758E65F3E00F637ABE05F96E9875A44E2B97ADB14A8E7907268E
S3HoldTest 2026-12-20T09:45:56.1574231Z A4375B383869E8B870A674D4356AB1DE0A2042B30E2AB08D2A6539896EE8FBAF
S3ProofTest 2026-12-20T09:46:06.1046513Z 86ACF3D89508753D07B2E6D3F9C2CCC554E0D41E1C0D44C195931B951F85C73A
S3SettlementTest 2026-12-20T09:46:16.1872809Z CC634A56D37F4B6702E60EC688871EC49988DF2AA01FFA649AD557EC6A6B3815
S3RoundTest 2026-12-20T09:46:26.0157145Z 31B66172B45440C2F2E6A963B5B52D5502F3E8DDC6127EF0C39D676CF95C4B39
S3MigrationTest 2026-12-20T09:46:35.8900772Z 2B72E4F706BC5947A19B6242A9B4E1D30C8ED7F899A994788D017FB26FDE8E44
```

## Source SHA-256

```text
AttemptLifecycle.java FE01084367D11AE7A4FAE6BE5258DCAE74FF446601E85EDA9AF04FE2201AA2CD
ConversationStore.java D80B75874D8737653BB698676C19C867EBEDBC8F4DAA66BE92E636E04A136F16
V18__offline_chat_hold.sql 211E442D29AF7C092FA21105DE5DE6E54444F9A3BE974097A1B2ACF171C653DB
V19__close_queued_chat_hold.sql 94EEDA036A937260C8A455FBA72B694FC04F0C899AF8E2CF55084E3F1C037877
V20__close_before_first_intent.sql 7B0BE0F4F950B207C0766D140DA7EC5410BC8F522818EE877E74A6684FBB3147
V21__offline_call_intent.sql B03D30AFDAEBCD6F8D6B64C7CA4EA73334A3D28CE233CE702A82E58C9D9DE54E
V22__offline_handoff.sql ED974B72F50C153F938D6CB97A1119A1D741EDA74DC1791A4E585D2E73736661
S3AdmissionTest.java 0024F21F5566CC7F5F54B6A8A3B7144F9935A234413577B0CF90BAD0AD355C25
S3AllowanceTest.java DD269F78B3A95005215632B2C4514EED0E544FFC941615CD1351F5051A879014
S3HoldTest.java F9E2C9FE0D3F02CC1824FED54118B0E336C6803EB4F0777E14C169B67FF57E29
S3MigrationTest.java 4A29A422672047A7D08ABDDDE7399F394F82EF7386D8753F326EADCCEAB596EB
S3ProofTest.java 258AE225906F357692BE520F48DE900CA5DF6F9CE364F7CE7C82E5AE46391604
S3RoundTest.java 3FC1696A0597CB3626EEB3442176B55459914E49E0F576D90F20C0676004494A
S3SettlementTest.java 3D305991DADBF33663B0AC093BD184EC6FD29489084B33F2D65880E2B559E870
run-s1-04-postgres.ps1 D80FC22AA5A99D102B46B7689D83F3CEFDE49CE00FC39DCFFEEE38CE0B068144
```

## Scope

Migration regression compared all public application tables on the populated V17 fixture using bidirectional EXCEPT ALL over JSONB rows. Verified V22 validation, zero migrations on repeat, preserved legacy cancellation and quota, and installed into a separate empty schema. Initial run 2026-12-20T09:44:59.9169379Z passed, report B5D484A8892AB9D2D82618C98898126BF05DDE54A4B009838206AF610AAA09DF.

See [first RED](RED.md), [admission](GREEN.md) and [settlement](SETTLEMENT.md) for coverage and simulation limits. Fixtures use synthetic inputs and FutureTasks. No live work. This checkpoint does not cover typed tool orchestration, final regression or independent reproduction. Review database constraints, accounting, stale claims and policy fencing before relying on this implementation.
