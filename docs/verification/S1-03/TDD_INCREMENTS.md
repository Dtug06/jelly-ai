# S1-03 TDD receipts

[Limited exception](RED_EXCEPTION.md) applies only to pre-RED branches at 55b1ff17; no tests waived or RED reconstructed. New fixes have witnessed RED/GREEN source fingerprints. See the [single handoff](HANDOFF.md) for the full trace and actual limits.

| Phase | Exit | Source fingerprint |
|---|---:|---|
| deadline-late-green | 0 | e9b3945e71044e8a723397123eb201452bb44694f3e1778ac9e1fcb927117707 |
| deadline-late-red | 1 | c606bf497e2999f09ddb099b5babfde1436f5f973670f9c747f1515529882d49 |
| declared-oracle-verification | 0 | ed7a51c6c5361c8e9271821c404d6c4768449f088dc6534aea5e7b221c83294d |
| exhaustion-green | 0 | 6e065a2d8d0c40a6e135a4a4dd1224787269c862027a2042b97658275a5f193b |
| exhaustion-red | 1 | 46395f662cfe90f0165be6baa6351713661e5ac4a94af74ef1ad4e684553f344 |
| fence-cursor-correction-verification | 1 | 9e2ae4065c3888440743a7ae07fdcb360344113a5ac429b04dae08cac790b42e |
| final-boundary-green | 0 | 3d7d63d9650a9f0c878a65eebce0692f6c335697ada42113a51f7e9a9fc79a0c |
| final-boundary-red | 1 | 184dae7787a1697522e866f0efd8671715f2fc31631358c9e1b7b2e8156e2cad |
| final-projection-fairness-verification | 0 | ed7a51c6c5361c8e9271821c404d6c4768449f088dc6534aea5e7b221c83294d |
| fixture-file-green | 0 | b147ba23e254189076abae43b1e49df2dd26ece5dffe40a43c4064b29cfe7eef |
| fixture-file-red | 1 | 6962a190f047cec632b6ab5f958ff592cff54fe4f39c2a5b539d168774443004 |
| high-water-green | 0 | 1a68f95c09b398b413cdb06cffc3e40fabaa13eafb7ac16c6356977e6f18376e |
| high-water-red | 1 | c5ffeffb4459664446cbbf5faa4617fc2c983e9a086096dd350f964c3c7acb86 |
| job-source-identity-green | 0 | 81c82234f7c82acb2e9b56429b772a99ae886a81af875ff2bb8d56f4e7a4b662 |
| job-source-identity-red | 1 | a325f9821066d8232e62704301b7ddee3ce47d0730eccd4fb6f707ffab6bc3a4 |
| job-source-identity-red2 | 1 | 5a9827069bc48674598cf30aefcec7685341c73850156f156ac6edff85d3a941 |
| normal-entry-after-recovery | 1 | 1a68f95c09b398b413cdb06cffc3e40fabaa13eafb7ac16c6356977e6f18376e |
| normal-entry-initial | 1 | d53bee4f7fcf0219a44acc4ab843eda0819319d55662243c79fc1062ad52b378 |
| normal-entry-precision | 0 | 5530cba8c804593b0b8975ea0e1aafe49925e50ec70cc1430b41f1927693bc0b |
| review-durability-red | 1 | 7ec0639734d5afcae5aea3f1a84387cb5f0027e3aa78f4feb05bc24da1ca1234 |
| review-grounding-green | 0 | 6da7fe32489e21cd5778c172d4a8b62052dcca360d6c5d17fb544c75b4227b8a |
| review-grounding-red | 0 | ed7a51c6c5361c8e9271821c404d6c4768449f088dc6534aea5e7b221c83294d |
| review-grounding-red2 | 1 | c5fb073fafd5ca8edf5fe1e4618e8d80a576a36550cd0dacc4fd9a2c61d42e2a |
| review-support-green | 1 | d574d4a3bc4f10619a03f40976403f00b377175af61778c70e6f07537a3e086d |
| review-support-green2 | 0 | 8988c03bb578991e382d280517debd179d7fd7a87ad6a67ea8bb19036cb98bf2 |
| review-timers-green | 0 | 6da7fe32489e21cd5778c172d4a8b62052dcca360d6c5d17fb544c75b4227b8a |
| review-timers-red | 0 | ed7a51c6c5361c8e9271821c404d6c4768449f088dc6534aea5e7b221c83294d |
| review-timers-red2 | 1 | c5fb073fafd5ca8edf5fe1e4618e8d80a576a36550cd0dacc4fd9a2c61d42e2a |
| scheduler-isolation-green | 0 | 184dae7787a1697522e866f0efd8671715f2fc31631358c9e1b7b2e8156e2cad |
| scheduler-isolation-red | 1 | 38e445f85d0b8d4eba98dd935e68e7b413e57f7abf8bdc3a5d203d74103aae7b |
| timestamp-assertion-verification | 0 | 6962a190f047cec632b6ab5f958ff592cff54fe4f39c2a5b539d168774443004 |
| timestamp-precision-green | 0 | 5530cba8c804593b0b8975ea0e1aafe49925e50ec70cc1430b41f1927693bc0b |
| timestamp-precision-red | 1 | 11a194c21f70b80865c255b1297251b30f74e02e8e53e8667af1cbe35288d64f |

Compilation/setup failures and timezone assertion-format corrections are not business RED. Refactoring: shared fencing, dedicated bounded scheduling and explicit final decision guards; affected regressions and all final gates were rerun.
