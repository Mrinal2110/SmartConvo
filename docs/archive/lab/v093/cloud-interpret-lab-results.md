# DORE 0.9.3: cloud interpretation, first lab build

Built in a lab copy of `cloud/`. No git, no deployment, no production changes.

## What was built
- `smartcloud/interpret.py`: takes a redacted question and returns a structured plan. The plan has the operation, conditions (field, operator, placeholder), AND/OR logic, exclusions, measure, return fields, answer parts, aliases from the existing knowledge pack, search variants from the existing `expand.py`, required checks, word limit, source and confidence. It uses only words from the fixed lists of operations, operators and checks. It returns no code and no SQL.
- `smartcloud/minilm.py`: MiniLM on ONNX Runtime CPU, with one shared session. It matches questions to intents by meaning when the rules find no operation. If the model is missing, the rules run alone.
- `POST /v1/interpret` in `app.py`: reuses `require_app`, the `light` rate limit and `consent("question")`. It refuses any question that still holds raw values, emails, phone numbers, IDs or links (422 not_redacted). Nothing is stored or logged. There is a bounded in-memory cache, keyed by a hash.
- `tools/redact.py`: a lab reference for the phone's redactor ([AMOUNT_n], [NUM_n], [DATE_n], [PERCENT_n], [NAME_n], [ID_n]).
- Model: all-MiniLM-L6-v2 in a single-file ONNX, sha256 6796eab4…, which matches PyTorch to 1.5e-7.

## Results
- Backend tests: **110 passed, 0 failed** (the existing 67 plus 43 new). The one failure in the lab copy was a missing file path, not a code fault.
- Your example question gives your example plan: FILTER, salary GT [AMOUNT_1] AND incentive ABSENT, entity employee, checks COLUMN_MATCH / ALL_CONDITIONS / UNIT_MATCH. Checked over HTTP on a running server.
- On the 1,000 expansion questions, redacted first:
  - 0 were refused for leaking values.
  - Latency was p50 5.3 ms and p95 8.9 ms on CPU, with MiniLM on.
  - Process memory was about 405 MB.
  - Operations matched the question type: lookup→LOOKUP 300/350, arithmetic→SUM/DIFFERENCE/SCALE 200/200, comparison→COMPARE 100/150, rule→LOOKUP 100/100.
  - The 50 "count or duration" questions go to DURATION because of the template's wording.
  - Synthesis is the weak area: 83 of 200 fall back to SEARCH.

## Not yet done
- The phone side: Kotlin Redactor, CloudClient, PlanValidator and LocalPlanExecutor. Only that will show whether answers actually improve. Plan accuracy alone does not.
- The sealed 500 was not used.
