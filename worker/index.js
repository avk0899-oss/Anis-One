const cors = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type"
};
const json = (data, status = 200) => new Response(JSON.stringify(data), {
  status, headers: { ...cors, "Content-Type": "application/json; charset=utf-8" }
});
export default {
  async fetch(request, env) {
    if (request.method === "OPTIONS") return new Response(null, { headers: cors });
    if (request.method === "GET") return json({ status: "online", service: "ANIS ONE API" });
    if (request.method !== "POST") return json({ error: "Method not allowed" }, 405);
    try {
      const body = await request.json();
      const message = String(body.message || body.query || "").trim();
      if (!message) return json({ error: "Message is required" }, 400);
      if (!env.Gemini_Api_key) return json({ error: "Gemini API secret is not configured on the Worker" }, 503);
      const upstream = await fetch("https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent", {
        method: "POST",
        headers: { "Content-Type": "application/json", "x-goog-api-key": env.Gemini_Api_key },
        body: JSON.stringify({ contents: [{ role: "user", parts: [{ text: message }] }], generationConfig: { temperature: 0.7, maxOutputTokens: 2048 } })
      });
      const data = await upstream.json();
      if (!upstream.ok) return json({ error: data.error?.message || `Gemini request failed (${upstream.status})` }, 502);
      const reply = data.candidates?.[0]?.content?.parts?.map(p => p.text || "").join("").trim();
      if (!reply) return json({ error: "Gemini returned an empty response" }, 502);
      return json({ reply });
    } catch (error) {
      return json({ error: error?.message || "Unexpected Worker error" }, 500);
    }
  }
};