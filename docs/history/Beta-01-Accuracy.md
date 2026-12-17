# DoRe beta 01 · Accuracy report

14 December 2026 · Internal Android debug build · Local starting snapshot `a9b7eb0`

This build uses deterministic extraction, search, arithmetic and English templates. No AI model or remote answering service runs. The packaged manifest has no Internet permission. It still uses the SmartConvo name and package. Use synthetic data for testing because dedicated application-level storage encryption is pending.

## What changed

The original 18 engine tests passed. Three additional regression tests reproduced the earlier errors before the fixes. An additional test exposed a warranty calculation using a purchase date from another file. The combined working folder also received parallel edits to record selection, source scoping and conversation ordering. The results below are for that combined build.

| Input | Verified behavior |
|---|---|
| Two different rents in one file, in either order | Both values cited. No arithmetic on the conflict. |
| Rent followed by a question about an absent salary | Requests clarification or declines. No rent used. |
| Rent followed by “50% of that?” | Computes 9,000 from 18,000 with source and working. |
| Dental coverage followed by an accident restriction | Quotes the restriction and links its text, including across adjacent paragraphs. |
| Warranty plus unrelated purchase receipt | No expiry calculated in either import order. |
| Warranty and matching purchase in one record | Returns 15 January 2027 with both inputs. |
| Invalid reader span | Declines without rendering the invalid offsets. |

## Verification

48 engine tests and 4 Android app JVM tests passed with zero failures or skips. The APK assembled and its debug signature verified. The [12-case evaluation set](../engine/src/test/resources/accuracy.tsv) is included in the 48 engine tests. It expected 3 direct answers, 3 calculations, 2 conflicts, 2 missing results, 1 clarification and 1 unsupported request. Some examples intentionally overlap regression tests.

Run from the project root with JDK 17 and the Android SDK configured.

```sh
sh gradlew :engine:test :app:testDebugUnitTest :app:assembleDebug
```

To extend the evaluation set, add a tab-separated row. Separate input files with ` || `, turns with ` >> `, required source snippets with ` | ` and lines with literal `\n`. A dash skips the raw value check or requires no citations in the evidence column. Only the final turn is graded.

## Android 14 emulator check

Imported two synthetic text files with rents of 18000 and 21000. The initial debug build showed both values and their separate line citations under Entire library. That check also exposed a provisional selection during multi-file imports. After correcting it and adding a regression test, the rebuilt APK opened the source chooser on Send, retained the typed question, and returned 18000 with only DoReRent.txt line 1 after that source was chosen.

## Limits and next gate

English keyword rules look for up to two adjacent qualifying sentences within a page and section. They can miss distant exceptions, conditions before a claim or unfamiliar wording. The tests verify selected outcomes and proof, without measuring general accuracy. No physical phone performance measurements are available. The backend uses extracted text, so a citation does not establish original-page layout fidelity. The next gate is testing on representative material with independently annotated evidence and measuring performance on physical phones. No storage migration, cloud service or public deployment was performed.

## Phase 1 behavior and trade-offs

Ask selects the only available source automatically. With several sources, select one or explicitly choose Entire library. Switching starts a new conversation. Replacement, removal or import resets active context. Existing Merchant and Personal libraries remain separate.

The additional tests cover repeated names, same-page products, chapter switching, source isolation including near matches, removed revisions, uncertain PDF order, competing ranges, conflicting dates and queue resets. Scope is enforced before search. Calculations can decline valid connections across pages, tables or different sources. Fewer guesses can mean more clarifications. Coverage loss on real material remains unmeasured. Neither identical names nor different filenames establish identity. Record segmentation remains heuristic.

APK SHA-256 `519ce80e4a516f4ebef968b8a2645c790033abe1c86a40872b456a906d650825`
