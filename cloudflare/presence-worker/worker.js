const SESSION_TTL_MS = 120_000;
const MAX_SESSIONS = 50_000;
const SESSION_ID_REGEX = /^[a-zA-Z0-9_-]{8,64}$/;

const CORS_HEADERS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "GET, POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type",
};

function jsonResponse(data, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Cache-Control": "no-store",
      ...CORS_HEADERS,
    },
  });
}

export default {
  async fetch(request, env) {
    if (request.method === "OPTIONS") {
      return new Response(null, { status: 204, headers: CORS_HEADERS });
    }

    const url = new URL(request.url);
    if (
      url.pathname !== "/heartbeat" &&
      url.pathname !== "/leave" &&
      url.pathname !== "/count"
    ) {
      return jsonResponse({ error: "Not found" }, 404);
    }

    const stubId = env.PRESENCE.idFromName("global");
    const stub = env.PRESENCE.get(stubId);
    return stub.fetch(request);
  },
};

export class PresenceCounter {
  constructor(state) {
    this.state = state;
    this.sessions = new Map();
  }

  prune(now) {
    for (const [id, lastSeen] of this.sessions) {
      if (now - lastSeen > SESSION_TTL_MS) {
        this.sessions.delete(id);
      }
    }
  }

  async parseSessionId(request) {
    const contentLength = Number(request.headers.get("content-length") || "0");
    if (contentLength > 256) return null;
    try {
      const body = await request.json();
      const id = typeof body?.id === "string" ? body.id.trim() : "";
      return SESSION_ID_REGEX.test(id) ? id : null;
    } catch {
      return null;
    }
  }

  async fetch(request) {
    const url = new URL(request.url);
    const now = Date.now();
    this.prune(now);

    if (request.method === "GET" && url.pathname === "/count") {
      return jsonResponse({
        online: this.sessions.size,
        ttlSeconds: Math.floor(SESSION_TTL_MS / 1000),
      });
    }

    if (request.method === "POST" && url.pathname === "/heartbeat") {
      const id = await this.parseSessionId(request);
      if (!id) {
        return jsonResponse({ error: "Invalid session id" }, 400);
      }
      if (!this.sessions.has(id) && this.sessions.size >= MAX_SESSIONS) {
        return jsonResponse({ error: "Capacity reached" }, 429);
      }
      this.sessions.set(id, now);
      return jsonResponse({
        online: this.sessions.size,
        ttlSeconds: Math.floor(SESSION_TTL_MS / 1000),
      });
    }

    if (request.method === "POST" && url.pathname === "/leave") {
      const id = await this.parseSessionId(request);
      if (id) {
        this.sessions.delete(id);
      }
      return jsonResponse({
        online: this.sessions.size,
        ttlSeconds: Math.floor(SESSION_TTL_MS / 1000),
      });
    }

    return jsonResponse({ error: "Method not allowed" }, 405);
  }
}
