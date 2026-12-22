# Follow-up diagnostic (36), natural run

Arms run: **A** = original 0.9.2, **B** = current lab engine (slice 2). Keyword mode, no models. Controlled replay was **not run**: the harness cannot seed an assistant turn faithfully, so it is marked untested. A and B gave **identical output on all 36 rows**.

| id | skill | follow-up | opening ok | B response | verdict | issue / earliest failing stage |
|---|---|---|---|---|---|---|
| P01A | elaborate | Elaborate. | yes | The ceiling scatters the light deeper into the room. The lower part of the window still gives a view outside. | PASS |  |
| P01B | simplify | Explain more easier? | yes | I couldn't find that in your documents. | FAIL | unnecessary refusal; follow-up intent not recognised |
| P01C | shorten | In one short line, what does it do? | yes | I couldn't find that in your documents. | FAIL | unnecessary refusal; follow-up intent not recognised |
| P02A | elaborate | Can you elaborate on that? | yes | The stall remains closed until the check is complete. The gate clerk verifies the badge against the register. | PASS |  |
| P02B | simplify | Simplify it. | yes | Provisional admission permits entry pending verification of the vendor's identity. | FAIL | repeated: same sentence, not simpler |
| P02C | shorten | What's the gist in ten words or less? | yes | I couldn't find that in your documents. | FAIL | unnecessary refusal; follow-up intent not recognised |
| P03A | elaborate | What else in the study might explain it? | yes | I couldn't find anything about education in your documents. | FAIL | unnecessary refusal; follow-up intent not recognised |
| P03B | simplify | Can you explain that in easier words? | yes | I couldn't find that in your documents. | FAIL | unnecessary refusal; follow-up intent not recognised |
| P03C | shorten | Give me the short version. | yes | I couldn't find that in your documents. | FAIL | unnecessary refusal; follow-up intent not recognised |
| P04A | elaborate | Tell me more about how that works. | no | I couldn't find that in your documents. | FAIL | unnecessary refusal; opening failed: question understanding / retrieval: question words differ from the document (vocabulary mismatch) |
| P04B | simplify | Say that in plain English, including the exception. | no | I couldn't find that in your documents. | FAIL | unnecessary refusal; opening failed: question understanding / retrieval: question words differ from the document (vocabulary mismatch) |
| P04C | shorten | Sum it up in one sentence with the exception. | no | I couldn't find that in your documents. | FAIL | unnecessary refusal; opening failed: question understanding / retrieval: question words differ from the document (vocabulary mismatch) |
| P05A | elaborate | How does that exception work? | no | I couldn't find that in your documents. | FAIL | unnecessary refusal; opening failed: question understanding / retrieval: question words differ from the document (vocabulary mismatch) |
| P05B | simplify | Can you make this easier to understand? | no | I couldn't find that in your documents. | FAIL | unnecessary refusal; opening failed: question understanding / retrieval: question words differ from the document (vocabulary mismatch) |
| P05C | shorten | Just the rule in one short sentence, please. | no | I couldn't find that in your documents. | FAIL | unnecessary refusal; opening failed: question understanding / retrieval: question words differ from the document (vocabulary mismatch) |
| P06A | elaborate | Why might that happen? Explain a bit more. | no | I couldn't find that in your documents. | FAIL | unnecessary refusal; opening failed: question understanding / retrieval: question words differ from the document (vocabulary mismatch) |
| P06B | simplify | I don't get it. Explain it like I'm ten. | no | I couldn't find that in your documents. | FAIL | unnecessary refusal; opening failed: question understanding / retrieval: question words differ from the document (vocabulary mismatch) |
| P06C | shorten | Can you put that in a single short line? | no | I couldn't find that in your documents. | FAIL | unnecessary refusal; opening failed: question understanding / retrieval: question words differ from the document (vocabulary mismatch) |
| P07A | elaborate | More details, please. | no | I couldn't find that in your documents. | FAIL | unnecessary refusal; opening failed: question understanding / retrieval: question words differ from the document (vocabulary mismatch) |
| P07B | simplify | Explain it simply without leaving out the fee. | no | I couldn't find that in your documents. | FAIL | unnecessary refusal; opening failed: question understanding / retrieval: question words differ from the document (vocabulary mismatch) |
| P07C | shorten | Summarize the refund rule in 12 words. | no | I couldn't find that in your documents. | FAIL | unnecessary refusal; opening failed: question understanding / retrieval: question words differ from the document (vocabulary mismatch) |
| P08A | elaborate | Elaborate on what that covers. | no | I couldn't find anything about warranty in your documents. | FAIL | unnecessary refusal; opening failed: question understanding / retrieval: question words differ from the document (vocabulary mismatch) |
| P08B | simplify | What does that mean in everyday language? | no | I couldn't find that in your documents. | FAIL | unnecessary refusal; opening failed: question understanding / retrieval: question words differ from the document (vocabulary mismatch) |
| P08C | shorten | Shorter, please. | no | I couldn't find that in your documents. | FAIL | unnecessary refusal; opening failed: question understanding / retrieval: question words differ from the document (vocabulary mismatch) |
| P09A | elaborate | Explain further, especially ties and missing marks. | no | A tie leaves the common mark unchanged. | FAIL | dropped condition: only the tie rule; missing "incomplete, not zero"; opening failed |
| P09B | simplify | Can u make it simple? | no | I couldn't find that in your documents. | FAIL | unnecessary refusal; opening failed: question understanding / retrieval: question words differ from the document (vocabulary mismatch) |
| P09C | shorten | Give me the main point in under ten words. | no | I couldn't find that in your documents. | FAIL | unnecessary refusal; opening failed: question understanding / retrieval: question words differ from the document (vocabulary mismatch) |
| P10A | elaborate | Can you give me an example from the guide? | yes | I couldn't find that in your documents. | FAIL | unnecessary refusal; follow-up intent not recognised |
| P10B | simplify | What does that mean in simpler terms? | yes | I couldn't find that in your documents. | FAIL | unnecessary refusal; follow-up intent not recognised |
| P10C | shorten | Summarise the definition in one sentence. | yes | I couldn't find that in your documents. | FAIL | unnecessary refusal; follow-up intent not recognised |
| P11A | elaborate | Please expand on this with details from the archive. | yes | If the reader loses the pass, the archive issues a replacement after verifying the reader's identity. | PARTIAL | identity check given; portrait missing |
| P11B | simplify | Could you explain more easily? | yes | I couldn't find that in your documents. | FAIL | unnecessary refusal; follow-up intent not recognised |
| P11C | shorten | In a few words, who may use it? | yes | The registered reader alone may use the pass. | PASS |  |
| P12A | elaborate | Is there anything else the note says about that? | no | I couldn't find that in your documents. | FAIL | unnecessary refusal; opening failed: question understanding / retrieval: question words differ from the document (vocabulary mismatch) |
| P12B | simplify | Put that in simple words. | no | I couldn't find that in your documents. | FAIL | unnecessary refusal; opening failed: question understanding / retrieval: question words differ from the document (vocabulary mismatch) |
| P12C | shorten | In brief, what does it mean? | no | I couldn't find that in your documents. | FAIL | unnecessary refusal; opening failed: question understanding / retrieval: question words differ from the document (vocabulary mismatch) |

## Scores (B = A)

- Openings correct: **5 / 12**. The 7 failures are all "not sure", never wrong.
- Elaborate: **2 / 12** pass, 1 partial.
- Simplify: **0 / 12**.
- Shorten: **1 / 12**.
- Wrong answers: **0** invented facts. 1 repetition (P02B), 1 dropped condition (P09A).
- Unnecessary refusals: **31 / 36**.
- Two refusals name an unrelated topic ("education" on P03A, "warranty" on P08A): new mistake **DC-021**.
