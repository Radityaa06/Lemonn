const allowedOrigin = "https://lemonn-p56s.onrender.com";
const cors = {
  "Access-Control-Allow-Origin": allowedOrigin,
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type",
  "Vary": "Origin"
};
function json(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "Content-Type": "application/json; charset=utf-8", ...cors, "Cache-Control": "no-store" }
  });
}
export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (request.headers.get("Origin") && request.headers.get("Origin") !== allowedOrigin) return json({ error: "origin_not_allowed" }, 403);
    if (request.method === "OPTIONS") return new Response(null, { headers: cors });
    if (url.pathname === "/api/count" && request.method === "GET") {
      const row = await env.DB.prepare("SELECT clicks FROM download_counts WHERE id = ?").bind("macos").first();
      return json({ clicks: Number(row?.clicks || 0) });
    }
    if (url.pathname === "/api/click" && request.method === "POST") {
      await env.DB.prepare("UPDATE download_counts SET clicks = clicks + 1, updated_at = CURRENT_TIMESTAMP WHERE id = ?").bind("macos").run();
      const row = await env.DB.prepare("SELECT clicks FROM download_counts WHERE id = ?").bind("macos").first();
      return json({ clicks: Number(row?.clicks || 0) });
    }
    if (url.pathname === "/api/support" && request.method === "POST") {
      let body;
      try { body = await request.json(); } catch { return json({ error: "invalid_json" }, 400); }
      if (typeof body.website !== "undefined" && String(body.website).trim()) return json({ ok: true });
      const category = String(body.category || "Other").trim().slice(0, 40);
      const message = String(body.message || "").trim();
      const email = String(body.email || "").trim();
      if (message.length < 10 || message.length > 3000) return json({ error: "message_length" }, 400);
      if (email.length > 254 || (email && !/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email))) return json({ error: "invalid_email" }, 400);
      await env.DB.prepare("INSERT INTO support_queries (category, message, email) VALUES (?, ?, ?)").bind(category, message, email || null).run();
      return json({ ok: true });
    }
    return json({ error: "not_found" }, 404);
  }
};