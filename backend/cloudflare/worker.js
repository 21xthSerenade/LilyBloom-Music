import {
  CODE_LENGTH,
  PARTY_MAX_AGE_MS,
  MAX_PARTIES,
  CREATE_RATE_PER_MINUTE,
  PRESENCE_WINDOW_MS,
  PRESENCE_MAX_ENTRIES,
  INSTALL_MAX_ENTRIES,
  CONFIG_RATE_PER_MINUTE,
  UUID_RE,
  PLATFORMS,
  nowMs,
  newCode,
  normaliseCode,
  PartyError,
  json,
  jsonError,
  isAllowedOrigin,
  corsHeaders,
  remoteConfig,
  readJsonBody,
  bearerToken,
  validateJoin,
} from "./partyCore.js";
import { invitePage } from "./workerInvite.js";

export { PartyRoom } from "./partyRoom.js";
export { normaliseCode } from "./partyCore.js";

export class Registry {
  constructor(ctx, env) {
    this.ctx = ctx;
    this.env = env;
    this.state = null;
    this.loaded = ctx.blockConcurrencyWhile(async () => {
      this.state = (await ctx.storage.get("state")) || {
        createHits: {},
        presenceHits: {},
        parties: {},
        presence: {},
        installs: {},
        configHits: {},
      };
      // State saved before remote config has no installs/configHits.
      this.state.createHits ||= {};
      this.state.presenceHits ||= {};
      this.state.parties ||= {};
      this.state.presence ||= {};
      this.state.installs ||= {};
      this.state.configHits ||= {};
    });
  }

  async save() {
    await this.ctx.storage.put("state", this.state);
  }

  allow(hits, ip, limit) {
    const now = nowMs();
    for (const [key, entry] of Object.entries(hits)) {
      if (now - entry.started >= 60000) delete hits[key];
    }
    const entry = hits[ip];
    if (!entry) {
      if (Object.keys(hits).length >= 10000) return false;
      hits[ip] = { started: now, count: 1 };
      return true;
    }
    if (entry.count >= limit) return false;
    entry.count += 1;
    return true;
  }

  pruneParties() {
    const now = nowMs();
    for (const [code, expiresAt] of Object.entries(this.state.parties)) {
      if (expiresAt <= now) delete this.state.parties[code];
    }
  }

  presenceCounts() {
    const now = nowMs();
    const counts = { online: 0, android: 0, pc: 0, browser: 0, updatedAt: now };
    for (const [id, entry] of Object.entries(this.state.presence)) {
      if (now - entry.lastMs > PRESENCE_WINDOW_MS) {
        delete this.state.presence[id];
        continue;
      }
      counts[entry.platform] += 1;
    }
    counts.online = counts.android + counts.pc + counts.browser;
    return counts;
  }

  configStats() {
    // totalUsers/totalDownloads are the unique install count.
    const installs = Object.keys(this.state.installs).length;
    return {
      totalUsers: installs,
      totalDownloads: installs,
      online: this.presenceCounts().online,
    };
  }

