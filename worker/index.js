const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type, Authorization"
};
const json = (data, status = 200, requestId = "") => new Response(JSON.stringify(data), {
  status, headers: { ...cors, "Content-Type": "application/json; charset=utf-8", "Cache-Control": "no-store", ...(requestId ? { "X-Request-ID": requestId } : {}) }
});

// Bound upstream wait time so slow providers cannot hold requests indefinitely.
async function fetchWithTimeout(url, options = {}, timeoutMs = 45000) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort("upstream_timeout"), timeoutMs);
  try {
    return await fetch(url, { ...options, signal: controller.signal });
  } finally {
    clearTimeout(timer);
  }
}


const FIREBASE_PROJECT_ID = "anis-one-6e656";
let firebaseKeysCache = null;
let firebaseKeysExpiry = 0;
function decodeBase64Url(value) {
  const padded = value.replace(/-/g, "+").replace(/_/g, "/") + "=".repeat((4 - value.length % 4) % 4);
  const binary = atob(padded);
  return Uint8Array.from(binary, char => char.charCodeAt(0));
}
async function verifyFirebaseToken(request) {
  const authorization = request.headers.get("Authorization") || "";
  const token = authorization.startsWith("Bearer ") ? authorization.slice(7).trim() : "";
  if (!token) throw new Error("Sign in to ANIS ONE to use AI services.");
  const parts = token.split(".");
  if (parts.length !== 3) throw new Error("Invalid sign-in token. Please sign in again.");
  const header = JSON.parse(new TextDecoder().decode(decodeBase64Url(parts[0])));
  const claims = JSON.parse(new TextDecoder().decode(decodeBase64Url(parts[1])));
  const now = Math.floor(Date.now() / 1000);
  if (header.alg !== "RS256" || !header.kid) throw new Error("Unsupported sign-in token.");
  if (claims.aud !== FIREBASE_PROJECT_ID ||
      claims.iss !== "https://securetoken.google.com/" + FIREBASE_PROJECT_ID ||
      typeof claims.sub !== "string" || !claims.sub ||
      !Number.isFinite(claims.exp) || claims.exp <= now ||
      !Number.isFinite(claims.iat) || claims.iat > now + 60) {
    throw new Error("Sign-in token is expired or invalid. Please sign in again.");
  }
  if (!firebaseKeysCache || Date.now() > firebaseKeysExpiry) {
    const response = await fetchWithTimeout("https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com", {}, 10000);
    if (!response.ok) throw new Error("Could not verify sign-in with Firebase. Please retry.");
    const data = await response.json();
    firebaseKeysCache = data.keys || [];
    const cacheControl = response.headers.get("cache-control") || "";
    const maxAge = Number(cacheControl.match(/max-age=(\\d+)/)?.[1] || 3600);
    firebaseKeysExpiry = Date.now() + Math.min(maxAge, 21600) * 1000;
  }
  const jwk = firebaseKeysCache.find(key => key.kid === header.kid);
  if (!jwk) throw new Error("Sign-in token key is not recognized. Please sign in again.");
  const publicKey = await crypto.subtle.importKey("jwk", jwk, {name:"RSASSA-PKCS1-v1_5",hash:"SHA-256"}, false, ["verify"]);
  const valid = await crypto.subtle.verify("RSASSA-PKCS1-v1_5", publicKey, decodeBase64Url(parts[2]), new TextEncoder().encode(parts[0] + "." + parts[1]));
  if (!valid) throw new Error("Sign-in token signature is invalid.");
  return claims.sub;
}

