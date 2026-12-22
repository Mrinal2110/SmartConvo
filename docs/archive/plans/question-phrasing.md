# How dore should understand any question phrasing

Dec 15, 2026 · @Bru · research and plan only, no code changed

## Short answer

Yes, one fact can be asked dozens of ways, and dore should stop trying to recognise each wording. It should work out three things from any message: **what is wanted** (a name, an address, a total), **from what** (which document, person or period), and **what was said before**. Then it answers from facts it already pulled out of the document when it was imported.

Today dore gets 44 of 124 paraphrases right (35%) on a made-up bank statement laid out like yours. Almost every miss is a wording dore has no rule for, or a fact it never pulled out, not a missing fact.

Recommended approach, within the product rule of no generative AI:

1.  **A concept dictionary**: each fact type (account holder, address, phone, closing balance…) with its everyday names, Hinglish names and the kind of answer it needs.

2.  **Three matchers in order**: exact phrases, then typo-tolerant matching, then meaning match with the MiniLM model dore already ships, comparing the question with 10 to 30 example questions per concept.

3.  **Answer-type checks**, so "account holder" can never return a 12-digit number and "phone" can never return an account number.

4.  **The document profile** the Android redesign thread is building, as the place those answers come from.

5.  **Conversation memory as slots**, so "her phone?" or "received in total?" inherit the person, document and dates from the last question.

6.  **Ask, don't guess** when two meanings score close.

With the dictionary, the checks and the profile, the test set should pass at 85% or more. Adding the example-question matcher and conversation slots targets 95%.

## Baseline on today's engine

I ran 124 wordings of 20 facts against the current engine on dore/beta, using the two made-up statements already in the repo. One of them, the wallet statement, has the same two-column layout as your real statement: the bank's address on the left, the holder's name, address and phone on the right, with no "Address:" label. The run was keyword-only, because this environment can't download the MiniLM and MobileBERT models. Most misses happen in field lookup, which runs before those models, so the picture should be close.

| What was asked                                              | Passed              | Typical miss                                                                          |
|-------------------------------------------------------------|---------------------|---------------------------------------------------------------------------------------|
| Whose document it is (holder, name, "whose statement")      | 1 of 22             | "account holder" returns the account number; "whose statement is this" finds nothing  |
| Address, city, pincode                                      | 3 of 24             | All 14 address wordings fail on the two-column statement; "pin code" is read as SKU   |
| Phone and email                                             | 5 of 16             | Every phone wording fails; email mostly works                                         |
| Account details (number, IFSC, type, nominee, rate, branch) | 14 of 23            | "a/c no", "acc no", "savings or current", "interest rate" (returns interest received) |
| Dates (opened on, statement period)                         | 1 of 8              | "account opening date" returns the opening balance                                    |
| Money totals and balances                                   | 15 of 22            | "final balance", "how much is left", "starting balance", "how much came in"           |
| Follow-ups in one conversation                              | 5 of 9              | "her phone?" and "where does she live" after "account holder"                         |
| **Total**                                                   | **44 of 124 (35%)** |                                                                                       |

The full run, every question with its answer, is in baseline-run.txt.

## Why it fails

The engine already does a lot: it strips politeness, rewrites about 40 English and Hinglish patterns (Phrases.kt), fixes typos SymSpell-style (Typos.kt), expands synonyms (synonyms.json), and mixes keyword and MiniLM search with reciprocal rank fusion (HybridRetrieval.kt). The misses come from five gaps.

1.  **Matching on label words, without checking the answer type.** bestFields scores a field by how many label words overlap the question. "Account holder" shares "account" with "ACCOUNT NUMBER", so a 12-digit number wins, though a holder must be a person's name. The reader has an answer-type check (answerTypeFits); field lookup does not.

2.  **No concept for "whose".** Nothing maps "whose statement", "customer name", "name on the account" or "kiska hai" to the holder, and the wallet statement prints the holder's name with no label at all.

3.  **Facts with no label are never pulled out.** The holder's address and phone sit unlabelled under the name in a second column. Field lookup needs "Label: value". This is the document-profile gap the redesign thread found.

4.  **The typo fixer only knows the document's own words.** "adress", "phnoe" and "nomine" can't be fixed when the right word never appears in the file. They should also be checked against the concept dictionary's words.

5.  **Follow-ups carry the person but not the fact type.** After "account holder", "her phone?" keeps Kavya Reddy as the subject but still looks for a field labelled "phone", and there isn't one. After "transactions on 7 Mar", "received in total?" drops the date and answers for the whole month. That second one is a judgement call, so it should ask.

