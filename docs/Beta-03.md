# DoRe friends beta 03

The default build keeps My Space and local questions offline. The connected build uses the existing DoRe Firebase project and Cloud Run Communities service. The test branch includes the existing cloud source for reproducibility. The signing workflow does not deploy it.

## Try it with a friend

1. Install the signed APK. A previous debug install may have a different certificate. Uninstalling erases local readings. Keep original files or use a separate device.
2. Swipe left from Home, choose Connect and sign in with Google to publish. New guest accounts can read and follow. Switching to an existing Google account can leave guest follows and questions behind.
3. Use + to create a public community. Publish a short text or a text PDF, DOCX or TXT you have permission to share. Share the handle with a friend. Anyone who finds and follows the community can open its publications.
4. On another device, search for the handle, follow and open the reading. Ask DoRe locally and compare the evidence with the source. My Space is separate. A shared reading lives in memory while open.
5. To send a question, explicitly choose Ask publisher privately and confirm. The server checks the question against the publication. Publisher admins can read submitted notes. Keep sensitive details out. Publishers reply under Following → Yours → Questions. Readers check Inbox. The Home badge refreshes on resume. Enable alerts for system notifications.

## Analytics

In Communities → Privacy & stats enable optional usage analytics. It starts off. The app sends fixed event names without custom parameters. Analytics also processes device and session information. Disabling collection resets local analytics state and does not delete previous reports. Operational records like follows, publications and questions are separate.

Use the linked Analytics property's Realtime view with a consenting tester before interpreting results. Compare event counts for the same app version and date range.

- Activation events include beta_opt_in, beta_open, import_success and reading_open. beta_open counts subsequent app process starts with collection enabled.
- Check question_answered, question_calculated, question_missing, question_clarification, question_unsupported and question_conflicting. These are outcomes, not an accuracy score. source_open counts My Space evidence views.
- Compare community_open, community_create, community_follow, publication_publish, publication_open, note_sent and note_replied. Counts may include repeat actions. Replies can come from different people and periods. Use database note status for a true reply rate.

## Build and release checks

Use JDK 17 and Android SDK 36. For the connected variant supply the registered app configuration in ignored app/google-services.json and run
`./gradlew -Pdore.communities=true :engine:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug`.
The beta workflow signs release builds with existing GitHub secrets and checks the registered certificate before storing the APK and SHA-256 checksum as a private draft in GitHub Releases. A locally debug-signed build cannot verify the Google account flow.
