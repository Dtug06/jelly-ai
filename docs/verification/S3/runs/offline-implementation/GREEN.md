# Initial admission

2026-12-20T09:22:50.0341766Z start, same baseline, readiness delta, unchanged test and guarded command as [RED](RED.md). Exit 0. Surefire 1 passed, zero skipped, failures or errors. New send held 56000 before worker and replay did not duplicate the hold.

SHA-256 at run

- ConversationStore.java D80B75874D8737653BB698676C19C867EBEDBC8F4DAA66BE92E636E04A136F16
- V18__offline_chat_hold.sql 211E442D29AF7C092FA21105DE5DE6E54444F9A3BE974097A1B2ACF171C653DB
- com.jellyai.S3AdmissionTest.txt 13CF833CD278ED5F32662CE6B9DB8EAA1FBA6D8B47B710A9500A2266E5059AEC

Gate 1 remains open. Worker reservation and settlement still use legacy logic. Do not enable offline processing pending integration and review.

## Queued cancellation

Same snapshot plus S3HoldTest.java ECD0C45ABD320A9884C479A0D41A302EF9048EF4A9A02BDCD36A72E1BF01060A. Both runs used `./backend/src/test/run-s1-04-postgres.ps1 -Tests 'S3HoldTest'` in separate guarded tmpfs fixtures.

- 2026-12-20T09:23:55.9718624Z RED exit 1, line 20 after cancellation expected 0 observed 56000. Surefire SHA-256 61288B95AD5ECEEF802E7B3E0817A98FEF7521E7701EC48FF93127493957304B.
- Added V19__close_queued_chat_hold.sql 94EEDA036A937260C8A455FBA72B694FC04F0C899AF8E2CF55084E3F1C037877. 2026-12-20T09:24:39.0288649Z GREEN exit 0, one passed, zero skipped. Surefire SHA-256 607E6E30C782F4F36F1E09F21D3E7D60C59C1CCA90B35CEDB9F1A05F746AB259. Duplicate cancellation preserved the next hold. RUNNING settlement still open.

## First worker admission

Same guarded S3HoldTest command, expanded test SHA-256 F9E2C9FE0D3F02CC1824FED54118B0E336C6803EB4F0777E14C169B67FF57E29.

- 2026-12-20T09:25:53.8042279Z RED exit 1 line 28 expected 56000 observed 70000. Report 29529E63E76BAA9CA8D84E73D9089B2B8964E55F5369AD3A304AD47A2075B51D.
- 2026-12-20T09:26:39.2283238Z GREEN exit 0 one passed zero skipped. Report 660383AE63A2B445698CC192919007D9BF7C7E619C81BB3EC861BB939979D1D7. V20 7B0BE0F4F950B207C0766D140DA7EC5410BC8F522818EE877E74A6684FBB3147 and AttemptLifecycle.java 72D6ADA3E6E2A7F1753D6C22DDC411D2E2D753416B979AAC2FBCA1173E4A318D.

Verified first reservation reuse and cancellation before binding (zero) versus after binding with pending state discarded (14000). Simulated process state loss using a fresh lifecycle. No real process crash or gateway crossing. Multi-slot accounting and durable proofs remain open.

## Allowance regression

Same production snapshot. Ran `./backend/src/test/run-s1-04-postgres.ps1 -Tests 'S3AllowanceTest'` at 2026-12-20T09:27:57.2222061Z and again with rollback coverage at 2026-12-20T09:28:26.8950786Z. Both exited 0 on disposable fixtures. Final test SHA-256 DD269F78B3A95005215632B2C4514EED0E544FFC941615CD1351F5051A879014. Surefire SHA-256 4275E55F1CC6BBCFA22AC88D810E10A73CFA9BA203E8F2113C10019C20DAD614, one pass with no skips. Existing behavior passed on first execution. No new RED claimed.

Store-level checks covered 8000/8001 ASCII characters, conflict before validation, 55999 remaining with terminal nonretryable failure and no work, 56000 remaining with concurrent same-key retry across separate stores, original replay while busy, and rollback after injected hold constraint violation followed by successful same-key acceptance. No simulated midnight or HTTP status check in this test.

## First call digest

Ran `./backend/src/test/run-s1-04-postgres.ps1 -Tests 'S3ProofTest'` twice in guarded disposable fixtures. Test SHA-256 18444ABB1BF0B74C56310895F79510D9ABC6420C349CDC5A1D43FABA01450DC2.

- 2026-12-20T09:29:38.0246395Z RED exit 1 line 36 expected 14000 observed 1597 for same-length different request. Report 80811DCA80D1BF138614EB252E9B688A4CC2A9E9FF2DDC8170E8A011E6A854BF.
- 2026-12-20T09:30:30.4918483Z GREEN exit 0 one passed zero skipped. Report C8A30B3277531CF9CA7A94A814BEE2389B0C331AED2B34118BE7F1271B814844. V21 B03D30AFDAEBCD6F8D6B64C7CA4EA73334A3D28CE233CE702A82E58C9D9DE54E and AttemptLifecycle 7E29482212E5D54B542DD28A2F446FD58110DA6AD2CA8D2AFC1A29D0DE507B71.

Synthetic FutureTask and fresh lifecycle instance. Wrong request flagged with charge retained. Matching late completion reduced charge once without publishing or reopening. This covers ordinal one only. Proof ID allocated locally on settlement. Multi-call proof identity and durable handoff fencing remain open.

## First call handoff

Expanded S3ProofTest 258AE225906F357692BE520F48DE900CA5DF6F9CE364F7CE7C82E5AE46391604, same guarded command.

- 2026-12-20T09:31:33.0651414Z RED exit 1 line 31 expected RUNNING after stale rejection, got FAILED. Report 74D49F32E3F1D54FF6593D081B790271AEAA7250D76BB86BF295E1533F75311D.
- 2026-12-20T09:32:23.4341578Z GREEN exit 0 one passed zero skipped. Report A25C716D9E6049C62ADAA71B39F75E48C185F1BC1AAB8671AE45BBA2C760E23D. V22 ED974B72F50C153F938D6CB97A1119A1D741EDA74DC1791A4E585D2E73736661 and AttemptLifecycle E3F17A70C7557204836D8CA008B24D9A64C2D6719B57FC930DD1189BA48EB038. Confirmed rejection before start persisted a certificate and prevented later start. Crossing timestamp denotes irrevocable authorization, not proof of provider receipt.
- 2026-12-20T09:32:52.2431598Z `./backend/src/test/run-s1-04-postgres.ps1 -Tests 'S104PostgresTest'` exit 0, 19 passed zero skipped. Report A8CB1F17F40151620BC30348695F4F6CBC218DC0D9A740CB0F888F712848F173. Interim regression only.
