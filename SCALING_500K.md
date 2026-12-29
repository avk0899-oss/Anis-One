# ANIS ONE — 500K Daily-User Scale Readiness

This is a target architecture and rollout plan, not a claim that the current deployment has passed a 500,000-user load test.

## Current baseline
- Android app calls a Cloudflare Worker.
- Worker proxies Gemini, OpenAI chat, Tavily search/research, NewsAPI, and Cloudflare Workers AI image generation.
- Firebase Authentication and Firestore are used by the app.
- Provider quotas and costs remain independent of ANIS ONE user counts.

## Changes deployed to the Worker
- Verify Firebase ID-token signature, expiry, issuer, audience, and user ID before every AI POST.
- Reject anonymous AI requests; the Android client now attaches the signed-in Firebase ID token.
- Apply a weighted per-user short-window rate limit: chat 1 unit, search/news 2 units, image/deep research 5 units, maximum 20 units per 60 seconds per Cloudflare location.
- Reject non-JSON API requests.
- Reject oversized declared request bodies and cap prompt length.
- Apply bounded timeouts to upstream provider requests.
- Return a request ID and stable timeout/error code for support diagnostics.
- Mark API responses no-store so personalized AI responses are not cached by intermediaries.

The Cloudflare rate-limit binding is an approximate, location-local burst guard, not a strict global or daily quota. Strict daily plan quotas still need a globally coordinated durable counter and verified subscription entitlements.

## Required before public launch
1. Implement strict global daily plan quotas in a durable counter (for example, Durable Objects or a transactionally enforced Firestore counter), and connect subscription entitlements only after Play Billing is integrated.
2. Put AI provider calls behind Cloudflare AI Gateway or equivalent observability, with provider-specific budgets, retries only for safe transient failures, and circuit breakers.
3. Move expensive image and deep-research jobs to Queues; return job IDs and let the app poll status. Do not keep long work on a mobile HTTP request.
4. Keep Firestore reads/writes paginated and indexed; avoid unbounded history reads. Use batched writes and retention policies where appropriate.
5. Add monitoring for request volume, p50/p95 latency, 4xx/5xx, provider errors, token/Neuron usage, and cost per active user.
6. Add App Check or equivalent abuse controls, privacy/retention policy, backups, and incident rollback.
7. Test staged concurrency (100, 500, 1,000, then 5,000+ simultaneous requests) with synthetic accounts before increasing limits. A 500K DAU claim needs traffic-shape modelling and a controlled load test.

## Capacity reality
500,000 daily active users is not the same as 500,000 simultaneous users. If 10% are active in the busiest hour, that is 50,000 users in that hour; request rate depends on how often each user sends messages. AI provider quotas and paid inference costs can become the bottleneck before Worker request handling.

## Rollout gates
- Gate A: smoke tests for every action and Android release build green.
- Gate B: authenticated quotas, IP rate limiting, provider budget alerts, and error monitoring.
- Gate C: queue-backed image/research jobs, load test, recovery test, and security review.
- Gate D: staged rollout (100 → 1K → 10K → 50K → 500K DAU), with rollback criteria at each step.

Do not advertise 500K-user capacity until Gate C has passed.