async function gemini(env, prompt) {
  const key = env.Gemini_Api_key || env.Gemini_Api_Key;
  if (!key) return { error: "Gemini_Api_key secret is not configured" };

  // Google Gemini Interactions API (current REST endpoint).
  const upstream = await fetchWithTimeout("https://generativelanguage.googleapis.com/v1beta/interactions", {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      "x-goog-api-key": key,
      "Api-Revision": "2026-05-20"
    },
    body: JSON.stringify({
      model: "gemini-3.5-flash-lite",
      input: prompt
    })
  });

  const data = await upstream.json();
  if (!upstream.ok) {
    throw new Error(data.error?.message || `Gemini Interactions request failed (${upstream.status})`);
  }

  // REST Interactions responses contain model text in model_output steps.
  const stepTexts = (data.steps || [])
    .filter(step => step.type === "model_output")
    .flatMap(step => step.content || [])
    .filter(item => item.type === "text" && typeof item.text === "string")
    .map(item => item.text);
  const reply = (data.output_text || stepTexts.join("\n")).trim();
  if (!reply) throw new Error("Gemini Interactions API returned no text. Status: " + (data.status || "unknown"));
  return { reply };
}

async function openai(env, prompt) {
  if (!(env.Openai_Api_Key || env.Open_Api_Key)) return { error: "Openai_Api_Key secret is not configured" };
  const upstream = await fetchWithTimeout("https://api.openai.com/v1/chat/completions", {
    method: "POST",
    headers: { "Content-Type": "application/json", Authorization: `Bearer ${(env.Openai_Api_Key || env.Open_Api_Key)}` },
    body: JSON.stringify({
      model: "gpt-4o-mini",
      messages: [{ role: "user", content: prompt }],
      temperature: 0.5,
      max_tokens: 3000
    })
  });
  const data = await upstream.json();
  if (!upstream.ok) throw new Error(data.error?.message || `OpenAI request failed (${upstream.status})`);
  const reply = data.choices?.[0]?.message?.content?.trim();
  if (!reply) throw new Error("OpenAI returned an empty response");
  return { reply };
}

async function generateImage(env, prompt) {
  if (!env.AI) return { error: "Free image generation is not connected. Enable the Workers AI binding named AI." };
  const result = await env.AI.run("@cf/black-forest-labs/flux-1-schnell", {
    prompt: String(prompt || "").slice(0, 2048),
    steps: 4
  });
  if (!result?.image) throw new Error("Free image provider returned no image data");
  return { imageBase64: result.image, revisedPrompt: prompt, provider: "Cloudflare Workers AI (FLUX.1 schnell)" };
}
async function searchWeb(env, query, depth = "basic", topic = "general") {
  if (!env.Tavily_Api_Key) return { error: "Tavily_Api_Key secret is not configured" };
  const response = await fetchWithTimeout("https://api.tavily.com/search", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({
      api_key: env.Tavily_Api_Key, query, search_depth: depth,
      topic, max_results: depth === "advanced" ? 8 : 6,
      ...(topic === "news" ? { time_range: "week" } : {}),
      include_answer: true, include_raw_content: false
    })
  });
  const data = await response.json();
  if (!response.ok) throw new Error(data.detail || data.error || `Search provider failed (${response.status})`);
  return {
    answer: data.answer || "",
    results: (data.results || []).map(item => ({
      title: item.title || "", url: item.url || "",
      content: item.content || "", score: item.score || 0
    }))
  };
}

async function newsSearch(env, query) {
  if (!env.News_Api_Key) return { error: "News_Api_Key secret is not configured" };
  const stopWords = new Set(["aj","aaj","kia","kya","ha","hai","hain","latest","recent","news","today","show","me","the","top","give","find","articles","article","related","to","my","your","topic","with","publication","dates","date","and","source","links","please","what","is","happening","in","pakistan"]);
  const terms = String(query || "").toLowerCase().match(/[a-z0-9]+/g) || [];
  let searchQuery = terms.filter(word => !stopWords.has(word)).join(" ").trim();
  if (!searchQuery && /pakistan/i.test(query)) searchQuery = "Pakistan";
  if (!searchQuery) searchQuery = String(query || "").trim().slice(0, 80);
  const url = new URL("https://newsapi.org/v2/everything");
  url.searchParams.set("q", searchQuery);
  url.searchParams.set("language", "en");
  url.searchParams.set("sortBy", "publishedAt");
  url.searchParams.set("pageSize", "10");
  const response = await fetchWithTimeout(url, { headers: {
    "X-Api-Key": env.News_Api_Key,
    "User-Agent": "ANIS-ONE/1.0 (news client)",
    "Accept": "application/json"
  }});
  const data = await response.json();
  if (!response.ok || data.status === "error") throw new Error(data.message || `News provider failed (${response.status})`);
  return {
    query: searchQuery,
    totalResults: data.totalResults || 0,
    articles: (data.articles || []).map(item => ({
      title: item.title || "", description: item.description || "", url: item.url || "",
      source: item.source?.name || "", publishedAt: item.publishedAt || ""
    }))
  };
}

