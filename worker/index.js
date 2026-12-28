const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type"
};
const json = (data, status = 200) => new Response(JSON.stringify(data), {
  status, headers: { ...cors, "Content-Type": "application/json; charset=utf-8" }
});
const textOf = (data) => data?.candidates?.[0]?.content?.parts?.map(p => p.text || "").join("").trim() || "";

async function askGemini(env, prompt) {
  if (!env.Gemini_Api_key) throw new Error("Gemini API secret is not configured. Add Gemini_Api_key in Worker secrets.");
  const response = await fetch("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent", {
    method: "POST",
    headers: { "Content-Type": "application/json", "x-goog-api-key": env.Gemini_Api_key },
    body: JSON.stringify({
      contents: [{ role: "user", parts: [{ text: prompt }] }],
      generationConfig: { temperature: 0.6, maxOutputTokens: 2500 }
    })
  });
  const data = await response.json();
  if (!response.ok) throw new Error(data.error?.message || `Gemini request failed (${response.status})`);
  const answer = textOf(data);
  if (!answer) throw new Error("Gemini returned an empty response.");
  return answer;
}

async function tavilySearch(env, query, depth = "basic") {
  if (!env.TAVILY_API_KEY) throw new Error("Web Search needs the TAVILY_API_KEY Worker secret.");
  const response = await fetch("https://api.tavily.com/search", {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({
      api_key: env.TAVILY_API_KEY,
      query,
      search_depth: depth,
      topic: "general",
      max_results: depth === "advanced" ? 8 : 5,
      include_answer: true,
      include_raw_content: false
    })
  });
  const data = await response.json();
  if (!response.ok) throw new Error(data.detail || data.error || `Search provider failed (${response.status})`);
  return data;
}

export default {
  async fetch(request, env) {
    if (request.method === "OPTIONS") return new Response(null, { headers: cors });
    if (request.method === "GET") return json({
      status: "online",
      service: "ANIS ONE API",
      capabilities: ["chat", "search", "research"],
      setup: {
        gemini: Boolean(env.Gemini_Api_key),
        webSearch: Boolean(env.TAVILY_API_KEY)
      }
    });
    if (request.method !== "POST") return json({ error: "Method not allowed" }, 405);

    try {
      const body = await request.json();
      const message = String(body.message || body.query || "").trim();
      const action = String(body.action || "chat").toLowerCase();
      if (!message) return json({ error: "Message is required." }, 400);
      if (message.length > 12000) return json({ error: "Message is too long (maximum 12,000 characters)." }, 413);

      if (action === "chat") {
        return json({ reply: await askGemini(env, message) });
      }

      if (action === "search") {
        const data = await tavilySearch(env, message, "basic");
        return json({
          answer: data.answer || "",
          results: (data.results || []).map(item => ({
            title: item.title || "",
            url: item.url || "",
            content: item.content || "",
            score: item.score ?? null
          }))
        });
      }

      if (action === "research") {
        const data = await tavilySearch(env, message, "advanced");
        const sources = (data.results || []).map((item, index) => ({
          number: index + 1,
          title: item.title || "Untitled source",
          url: item.url || "",
          content: String(item.content || "").slice(0, 3500)
        }));
        if (!sources.length) return json({ error: "No research sources were returned. Try a more specific question." }, 502);
        const report = await askGemini(env,
          "You are the ANIS ONE Deep Research assistant. Write a careful, structured report answering the user's question. Separate established facts from uncertainty, do not invent facts or sources, and cite claims using [1], [2] matching the supplied source list. End with a Sources section containing each supplied title and URL. If evidence is insufficient, say so.\n\nQUESTION:\n" +
          message + "\n\nRESEARCH SOURCES:\n" + JSON.stringify(sources)
        );
        return json({ report, sources });
      }

      return json({ error: "Unknown action. Supported actions: chat, search, research." }, 400);
    } catch (error) {
      const message = error?.message || "Unexpected Worker error.";
      const status = /not configured|needs the .* secret/i.test(message) ? 503 : 502;
      return json({ error: message }, status);
    }
  }
};