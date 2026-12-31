# ANIS ONE — Play Store preparation

Last reviewed: 2026-12-31\n\n## Current Android target\n- compileSdk 36 and targetSdk 36 (Android 16), required for new Play app submissions from August 31, 2026.

## Public links
- Website: https://avk0899-oss.github.io/Anis-One/
- Privacy policy: https://avk0899-oss.github.io/Anis-One/privacy-policy.html
- Account deletion: https://avk0899-oss.github.io/Anis-One/delete-account.html
- Support: avk0899@gmail.com

## Data practices observed in the Android source
- Firebase Authentication: email address and Firebase UID for account creation/sign-in.
- Firebase Cloud Firestore: a signed-in user's current chat document under users/{uid}/chats/current when cloud sync is used.
- Local storage: chat history and app preferences in SharedPreferences; selected files are read after the user picks them.
- AI/search: user prompts and selected document text are sent to the ANIS ONE Cloudflare Worker; the Worker may forward requests to Gemini, OpenAI, Tavily or NewsAPI depending on the feature.
- Voice: Android speech-recognition intent is launched only after the user taps the microphone.
- Ads: Google Mobile Ads SDK is included. SDK data handling must be checked against the exact SDK version and AdMob configuration.

## Account deletion
- Profile now has an in-app delete action. It deletes the known Firestore users/{uid}/chats/current document, users/{uid} document, then the Firebase Authentication account, and clears local anis_one preferences.
- Firebase may require recent sign-in. If deletion fails for that reason, the user must sign in again and retry.
- The external deletion page provides an email request route.
- Before release, verify whether any additional user-linked Firestore collections, analytics, crash reporting, or provider-side retained data exist. This implementation only deletes the user document and current chat document observed in the current Android source.

## Google Play Data safety — draft checklist, not a submitted declaration
Confirm each answer against the final release build and actual provider settings:
- Personal info: email address; user ID.
- User content: chat messages and selected file text sent to AI providers.
- App activity/diagnostics: confirm exact Google Mobile Ads SDK collection and any analytics/crash SDKs in the final dependency graph.
- Data sharing: Firebase/Google, Cloudflare and feature-specific AI/search providers; AdMob processing.
- Security: network requests use HTTPS; confirm Firestore security rules and Worker auth/rate limits before release.
- Deletion: in-app account deletion and public deletion request URL are available in the current source, subject to successful build and verification.

## Release blockers / manual checks
1. Publish GitHub Pages and verify all three public URLs from a logged-out browser.
2. Build and install the new APK; test sign-up, sign-in, cloud sync, deletion and re-registration.
3. Publish the updated `firestore.rules` in Firebase Console → Firestore Database → Rules. The in-app deletion path requires the signed-in user to be allowed to delete only `users/{uid}` and their own `users/{uid}/chats/{chatId}` records. Then verify all user-related collections before release.
4. Google UMP consent SDK and startup consent gate have been added. Test consent-required, consent-not-required, offline, and privacy-options paths on real devices, including an EEA/Norway test geography.
5. Replace the test banner ad unit with a real production banner unit only after AdMob app setup and approval. Do not use live ads during development.
6. Confirm AdMob account/app approval and actual ad serving in AdMob reports.
7. Complete Play Console Data safety, Ads declaration, target audience/content rating, app access instructions, privacy policy and store listing.
8. Run closed testing and meet the current Play Console account-specific requirements before production access.
9. Perform security review, API cost/quota controls, backup and restore tests, and load testing. No 500K-user capacity is claimed or verified.

## Important limitations
- This document is a preparation worksheet, not legal advice and not a guarantee of Google Play approval.
- The app's free/rewarded message counters are local preferences and are not authoritative server-side quotas.
- Paid plan UI is not a working subscription; Google Play Billing is not integrated.
- Admin screen is a role-gated preview, not a complete administration system.


## Store listing draft (review before publishing)

- App name: ANIS ONE
- Suggested category: Productivity
- Short description: An AI assistant for chat, web search, research and everyday tasks.
- Full description: ANIS ONE brings AI chat, web search, deep research, news, file-assisted questions, voice input and AI image creation into one Android app. Use focused spaces for learning, careers, wellness information, finance planning, business ideas and everyday productivity. Sign in to sync supported chat history. Optional advertising may be shown. AI answers can be incomplete or incorrect; verify important information, especially health, legal and financial topics. Some advanced features and subscription options may not be available yet.
- Support contact: avk0899@gmail.com
- Privacy policy: https://avk0899-oss.github.io/Anis-One/privacy-policy.html
- Account deletion: https://avk0899-oss.github.io/Anis-One/delete-account.html

Do not submit this listing until the live URLs are checked in a logged-out browser, the exact final app behavior is tested, and the Data safety form is completed from the actual SDK/network behavior. The app currently has no Google Play Billing implementation; the displayed Premium/Pro cards are informational and must not be described as purchasable subscriptions.

## Release signing and publication blockers

The current workflow runs bundleRelease but the Gradle release build has no dedicated upload-key signing configuration. A Play Store AAB must be signed with a stable private upload key. Do not upload an unsigned bundle or use the publicly-known Android debug keystore as the production upload key. Configure a dedicated upload keystore and GitHub Actions secrets before the Play release build.


## AI-generated content reporting

In-app report controls are added to AI chat responses and generated images. Reports are stored in the Firestore `content_reports` collection with the signed-in user's UID, selected response text or image prompt, optional reason, timestamp and status. The updated `firestore.rules` permits authenticated users to submit and delete only their own reports and restricts review/update to Firebase users with the server-assigned `admin` custom claim. Before release, publish the current `firestore.rules` in Firebase Console, test both report buttons, confirm the reports appear in Firestore, and verify account deletion removes that user's reports. The developer must actively monitor and review reports; adding the UI alone does not establish ongoing moderation.
