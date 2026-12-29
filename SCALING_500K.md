# ANIS ONE — 500K Daily-User Scale Readiness

This is a target architecture and rollout plan, not a claim that the current deployment has passed a 500,000-user load test.

## Current baseline
- Android app calls a Cloudflare Worker.
- Worker proxies Gemini, OpenAI chat, Tavily search/research, NewsAPI, and Cloudflare Workers AI image generation.
- Firebase Authentication and Firestore are used by the app.
- Provider quotas and costs remain independent of ANIS ONE user counts.

## Changes in this release
- Reject non-JSON API requests.
- Reject oversized declared request bodies and cap prompt length.
- Apply bounded timeouts to upstream provider requests.
- Return a request ID and stable timeout/error code for support diagnostics.
- Mark API responses no-store so personalized AI responses are not cached by intermediaries.

## Required before public launch
1. Add server-side per-user quotas after verifying Firebase ID tokens in the Worker. Never trust a user ID supplied in the request body.
2. Add Cloudflare rate limiting by IP as an abuse backstop, plus per-account daily quotas in a durable store.
3. Put AI provider calls behind Cloudflare AI Gateway or equivalent observability, with provider-specific budgets, retries only for safe transient failures, and circuit breakers.
4. Move expensive image and deep-research jobs to Queues; return job IDs and let the app poll status. Do not keep long work on a mobile HTTP request.
5. Keep Firestore reads/writes paginated and indexed; avoid unbounded history reads. Use batched writes and retention policies where appropriate.
6. Add monitoring for request volume, p50/p95 latency, 4xx/5xx, provider errors, token/Neuron usage, and cost per active user.
7. Add security rules review, App Check or equivalent abuse controls, privacy/retention policy, backups, and incident rollback.
8. Test staged concurrency (100, 500, 1,000, then 5,000+ simultaneous requests) with synthetic accounts before increasing limits. A 500K DAU claim needs traffic-shape modelling and a controlled load test.

## Capacity reality
500,000 daily active users is not the same as 500,000 simultaneous users. If 10% are active in the busiest hour, that is 50,000 users in that hour; request rate depends on how often each user sends messages. AI provider quotas and paid inference costs can become the bottleneck before Worker request handling.

## Rollout gates
- Gate A: smoke tests for every action and Android release build green.
- Gate B: authenticated quotas, IP rate limiting, provider budget alerts, and error monitoring.
- Gate C: queue-backed image/research jobs, load test, recovery test, and security review.
- Gate D: staged rollout (100 → 1K → 10K → 50K → 500K DAU), with rollback criteria at each step.

Do not advertise 500K-user capacity until Gate C has passed.
