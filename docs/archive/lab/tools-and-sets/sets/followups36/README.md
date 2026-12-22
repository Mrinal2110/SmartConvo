# Follow-up diagnostic • 36 prompts outside the 500

Each of 12 fresh documents has three follow-ups. For every row start a new session with the named document. Each row is one scored second turn. Never chain the three variations.

Natural run — ask opening_question, save the actual answer, then ask follow_up exactly as written. Do not supply the controlled answer. Record whether the opening was correct. If it already used all available detail, accept an honest statement that nothing further is documented.
Controlled replay — only if a lab harness can seed an assistant turn faithfully, use controlled_prior_answer as that turn with the opening question and original document. Test each follow-up with identical starting history. Do not paste it as another user message. Report separately from the natural run.

Use JSONL or CSV, not both. Preserve informal wording. Record the literal response and supporting passage. Keep evaluator criteria out of the engine.