  async fetch(request) {
    await this.loaded;
    const url = new URL(request.url);
    const path = url.pathname;
    if (path === "/internal/allow-create" && request.method === "POST") {
      const { ip } = await request.json();
      const allowed = this.allow(this.state.createHits, ip || "unknown", CREATE_RATE_PER_MINUTE);
      await this.save();
      return json({ allowed });
    }
    if (path === "/internal/register" && request.method === "POST") {
      const { code } = await request.json();
      this.pruneParties();
      if (!this.state.parties[code] && Object.keys(this.state.parties).length >= MAX_PARTIES) {
        return json({ allowed: false });
      }
      this.state.parties[code] = nowMs() + PARTY_MAX_AGE_MS;
      await this.save();
      return json({ allowed: true });
    }
    if (path === "/unregister" && request.method === "POST") {
      const { code } = await request.json();
      delete this.state.parties[code];
      await this.save();
      return json({ ok: true });
    }
    if (path === "/internal/presence" && request.method === "POST") {
      const body = await request.json();
      if (!this.allow(this.state.presenceHits, body.ip || "unknown", 20)) {
        await this.save();
        return jsonError(429, "rate_limited", "Too many presence pings from this address.");
      }
      if (body.open) {
        if (this.state.presence[body.id] ||
            Object.keys(this.state.presence).length < PRESENCE_MAX_ENTRIES) {
          this.state.presence[body.id] = { lastMs: nowMs(), platform: body.platform };
        }
      } else {
        delete this.state.presence[body.id];
      }
      await this.save();
      return json({ intervalSec: 300 });
    }
    if (path === "/internal/config" && request.method === "GET") {
      const stats = this.configStats();
      await this.save();
      return json(stats);
    }
    if (path === "/internal/config" && request.method === "POST") {
      const body = await request.json();
      if (!this.allow(this.state.configHits, body.ip || "unknown", CONFIG_RATE_PER_MINUTE)) {
        await this.save();
        return jsonError(429, "rate_limited", "Too many config requests from this address.");
      }
      if (body.installId && !body.statsOptOut) {
        const now = nowMs();
        const existing = this.state.installs[body.installId];
        if (existing) {
          existing.lastMs = now;
          existing.platform = body.platform;
          if (body.version) existing.version = body.version;
        } else if (Object.keys(this.state.installs).length < INSTALL_MAX_ENTRIES) {
          this.state.installs[body.installId] = {
            firstMs: now,
            lastMs: now,
            platform: body.platform,
            version: body.version || "",
          };
        }
      }
      const stats = this.configStats();
      await this.save();
      return json(stats);
    }
    if (path === "/internal/stats" && request.method === "GET") {
      const counts = this.presenceCounts();
      await this.save();
      return json(counts);
    }
    if (path === "/internal/root" && request.method === "GET") {
      this.pruneParties();
      await this.save();
      return json({ parties: Object.keys(this.state.parties).length });
    }
    return jsonError(404, "not_found", "Not found.");
  }
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const path = url.pathname;
    const cors = corsHeaders(env, request);
    if (request.method === "OPTIONS") {
      const origin = request.headers.get("Origin") || "";
      if (origin && !isAllowedOrigin(env, origin)) {
        return new Response("origin not allowed", { status: 403 });
      }
      return new Response(null, { status: 204, headers: cors });
    }
    const withCors = (response) => {
      const headers = new Headers(response.headers);
      for (const [key, value] of Object.entries(cors)) headers.set(key, value);
      return new Response(response.body, { status: response.status, headers });
    };
    const registry = env.REGISTRY.getByName("registry");
    const partyStub = (code) => env.PARTY.getByName(code);
    const clientIp = request.headers.get("CF-Connecting-IP") || "unknown";

