# ANIS ONE Admin and Monetization Setup

## Admin security
- Android checks the Firebase ID token custom claim `admin == true`.
- Access is denied by default. Never add an admin password or client-side admin email allowlist.
- Assign the claim only from a trusted server using Firebase Admin SDK after verifying the owner's identity.
- Keep admin operations behind authenticated server endpoints. Never put service-account credentials in the app or repository.

## AdMob
- Current app uses Google's official test application ID and test banner unit ID.
- Before release, register the Android app in AdMob and replace both test IDs with production IDs.
- Complete consent/privacy requirements and test ad serving before production.
- Paid users must be excluded from ads only after their subscription is verified by the backend.

## Premium and Pro subscriptions
- Suggested product IDs: `anis_premium_monthly` and `anis_pro_monthly`.
- Intended prices: Premium USD 4.99/month; Pro USD 9.99/month (regional pricing may differ).
- Create products and base plans in Google Play Console.
- Add secure backend purchase verification using the Google Play Developer API.
- Never unlock paid access from a local app flag or an unverified purchase callback.
- Live purchases remain disabled until Play Console products, service-account access, backend verification, and production signing are configured.
