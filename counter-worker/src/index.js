const cors = {
  "Access-Control-Allow-Origin": "https://lemonn-p56s.onrender.com",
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
    if (request.method === "OPTIONS") return new Response(null, { headers: cors });
    if (url.pathname === "/api/count" && request.method === "GET") {
      const row = await env.DB.prepare("SELECT clicks FROM download_counts WHERE id = ?").bind("macos").first();
      return json({ clicks: Number(row?.clicks || 0) });
    }
    if (url.pathname === "/api/click" && request.method === "POST") {
      const origin = request.headers.get("Origin");
      if (origin !== "https://lemonn-p56s.onrender.com") return json({ error: "origin_not_allowed" }, 403);
      await env.DB.prepare("UPDATE download_counts SET clicks = clicks + 1, updated_at = CURRENT_TIMESTAMP WHERE id = ?").bind("macos").run();
      const row = await env.DB.prepare("SELECT clicks FROM download_counts WHERE id = ?").bind("macos").first();
      return json({ clicks: Number(row?.clicks || 0) });
    }
    return json({ error: "not_found" }, 404);
  }
};