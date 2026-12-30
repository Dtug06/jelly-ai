# Gate 1 delta 01

[Independent HOLD](REVIEW-G1-01.md). Same detached baseline and [inherited context](CONTEXT_MANIFEST.yaml), backend snapshot superseded below. No downstream clearance yet.

2026-12-20 UTC starts. Commands use `./backend/src/test/run-s1-04-postgres.ps1 -Tests '<selector>'` on separate guarded fixtures. SHA-256 refers to Surefire report unless otherwise stated.

- 10:14:40 S3FirstProofTest RED line 30 expected 14000 observed 1596. Report C4DE748D6890DECCE4664DCE294AA399C3B00FE282B42F491CDB9239E46959ED. Test 6D02CFD619DACD151F8CA5ABC7530177A6B901FBB9FA4CFF75E7474B62C91AF2.
- 10:15:30 same selector GREEN. Report F182DA962F7392EFD2C2C17276A8F5DED42473F18D40D218A23F9BD53085B00F. AttemptLifecycle 1F2391D7097D193B9C423A2072F817858EEC0C99EE4A90BF87BD03971DF5211B. Gateway usage supplies proof identity.
- 10:16:10 expanded S3FirstProofTest RED line 51 expected one persisted proof observed two. Report 5F733D455A53F63276A4A4CA3CA8DDB938DF6D3DD550CC680677C9F122D924F8.
- 10:16:45 S3FirstProofTest,S3ProofTest,S3FenceTest GREEN three passed. First proof report A8D658A1739A8C99E7E95208C1FE0BB474D808D2BCDA14FE7B224AE0BF5B8D8C. AttemptLifecycle 8AFAF1DFF131B585843AA562A1FB15ABC7A0926424CC44F3552AC4744242553F.
- 10:17:56 S3RecoveryTest,S3AllowanceTest passed on first run. Simulated restart via new lifecycle after 31 seconds, repeated recovery and no replay. Distinct send keys raced at last allowance.
- 10:18:41 S3RoundTest RED line 67 output 2001 left RUNNING. Report D6FED622FEEA466C5B2007C96DEEF82C932E6E108F5DB25604E89529E61BF732.
- 10:19:12 S3RoundTest GREEN. Input 12001 prevented start. Output 2001 failed with no new publication and conservative debit.

## Backend SHA-256

```
backend/src/main/java/com/jellyai/conversation/AttemptLifecycle.java EEF2095530C8330204016737A19BDEF8AD88B2E5708C189807A8321AE84E1AB4
backend/src/main/java/com/jellyai/conversation/ConversationStore.java D80B75874D8737653BB698676C19C867EBEDBC8F4DAA66BE92E636E04A136F16
backend/src/main/java/com/jellyai/gateway/ModelGateway.java BA37B3C51104F05E626078AAA43349D129AEE16B5EA280CB95686F7BD01781D2
backend/src/main/resources/db/migration/V18__offline_chat_hold.sql 211E442D29AF7C092FA21105DE5DE6E54444F9A3BE974097A1B2ACF171C653DB
backend/src/main/resources/db/migration/V19__close_queued_chat_hold.sql 94EEDA036A937260C8A455FBA72B694FC04F0C899AF8E2CF55084E3F1C037877
backend/src/main/resources/db/migration/V20__close_before_first_intent.sql 7B0BE0F4F950B207C0766D140DA7EC5410BC8F522818EE877E74A6684FBB3147
backend/src/main/resources/db/migration/V21__offline_call_intent.sql B03D30AFDAEBCD6F8D6B64C7CA4EA73334A3D28CE233CE702A82E58C9D9DE54E
backend/src/main/resources/db/migration/V22__offline_handoff.sql ED974B72F50C153F938D6CB97A1119A1D741EDA74DC1791A4E585D2E73736661
backend/src/main/resources/db/migration/V23__observed_output.sql E5DA11EE9C9A86B3946379485A568703BBDE6FBF248D4F32CCF13824A2016E0B
backend/src/test/java/com/jellyai/S3AdmissionTest.java 0024F21F5566CC7F5F54B6A8A3B7144F9935A234413577B0CF90BAD0AD355C25
backend/src/test/java/com/jellyai/S3AllowanceTest.java A54C643ABB035ED63A697DAD801075E4B8C73830EA562833D3CFBED7EFC06026
backend/src/test/java/com/jellyai/S3FenceTest.java 60281D55D41FB42CFA8EAC4461BE12B53C3CA0AEF160E3976668E7AA7DA8D83E
backend/src/test/java/com/jellyai/S3FirstProofTest.java ADC1A25E381AEF6EB76DA22DD410E26D571608DA34CC49D9BEA000FA562422BC
backend/src/test/java/com/jellyai/S3HoldTest.java F9E2C9FE0D3F02CC1824FED54118B0E336C6803EB4F0777E14C169B67FF57E29
backend/src/test/java/com/jellyai/S3MigrationTest.java 4A29A422672047A7D08ABDDDE7399F394F82EF7386D8753F326EADCCEAB596EB
backend/src/test/java/com/jellyai/S3ProofTest.java 258AE225906F357692BE520F48DE900CA5DF6F9CE364F7CE7C82E5AE46391604
backend/src/test/java/com/jellyai/S3RecoveryTest.java 09B3A95649674A1431BD9041DC364D1B16D8EE109EAD40497A62DEDCDD7B1578
backend/src/test/java/com/jellyai/S3RoundTest.java F9D6617EE25CE37E3A5A98F723462A9136C22C34F1B4F68B2AB65C57AADA0974
backend/src/test/java/com/jellyai/S3SettlementTest.java 3D305991DADBF33663B0AC093BD184EC6FD29489084B33F2D65880E2B559E870
backend/src/test/java/com/jellyai/S3UnknownTest.java 6C9E1F5F80A189532050236CED67C9C200DBB5FCA6A47462786E13AB61C7F663
backend/src/test/run-s1-04-postgres.ps1 8336C822053DB71C6463FCB9EDE5F6C7348FFFB6B257CA686D224AB54FEE5319
```
