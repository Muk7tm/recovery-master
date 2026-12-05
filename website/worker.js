// Serves the website and the APK from the SITE KV namespace.
// PUT /__upload/<path> only works while an UPLOAD_TOKEN secret is bound; deploy without it to lock uploads.

const TYPES = {
  html: "text/html; charset=utf-8",
  css: "text/css; charset=utf-8",
  js: "text/javascript; charset=utf-8",
  svg: "image/svg+xml",
  apk: "application/vnd.android.package-archive",
};

const SECURITY = {
  "X-Content-Type-Options": "nosniff",
  "Referrer-Policy": "strict-origin-when-cross-origin",
  "Permissions-Policy": "camera=(), microphone=(), geolocation=()",
  "Content-Security-Policy":
    "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline' https://fonts.googleapis.com; " +
    "font-src https://fonts.gstatic.com; img-src 'self' data:; connect-src 'self'; frame-ancestors 'none'; base-uri 'self'; form-action 'none'",
};

function sameToken(a, b) {
  if (!a || !b || a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);

    if (url.pathname.startsWith("/__upload/")) {
      if (request.method !== "PUT" || !sameToken(request.headers.get("x-upload-token"), env.UPLOAD_TOKEN)) {
        return new Response("Not found", { status: 404 });
      }
      const key = "/" + url.pathname.slice("/__upload/".length);
      const body = await request.arrayBuffer();
      await env.SITE.put(key, body);
      return Response.json({ key, bytes: body.byteLength });
    }

    if (request.method !== "GET" && request.method !== "HEAD") {
      return new Response("Method not allowed", { status: 405, headers: { Allow: "GET, HEAD" } });
    }

    const path = url.pathname === "/" ? "/index.html" : url.pathname;
    const value = await env.SITE.get(path, { type: "stream" });
    if (!value) {
      return new Response("Not found", { status: 404, headers: { "Content-Type": "text/plain; charset=utf-8", ...SECURITY } });
    }

    const ext = path.slice(path.lastIndexOf(".") + 1).toLowerCase();
    const headers = new Headers(SECURITY);
    headers.set("Content-Type", TYPES[ext] || "application/octet-stream");
    if (ext === "html") headers.set("Cache-Control", "no-cache");
    else if (ext === "apk") {
      headers.set("Cache-Control", "public, max-age=300");
      headers.set("Content-Disposition", 'attachment; filename="RecoveryMaster.apk"');
    } else headers.set("Cache-Control", "public, max-age=3600, must-revalidate");

    return new Response(request.method === "HEAD" ? null : value, { headers });
  },
};
