# ANIS ONE API setup

The Worker is deployed as `anis-one-api` at `https://anis-one-api.avk0899.workers.dev`.

## Required secrets

Add secrets in Cloudflare Dashboard → Workers & Pages → anis-one-api → Settings → Variables and Secrets.

| Secret name | Used for | Required |
|---|---|---|
| `Gemini_Api_key` | AI chat and research report writing | Yes |
| `TAVILY_API_KEY` | Web Search and Deep Research source discovery | For Search/Research |

Never place provider keys in Android source code or commit them to GitHub.

## API

- `GET /` — service health and configured-provider flags.
- `POST /` with `{"action":"chat","message":"..."}` — Gemini chat; returns `{"reply":"..."}`.
- `POST /` with `{"action":"search","message":"..."}` — web results; returns `answer` and `results[]` with title, URL, snippet and relevance score.
- `POST /` with `{"action":"research","message":"..."}` — advanced web discovery plus a cited report; returns `report` and `sources[]`.

All endpoints are HTTPS. The Worker limits prompts to 12,000 characters. Provider credentials remain server-side.

## Features requiring separate platform setup

- Firebase Authentication / Firestore: create a Firebase project and add the Android `google-services.json` configuration before enabling accounts and cloud history.
- Google Play Billing: configure subscription products in Play Console and implement purchase verification before charging users.
- AdMob: create an AdMob app and ad units, then add the real app/ad unit IDs and consent flow. Do not ship test IDs as production IDs.
- Voice: Android speech recognition and text-to-speech can use device services; online voice features may require provider setup.
- AI image generation: choose a provider and configure its server-side API secret before enabling generation.

These integrations must not be represented as active until configured and tested.