## Recommended approach

Every message, with or without a question mark, goes through the same six steps. Each step either answers with a cited value or hands on to the next. Nothing here generates text, so it fits the rule of no generative AI, on the phone or in the cloud.

1.  **Clean the wording (exists today).** Keep Phrases and Typos. Add the concept dictionary's words to the typo vocabulary, so "adress" and "phnoe" are fixed even when the document never prints those words.

2.  **Build a question frame.** Turn the message into slots instead of matching it whole: *act* (look up, count, total, compare, yes/no, list, explain, calculate), *concept* (holder, address, phone, closing balance…), *subject* (document, person, product), and *limits* (date, period, party). A fragment like "address" is just a frame with only a concept. A statement like "I want my IFSC" fills the same slots as "What is my IFSC?". That's why a missing "?" stops mattering.

3.  **Find the concept with three matchers, in order.**

    1.  *Exact*: the concept dictionary's phrases and patterns, including Hinglish ("kiska hai" means whose). These are fast and exact.

    2.  *Typo-tolerant*: the same phrases after SymSpell correction.

    3.  *Meaning*: the MiniLM model dore already ships embeds the question and compares it with 10 to 30 example questions per concept. The vectors are computed at build time, a few hundred KB. It accepts the best concept only when the similarity is high (around 0.6 or more) and clearly above the second best (around 0.08 ahead). Otherwise it hands on. This is how Rasa and SetFit classify intents, without training a model on the phone. At import, field labels are embedded too, so "customer name" can match a label "Account Name" by meaning.

4.  **Answer from the document profile, then fields, then text.** The profile (redesign thread) holds holder, address, phone, email, IDs, period, totals and dates, each with its page. Then come labelled fields, then today's hybrid search and readers for prose questions. Every candidate must pass the concept's **answer-type check** before it is shown: a holder is a person's name with no digits, a phone passes a phone-number check, a pincode is 6 digits, an IFSC has 4 letters, a 0, then 6 characters, and so on. The same check penalises a label whose main word differs ("holder" is not "number").

5.  **Fill gaps from the last frame.** If the new message leaves a slot empty, it inherits that slot from the previous question. "Her phone?" keeps the subject and changes the concept. "And withdrawals?" keeps the document and period and changes the concept. "Received in total?" after a date question keeps the date. This is slot carry-over, the standard dialogue-state approach. It replaces a model that rewrites the question.

6.  **Ask when unsure.** If two concepts score within the margin, or the inherited limit is unclear, reply with two or three tap options ("The account holder's name, or the account number?"). A wrong answer costs more trust than one extra tap. With the user's opt-in, misses are logged on the phone, so new wordings become example questions in the next update.

**Optional later: a reranker.** If prose questions still miss after this, add a small cross-encoder (ms-marco-MiniLM-L6-v2, 22M parameters, about 23 MB quantised) to reorder the top 8 passages before the reader. Measure latency on a mid-range phone first.

**Left out on purpose.** Rewriting the question with a language model (LlamaIndex HyDE and multi-step transforms, T5 rewriters trained on CANARD or QReCC), and doc2query index expansion, all generate text. They break the product rule. ColBERT and SPLADE retrieval are too heavy for the phone.

**Cloud.** The cloud helper never sees questions. It can build and sign the dictionary and example-question packs, and ship them down through the existing update packs. It already filters ConceptNet in cloud/tools/conceptnet_filter.py, which is a good source of synonyms.

## Answer gates: checkpoints between question and answer

Every answer should pass a short chain of gates. Three run before dore searches, one checks what it found, and five check the answer before it's shown. The four checks in 0.9.0 (type, evidence, math, confidence) become gates 6 to 8 and 10. The rest are new. None of them generate text.

**Before searching: understand the question**