    try {
      if (path === "/" && request.method === "GET") {
        const root = await registry.fetch("https://registry.internal/internal/root");
        const { parties } = await root.json();
        return withCors(json({
          service: "lilybloom-listen-together",
          parties,
          serverMs: nowMs(),
        }));
      }
      if (path === "/healthz" && request.method === "GET") {
        return withCors(json({ ok: true, serverMs: nowMs() }));
      }
      if (path === "/api/time" && request.method === "GET") {
        return withCors(json({ serverMs: nowMs() }));
      }
      if (path === "/api/parties" && request.method === "POST") {
        const body = await readJsonBody(request);
        validateJoin(body);
        const allowResponse = await registry.fetch("https://registry.internal/internal/allow-create", {
          method: "POST",
          body: JSON.stringify({ ip: clientIp }),
        });
        const { allowed } = await allowResponse.json();
        if (!allowed) {
          return withCors(jsonError(429, "create_rate_limited",
            "You can create up to two parties per minute. Please try again shortly."));
        }
        for (let attempt = 0; attempt < 12; attempt++) {
          const code = newCode();
          const registerResponse = await registry.fetch("https://registry.internal/internal/register", {
            method: "POST",
            body: JSON.stringify({ code }),
          });
          const registration = await registerResponse.json();
          if (!registration.allowed) {
            return withCors(jsonError(503, "server_full",
              "The party server is busy. Please try again in a few minutes."));
          }
          const response = await partyStub(code).fetch("https://party.internal/internal/create", {
            method: "POST",
            body: JSON.stringify({ code, request: body }),
          });
          if (response.status !== 409) return withCors(response);
          await registry.fetch("https://registry.internal/unregister", {
            method: "POST",
            body: JSON.stringify({ code }),
          });
        }
        return withCors(jsonError(503, "code_exhausted", "Could not allocate a party code."));
      }

      const partyMatch = path.match(/^\/api\/parties\/([^/]+)(\/join|\/preview|\/leave)?$/);
      if (partyMatch) {
        const code = normaliseCode(decodeURIComponent(partyMatch[1]));
        const suffix = partyMatch[2] || "";
        if (suffix === "/join" && request.method === "POST") {
          const body = await readJsonBody(request);
          validateJoin(body);
          const response = await partyStub(code).fetch("https://party.internal/internal/join", {
            method: "POST",
            body: JSON.stringify({ request: body, rejoinToken: bearerToken(request) }),
          });
          return withCors(response);
        }
        if (suffix === "/preview" && request.method === "GET") {
          return withCors(await partyStub(code).fetch("https://party.internal/internal/preview"));
        }
        if (suffix === "/leave" && request.method === "POST") {
          if (!bearerToken(request)) {
            return withCors(jsonError(401, "unauthorized", "Missing bearer token."));
          }
          return withCors(await partyStub(code).fetch("https://party.internal/internal/leave", {
            method: "POST",
            headers: request.headers,
          }));
        }
        if (!suffix && request.method === "GET") {
          if (!bearerToken(request)) {
            return withCors(jsonError(401, "unauthorized", "Missing bearer token."));
          }
          return withCors(await partyStub(code).fetch("https://party.internal/internal/get", {
            headers: request.headers,
          }));
        }
      }

      if (path === "/api/presence" && request.method === "POST") {
        const body = await readJsonBody(request);
        const id = String(body?.id || "");
        if (!UUID_RE.test(id)) {
          return withCors(jsonError(422, "invalid_id", "id must be a UUID."));
        }
        if (!PLATFORMS.includes(body?.platform)) {
          return withCors(jsonError(422, "invalid_platform", "platform must be android, pc or browser."));
        }
        if (typeof body?.open !== "boolean") {
          return withCors(jsonError(422, "invalid_open", "open must be true or false."));
        }
        const origin = request.headers.get("Origin") || "";
        if ((body.platform === "browser") !== Boolean(origin) ||
            (origin && !isAllowedOrigin(env, origin))) {
          return withCors(jsonError(403, "origin_not_allowed",
            "Presence is only accepted from the apps and the web player."));
        }
        const response = await registry.fetch("https://registry.internal/internal/presence", {
          method: "POST",
          body: JSON.stringify({ id, platform: body.platform, open: body.open, ip: clientIp }),
        });
        return withCors(response);
      }

      if (path === "/api/config" && request.method === "GET") {
        const response = await registry.fetch("https://registry.internal/internal/config");
        return withCors(json(remoteConfig(env, await response.json())));
      }

      if (path === "/api/config" && request.method === "POST") {
        const body = await readJsonBody(request);
        if (!body || typeof body !== "object" || Array.isArray(body)) {
          return withCors(jsonError(422, "validation_error", "Body must be a JSON object."));
        }
        if (!PLATFORMS.includes(body.platform)) {
          return withCors(jsonError(422, "invalid_platform", "platform must be android, pc or browser."));
        }
        let installId = body.installId == null ? "" : body.installId;
        if (typeof installId !== "string" || (installId && !UUID_RE.test(installId))) {
          return withCors(jsonError(422, "invalid_id", "installId must be a UUID."));
        }
        installId = installId.toLowerCase();
        if (body.version != null && typeof body.version !== "string") {
          return withCors(jsonError(422, "validation_error", "version must be a string."));
        }
        if (body.statsOptOut != null && typeof body.statsOptOut !== "boolean") {
          return withCors(jsonError(422, "validation_error", "statsOptOut must be true or false."));
        }
        const origin = request.headers.get("Origin") || "";
        if ((body.platform === "browser") !== Boolean(origin) ||
            (origin && !isAllowedOrigin(env, origin))) {
          return withCors(jsonError(403, "origin_not_allowed",
            "Config is only accepted from the apps and the web player."));
        }
        const response = await registry.fetch("https://registry.internal/internal/config", {
          method: "POST",
          body: JSON.stringify({
            ip: clientIp,
            installId,
            platform: body.platform,
            version: String(body.version || "").trim().slice(0, 64),
            statsOptOut: body.statsOptOut === true,
          }),
        });
        if (!response.ok) return withCors(response);
        return withCors(json(remoteConfig(env, await response.json())));
      }

      if (path === "/api/stats/live" && request.method === "GET") {
        const response = await registry.fetch("https://registry.internal/internal/stats");
        const counts = await response.json();
        return json(counts, 200, {
          "Access-Control-Allow-Origin": "*",
          "Cache-Control": "public, max-age=15",
        });
      }

      if (path === "/api/stats/live/badge.svg" && request.method === "GET") {
        const response = await registry.fetch("https://registry.internal/internal/stats");
        const counts = await response.json();
        const value = String(counts.online);
        const valueWidth = 8.25 * value.length + 24;
        const width = 124.25 + valueWidth;
        const svg = `<svg xmlns="http://www.w3.org/2000/svg" width="${width}" height="28" role="img" aria-label="LISTENING NOW: ${value}"><title>LISTENING NOW: ${value}</title><g shape-rendering="crispEdges"><rect width="124.25" height="28" fill="#0d1117"/><rect x="124.25" width="${valueWidth}" height="28" fill="#fb4f67"/></g><g fill="#fff" text-anchor="middle" font-family="Verdana,Geneva,DejaVu Sans,sans-serif" text-rendering="geometricPrecision" font-size="100"><text transform="scale(.1)" x="621.25" y="175" textLength="1002.5">LISTENING NOW</text><text transform="scale(.1)" x="${(124.25 + valueWidth / 2) * 10}" y="175" textLength="${82.5 * value.length}" font-weight="bold">${value}</text></g></svg>`;
        return new Response(svg, {
          headers: {
            "Access-Control-Allow-Origin": "*",
            "Content-Type": "image/svg+xml;charset=utf-8",
            "Cache-Control": "no-cache, no-store, must-revalidate, max-age=0",
          },
        });
      }

      const inviteMatch = path.match(/^\/invite\/([^/]+)$/);
      if (inviteMatch && request.method === "GET") {
        const rawCode = decodeURIComponent(inviteMatch[1]);
        const code = normaliseCode(rawCode);
        const origin = env.JAM_PUBLIC_ORIGIN || url.origin;
        if (code.length !== CODE_LENGTH) {
          return new Response(invitePage({ code: rawCode, origin, active: false }), {
            status: 400,
            headers: { "Content-Type": "text/html; charset=utf-8" },
          });
        }
        const response = await partyStub(code).fetch("https://party.internal/internal/invite");
        if (!response.ok) {
          return new Response(invitePage({ code, origin, active: false }), {
            status: 404,
            headers: { "Content-Type": "text/html; charset=utf-8" },
          });
        }
        const info = await response.json();
        return new Response(invitePage({
          code,
          origin,
          active: true,
          memberCount: info.memberCount,
          title: info.title,
          artist: info.artist,
        }), { headers: { "Content-Type": "text/html; charset=utf-8" } });
      }

      const wsMatch = path.match(/^\/ws\/parties\/([^/]+)$/);
      if (wsMatch && request.method === "GET") {
        const code = normaliseCode(decodeURIComponent(wsMatch[1]));
        return partyStub(code).fetch("https://party.internal/internal/ws", {
          headers: request.headers,
        });
      }

      return withCors(jsonError(404, "not_found", "Not found."));
    } catch (error) {
      if (error instanceof PartyError) {
        return withCors(jsonError(error.status, error.code, error.message));
      }
      throw error;
    }
  },
};