export default {
  async fetch(request, env) {
    if (request.method === "OPTIONS") return new Response(null, { headers: cors });
    if (request.method === "GET") return json({
      status: "online", service: "ANIS ONE API",
      capabilities: {
        chat: Boolean((env.Gemini_Api_key || env.Gemini_Api_Key)),
        webSearch: Boolean(env.Tavily_Api_Key),
        deepResearch: Boolean((env.Gemini_Api_key || env.Gemini_Api_Key) && env.Tavily_Api_Key),
        openai: Boolean((env.Openai_Api_Key || env.Open_Api_Key)),
        images: Boolean(env.AI),
        freeImages: Boolean(env.AI),
        openaiImages: Boolean((env.Openai_Api_Key || env.Open_Api_Key)),
        news: Boolean(env.News_Api_Key),
        authenticationRequired: true,
        perUserRateLimit: Boolean(env.RATE_LIMITER)
      }
    });
    if (request.method !== "POST") return json({ error: "Method not allowed" }, 405);
    const requestId = request.headers.get("cf-ray") || crypto.randomUUID();
    const contentType = request.headers.get("content-type") || "";
    const contentLength = Number(request.headers.get("content-length") || 0);
    if (!contentType.toLowerCase().includes("application/json")) {
      return json({ error: "Content-Type must be application/json", requestId }, 415, requestId);
    }
    if (contentLength > 20000) {
      return json({ error: "Request body is too large", requestId }, 413, requestId);
    }
    try {
      const body = await request.json();
      const action = String(body.action || "chat").toLowerCase();
      const userId = await verifyFirebaseToken(request);
      if (env.RATE_LIMITER) {
        const cost = action === "research" || action === "image" ? 5 : (action === "search" || action === "news" ? 2 : 1);
        const limit = await env.RATE_LIMITER.limit({ key: userId, delta: cost });
        if (!limit.success) return json({ error: "You've reached the short-term request limit. Please wait a minute and try again.", code: "RATE_LIMITED", requestId }, 429, requestId);
      }
      const message = String(body.message || body.query || "").trim();
      if (!message) return json({ error: "Message is required", requestId }, 400, requestId);
      if (message.length > 12000) return json({ error: "Message is too long (12,000 characters maximum)", requestId }, 413, requestId);

      if (action === "chat") {
        // Route current-news questions through live web search before drafting the answer.
        const newsIntent = /\b(latest|breaking|news|headlines|today|current affairs|aaj|aj|khabar|khabrain)\b/i.test(message);
        if (newsIntent) {
          // Prefer the dedicated news index, then fall back to general web search.
          let live = await searchWeb(env, message, "advanced", "news");
          if (live.error) return json(live, 503);
          if (!live.results?.length) live = await searchWeb(env, message + " Pakistan latest news", "advanced", "general");
          if (live.error) return json(live, 503);
          if (!live.results?.length) {
            return json({ reply: "Live search did not return any matching news articles. Try the News tool or a more specific topic.", sources: [] });
          }
          const evidence = live.results.map((r, i) => `[${i + 1}] ${r.title}\nURL: ${r.url}\nEvidence: ${r.content}`).join("\n\n");
          const prompt = `Answer the user's current-news question using the live search evidence below. Summarize the newest relevant developments, include dates when available, distinguish confirmed facts from uncertainty, and do not invent details. If the evidence is weak or unrelated, say so clearly. Finish with a Sources list using the exact supplied titles and URLs. User question: ${message}\n\nLive search evidence:\n${evidence}`;
          const drafted = await gemini(env, prompt);
          if (drafted.error) return json(drafted, 503);
          return json({ reply: drafted.reply, sources: live.results.map(({ title, url }) => ({ title, url })), requestId }, 200, requestId);
        }
        const result = await gemini(env, message);
        return result.error ? json({ ...result, requestId }, 503, requestId) : json({ ...result, requestId }, 200, requestId);
      }
      if (action === "image") {
        const result = await generateImage(env, message);
        return result.error ? json({ ...result, requestId }, 503, requestId) : json({ ...result, requestId }, 200, requestId);
      }
      if (action === "openai") {
        const result = await openai(env, message);
        return result.error ? json({ ...result, requestId }, 503, requestId) : json({ ...result, requestId }, 200, requestId);
      }
      if (action === "search") {
        const result = await searchWeb(env, message, "basic");
        return result.error ? json({ ...result, requestId }, 503, requestId) : json({ ...result, requestId }, 200, requestId);
      }
      if (action === "news") {
        // Use Tavily's live news index for current headlines; NewsAPI's
        // language/query filters can return empty results for Roman Urdu prompts.
        const hasPakistan = /pakistan|pakistani/i.test(message);
        const topic = message.replace(/\b(aj|aaj|kia|kya|ha|hai|hain|latest|recent|news|today|headlines|show|me|the|top|give|find|what|is|happening|in|please)\b/gi, " ").replace(/\s+/g, " ").trim();
        const query = topic.length >= 3
          ? `${topic} latest news today`
          : (hasPakistan ? "Pakistan latest news today" : `${message} latest news today`);
        const live = await searchWeb(env, query, "advanced", "news");
        if (live.error) return json(live, 503);
        if (!live.results?.length) {
          return json({ reply: "No current articles were found for that topic. Try a broader topic such as Pakistan, world, technology, or sports.", sources: [] });
        }
        const evidence = live.results.map((item, i) => `[${i + 1}] ${item.title}\\nURL: ${item.url}\\n${item.content}`).join("\\n\\n");
        const drafted = await gemini(env, `Summarize these current news search results in clear, concise language. Start with the latest developments, include dates when available, do not invent facts, and cite only the supplied sources. User request: ${message}\\n\\nSearch results:\\n${evidence}`);
        if (drafted.error) return json(drafted, 503);
        return json({
          reply: drafted.reply,
          sources: live.results.filter(item => item.url && (item.url.startsWith("https://") || item.url.startsWith("http://"))).map(({ title, url }) => ({ title, url }))
        });
      }
      if (action === "research") {
        const research = await searchWeb(env, message, "advanced");
        if (research.error) return json(research, 503);
        const sourceText = research.results.map((r, i) => `[${i + 1}] ${r.title}\nURL: ${r.url}\nEvidence: ${r.content}`).join("\n\n");
        const prompt = `Prepare a careful research brief for this question: ${message}\n\nUse ONLY the supplied search evidence. Distinguish established facts from uncertainty, do not invent facts or citations, and include a Sources list using the exact URLs and titles supplied. If evidence is insufficient, say so.\n\nSearch evidence:\n${sourceText}`;
        const drafted = await gemini(env, prompt);
        if (drafted.error) return json(drafted, 503);
        return json({ reply: drafted.reply, sources: research.results.map(({ title, url }) => ({ title, url })), requestId }, 200, requestId);
      }
      return json({ error: "Unknown action. Use chat, openai, image, search, news, or research." }, 400);
    } catch (error) {
      const timedOut = error?.name === "AbortError" || String(error?.message || "").includes("upstream_timeout");
      const unauthorized = /sign in|sign-in token|invalid sign-in|unsupported sign-in/i.test(error?.message || "");
      return json({
        error: timedOut ? "AI provider timed out. Please retry." : (error?.message || "Unexpected Worker error"),
        code: unauthorized ? "UNAUTHORIZED" : (timedOut ? "UPSTREAM_TIMEOUT" : "UPSTREAM_OR_WORKER_ERROR"),
        requestId
      }, unauthorized ? 401 : (timedOut ? 504 : 502), requestId);
    }
  }
};