1.  **Scope gate.** Which documents are in view (the file's chat, a stack, everything)? Is the question about them at all, or is it small talk or outside the documents?

2.  **Conversation gate ("the last couple of minutes").** A running frame of the current topic, document, person, dates and last answer. The new question inherits empty slots from it. The frame resets on a clear topic switch (a new person or document named, or a question unlike the last few) or after about five turns without a reference. This is the standard dialogue-state approach, the same idea as Rasa's slots.

3.  **Document gate ("what the document is").** Uses the document map: what kind of file it is, whose, what period, which sections. It sends the search to the right section, and it catches impossible asks early. A lease has no IFSC, so dore says leases don't usually list one instead of guessing.

**After searching: is the evidence good enough?**

4.  **Evidence gate.** Each candidate passage is scored for relevance to the question, then: strong means answer, close between two means show both or ask, weak means say it isn't there. This is the three-way decision from [Corrective RAG](https://arxiv.org/html/2401.15884v3) (correct / ambiguous / incorrect), without its web-search step.

**Before showing: check the answer**

5.  **Meaning gate.** If two readings of the question scored close, ask with two tap options instead of answering.

6.  **Type gate (exists).** Is it the right kind of answer: a name for "who", a % for "rate", a date for "when"? It would have caught "gst rate" giving ₹527.76.

7.  **Evidence and math gates (exist).** The value is copied word for word from the cited text, and any sum adds up.

8.  **Support gate (new).** Does the cited sentence actually answer *this* question? "He approves all purchases" doesn't answer "who" until "He" becomes Ravi Menon. A duties bullet doesn't answer "who is my manager". Amazon Bedrock runs the same pair of checks, grounding and relevance, each with a threshold ([docs](https://docs.aws.amazon.com/bedrock/latest/userguide/guardrails-contextual-grounding-check.html)). On the phone this can be a small classifier that scores 0 to 1 whether a passage supports an answer, such as [HHEM-2.1-Open](https://huggingface.co/vectara/hallucination_evaluation_model) (0.1B parameters, Apache-2.0, runs on CPU). Its size on the phone has to be measured first; a MiniLM-sized classifier may be enough.

9.  **Consistency gate (new).** Does the answer contradict the document's profile, another file in view, or something dore said earlier in this chat? If so, say so: "Your March statement shows a different address."

10. **Confidence gate (exists, extend).** Sure means a plain answer. Fairly sure means an answer with its page shown. Unsure means ask, or offer the two best options.

**After answering: learn.** "Did I make a mistake?" logs the miss on the phone. With consent, it becomes a new example question in the next pack.

**Limits to keep in mind**

- Gates stop wrong answers. They don't help dore understand more questions. Today wrong answers are 8 to 15% and "couldn't find" is 25 to 37%. Gates push wrong answers toward zero but raise "couldn't find" unless the example-question matcher lands too. Both are needed.

- Each gate adds time. Order them cheapest first and keep the whole chain under about 300 ms on a mid-range phone.

- Measure every gate on the question sets: how many wrong answers it stops, and how many right ones it blocks by mistake.

**Related systems:** [NeMo Guardrails](https://docs.nvidia.com/nemo/guardrails/latest/user-guides/guardrails-library.html) splits checks into input, dialogue, retrieval and output rails, the same layering as above. Rasa's fallback asks the user to confirm or rephrase when it isn't sure (gates 5 and 10). Self-RAG asks "retrieve?", "relevant?", "supported?", "useful?" at each step, but uses a generative model, so take the questions, not the method.

## Cloud mode and Indian privacy law

Cloud mode works as a setting, but it should start **off**, and the user turns it on with a clear yes at first launch. India's DPDP Act requires consent given by a "clear affirmative action" ([section 6](https://dpdpa.com/dpdpa2023/chapter-2/section6.html)). A switch that is already on is not that. Bank statements are also among the most sensitive files people own. The DPDP Rules were notified on 14 Nov 2025 with an 18-month phase-in ([PIB](https://pib.gov.in/PressReleasePage.aspx?PRID=2190655)). Building this way now avoids redoing it before that deadline.

| Level                    | What leaves the phone                                                            | How the user agrees                             | Offline                                                                      |
|--------------------------|----------------------------------------------------------------------------------|-------------------------------------------------|------------------------------------------------------------------------------|
| Packs (everyone)         | Nothing. The phone downloads signed dictionary, example-question and model packs | No consent needed                               | Everything works                                                             |
| Question help (optional) | Only the question, with names and numbers removed on the phone first             | One switch                                      | Phone answers alone                                                          |
| Cloud mode (optional)    | Text of the documents the user picks, for profile extraction and a larger reader | First-launch choice, can be changed in Settings | Phone answers alone; the cloud is a second opinion when the phone isn't sure |

Whatever the level, the phone answers first. A cloud answer still has to quote the document and pass the same checker.

**What cloud mode needs before real users**

- [ ] First-launch screen with two equal buttons, "Use cloud for better answers" and "Keep everything on this phone". Nothing is pre-selected.

- [ ] A plain-language notice: what is uploaded, why, how long it's kept, how to turn it off, how to delete everything, and a grievance contact. Show it in English first, and add Hindi and Telugu later.

- [ ] Turning it off in Settings is as easy as turning it on, and deletes the cloud copies, aiming for within 24 hours.

- [ ] Firestore and Storage in asia-south1 (Mumbai), as the handoff already plans before real users.

- [ ] Keep the minimum: extracted text and the profile, not the original file. Delete working copies after processing.

- [ ] In-app "Delete account and data" plus a web page for deletion requests, which Google Play requires ([Play policy](https://support.google.com/googleplay/android-developer/answer/13327111?hl=en)). It removes Firestore records, Storage files and the sign-in account. The Rules allow 90 days to act on requests; aim for days.

- [ ] A Play Data safety form that declares "Files and docs" and "Financial info" as optional, used for app features, encrypted in transit, and deletable.

- [ ] A breach plan: tell affected users without delay, in plain language, and report to the Data Protection Board.

Cloud mode also changes two of the handoff's product rules: "personal documents stay on the phone" and near-zero running cost. The no-generative-AI rule can stay, because the cloud reader would be a larger extractive model on CPU. Have a lawyer review the notice before launch; this section is not legal advice.

## References: repos, models and datasets

Each entry is something to use, or an idea to borrow. GPL and AGPL code is for ideas only, as the handoff rules say.

| Name                                                                                                                                                                 | What it is                                                                                            | How dore uses it                                                                                                        |
|----------------------------------------------------------------------------------------------------------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------|-------------------------------------------------------------------------------------------------------------------------|
| [SetFit](https://huggingface.co/blog/setfit) (Apache-2.0)                                                                                                            | Few-shot intent classifier built on sentence-transformers, 8 to 16 examples per class                 | The method behind step 3c. Later, train a small classifier on the example questions at build time and ship its weights  |
| sentence-transformers / all-MiniLM-L6-v2 (Apache-2.0)                                                                                                                | The embedding model dore already ships                                                                | Embeds example questions and field labels; no new model needed                                                          |
| [Rasa](https://github.com/rasahq/rasa) (Apache-2.0)                                                                                                                  | Intent and entity NLU; [maintenance mode since Dec 2025](https://www.eesel.ai/blog/rasa-alternatives) | Ideas only: entity synonyms, lookup tables, regex features, fallback threshold. Not a dependency                        |
| [BANKING77](https://huggingface.co/datasets/PolyAI/banking77) (CC-BY-4.0)                                                                                            | 13,083 real banking questions in 77 intents ([paper](https://arxiv.org/pdf/2003.04807))               | Real ways people ask about accounts. Mine it for statement example questions and for look-alike negatives               |
| CLINC150, HWU64                                                                                                                                                      | Intent sets with out-of-scope questions                                                               | Tuning the "not sure, ask" threshold                                                                                    |
| PAWS, Quora Question Pairs                                                                                                                                           | Pairs that look alike but mean different things                                                       | Test that "account holder" never matches "account number"                                                               |
| [ms-marco-MiniLM-L6-v2](https://huggingface.co/cross-encoder/ms-marco-MiniLM-L6-v2) (Apache-2.0; [ONNX build](https://huggingface.co/Xenova/ms-marco-MiniLM-L-6-v2)) | 22M-parameter passage reranker                                                                        | Optional reranker for prose questions                                                                                   |
| [Microsoft Recognizers-Text](https://raw.githubusercontent.com/microsoft/recognizers-text/da7edcff59f669b2a460ab9d400e36298f0d658e/README.md) (MIT)                  | Rules that find numbers, dates, money, phones, emails and URLs in several languages                   | Ideas for the answer-type checks and the profile extractors. Its Java port is less maintained, so borrow the patterns   |
| Google libphonenumber (Apache-2.0, Java)                                                                                                                             | Phone number parsing and checking                                                                     | Phone check in the profile and in step 4                                                                                |
| [libpostal](https://raw.githubusercontent.com/openvenues/libpostal/master/README.md) (MIT)                                                                           | Address parser trained on OpenStreetMap                                                               | Too big for the phone (about 2 GB of data). Ideas only, or server-side for scans                                        |
| [Deepparse](https://arxiv.org/pdf/2311.11846)                                                                                                                        | Neural address parser, many countries                                                                 | Reference for address parts                                                                                             |
| [Open TinyBERT Indian address NER](https://huggingface.co/shiprocket-ai/open-tinybert-indian-address-ner) (Apache-2.0)                                               | Tags house, road, locality, city, state and pincode in Indian addresses, 66M parameters               | Candidate to label address parts once the profile groups the lines. Too large to ship as is; test quantised             |
| docTR, unstructured (Apache-2.0)                                                                                                                                     | OCR and layout-aware document parsing                                                                 | Reading-order and element-type ideas for the redesign thread's two-column fix                                           |
| FUNSD, CORD, SROIE, Kleister                                                                                                                                         | Form and receipt key–value datasets                                                                   | Look-alike test material for the profile extractor                                                                      |
| [QReCC](https://arxiv.org/pdf/2010.04898) and CANARD                                                                                                                 | Conversations where follow-ups are rewritten as full questions                                        | Source of real follow-up patterns for step 5 tests                                                                      |
| [QuReTeC](https://huggingface.co/datasets/uva-irlab/canard_quretec/raw/main/README.md)                                                                               | Picks which earlier words a follow-up needs, without generating text                                  | The non-generative idea behind slot carry-over                                                                          |
| MultiWOZ                                                                                                                                                             | Dialogue-state dataset with slots carried across turns                                                | Model for how the frame inherits slots                                                                                  |
| SymSpell (MIT)                                                                                                                                                       | Fast spelling correction                                                                              | Already copied as an idea in Typos.kt                                                                                   |
| Haystack, LlamaIndex                                                                                                                                                 | RAG frameworks                                                                                        | Haystack's query classifier and hybrid join are worth reading. LlamaIndex's query transforms use an LLM, so they're out |
| ColBERT, SPLADE                                                                                                                                                      | Late-interaction and sparse neural retrieval                                                          | Too heavy for the phone; noted only                                                                                     |
| [multilingual-e5-small](https://docs.cloud.google.com/vertex-ai/generative-ai/docs/maas/e5/multilingual-e5-small)                                                    | Multilingual embeddings, 118M parameters                                                              | Only if Hinglish example questions don't work well enough with MiniLM. It is five times larger                          |

Entries without a link are well-known projects I didn't re-open today. Check their licence pages before adding any code.

## Paraphrase test set

paraphrases.tsv has 124 questions about 20 facts, in the same format as testdata/lookalike/questions.tsv. It runs on the two made-up statements already in the repo, so no real document is ever committed.

- **Your real wordings are in it:** "whose statement is this?", "account holder name", "any address on the file?", "what's my address", "where do I live", "phone number", "received in total?".

- **Each fact is asked 3 to 19 ways:** full questions, no question mark, single words ("address", "nominee"), all caps, typos ("acount holder", "phnoe number", "my adress"), shorthand ("a/c no", "mobile no"), polite padding ("holder name pls"), indirect ("who owns this account", "how much is left") and Hinglish ("ye statement kiska hai", "mera address kya hai").

- **Each question runs in its own fresh conversation,** so earlier answers can't help it. Three chain sections test follow-ups in one conversation, for example "account holder", then "her phone?", then "and email", then "where does she live".

Two rules for growing it:

1.  Each real miss from your phone becomes a new line, with the same fact on a look-alike document.

2.  Add look-alike traps as well as paraphrases ("account number" vs "account holder", "opening date" vs "opening balance"). The score that matters most is wrong answers, which should be zero, ahead of total passes.

## Plan and who does what

The Android redesign thread already owns step 1 of its plan: reading order, the document profile and routing profile questions. This plan fits around that work and doesn't repeat it. I've sent it this test set to use as its acceptance check.

1.  **Profile and two-column fix** (redesign thread, already planned). It fixes the holder, address, phone, city and pincode rows: 52 of the 80 misses, as long as the profile also knows the everyday names for each field.

2.  **Concept dictionary and answer-type checks** (small, rules only). Grow synonyms.json into concepts with phrases, Hinglish phrases and an answer type. Add the answer-type check and the different-main-word penalty to bestFields. Add the dictionary words to the typo vocabulary. Target: 85% or more of the test set, and zero wrong answers.

3.  **Example-question matcher** (about 2 days). Add 10 to 30 example questions per concept, with MiniLM vectors computed at build time, plus label embeddings at import. Tune the two thresholds on this set plus BANKING77 negatives.

4.  **Question frame and slot carry-over**, plus tap-to-choose clarification and an opt-in miss log on the phone. Target: 95%, with every follow-up chain passing.

5.  **Optional:** the cross-encoder reranker, and a SetFit-trained classifier, only if steps 2 to 4 leave prose misses.

I'd run steps 2 and 3 in the same engine branch as the profile work, after it lands, so the two don't edit AnswerEngine.kt at the same time. Tell me if you'd like me to build them, or leave them to the redesign thread.
