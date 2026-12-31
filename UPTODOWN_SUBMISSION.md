# ANIS ONE — Uptodown submission pack

Prepared: 2026-12-31

## Developer console
- Official console: https://developers.uptodown.com/
- Registration and publishing are free according to Uptodown's official guide.
- Submit only from the account of the app author or a person who holds the distribution rights.

## App listing draft
- App name: ANIS ONE
- Suggested title: ANIS ONE — AI Assistant
- Platform: Android
- Package name: ai.anis.one
- Category: Productivity
- Developer/author: ANIS ONE
- Official website: https://avk0899-oss.github.io/Anis-One/
- Privacy policy: https://avk0899-oss.github.io/Anis-One/privacy-policy.html
- Account deletion: https://avk0899-oss.github.io/Anis-One/delete-account.html
- Support: avk0899@gmail.com
- Distribution model: Free (do not claim paid subscriptions; Play Billing is not implemented)
- IAP: No
- Subscription required: No
- Contains ads: Yes (Google AdMob integration; rewarded ads are optional)
- License: Proprietary
- Country availability: Worldwide, unless the developer chooses restrictions
- Age rating: Complete the platform's questionnaire truthfully; do not guess a PEGI rating.
- Release stage: Final Release only after the release APK is signed and phone-tested; otherwise select Beta if Uptodown allows a test build.

## Short description (under 70 characters)
AI chat, web search, research, images and practical everyday tools.

## Full description (English)
ANIS ONE is an Android AI assistant that brings several practical tools into one app. Sign in to use AI chat, web search, deep research, news lookup and AI image generation through the services configured by the developer. Use focused spaces for learning, career planning, health and wellness information, finance, business, communication, everyday life and future ideas.

The app also includes a monthly budget calculator, a business cost estimator, a CV builder with AI-assisted improvements and PDF export, voice input, local chat history and optional cloud chat history for signed-in users. Some AI features depend on an internet connection and third-party service availability. AI usage is limited; optional rewarded ads can provide additional messages where available.

ANIS ONE is free to download and currently contains ads. It does not currently offer an in-app purchase or an active paid subscription checkout. AI outputs may be inaccurate and should be checked before important decisions. The app is not a substitute for professional medical, legal or financial advice.

Privacy policy: https://avk0899-oss.github.io/Anis-One/privacy-policy.html
Account deletion: https://avk0899-oss.github.io/Anis-One/delete-account.html
Support: avk0899@gmail.com

## Changelog draft
Initial public release of ANIS ONE with AI chat, web search, deep research, news, AI image generation, voice input, file tools, chat history and practical productivity spaces. Requires internet access and sign-in for AI services.

## Assets required by Uptodown
- App icon: square PNG, preferably 512 x 512 px (Uptodown recommends at least 512 x 512).
- Screenshots: genuine screenshots captured from the final installed app; do not use mockups that misrepresent the UI.
- Promotional banner/featured image: 1024 x 500 px.
- Do not claim features, paid plans, offline operation, guaranteed accuracy, or unlimited usage that the current app does not provide.

## Release file and signing
Uptodown asks developers to upload a supported app file. For Android, prepare a production **release APK**, signed with the developer's own private release key. Do not publish a debug APK or unsigned release APK. Keep the keystore and passwords private, make an offline backup, and never send them in chat or commit them to GitHub.

The repository workflow builds a release APK and AAB. When all four GitHub Actions secrets are safely configured, the workflow verifies signatures:
- ANDROID_UPLOAD_KEY_BASE64
- ANDROID_UPLOAD_KEYSTORE_PASSWORD
- ANDROID_UPLOAD_KEY_ALIAS
- ANDROID_UPLOAD_KEY_PASSWORD

After the workflow succeeds, verify the "Release APK signature verified" step and download the `anis-one-release-apk` artifact. Do not upload an artifact unless that verification succeeded and the APK has been installed and tested on a real phone.

## Important review risk
Uptodown's current publication criteria explicitly list generic AI chatbots/AI generators that only connect to third-party services as a frequent rejection category. ANIS ONE has additional practical tools and focused spaces, but several spaces still rely on AI prompts and the app may still be judged insufficiently differentiated. Do not describe prompt-based spaces as fully automated specialist services. Improve and test the distinctive functionality before submitting; publication is decided by Uptodown's editorial team and is not guaranteed.

## Owner actions that cannot be completed from this repository
1. Register and verify the developer account in the Uptodown Developers Console.
2. Configure the private signing key in GitHub Actions secrets, without sharing it in chat.
3. Install and test the signed release APK on a real Android phone, including sign-in, AI requests, search, research, image generation, ads consent, reporting and account deletion.
4. Capture genuine app screenshots and confirm the public privacy/deletion URLs load in a logged-out browser.
5. Submit the APK and metadata for Uptodown editorial review.
