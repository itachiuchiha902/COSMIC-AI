/**
 * LEGEND Universal AI Account & Pages 24/7 Cloud Worker
 * Deployable on Cloudflare Workers (with KV binding `LEGEND_KV`) or Node 18+.
 *
 * Environment / Secrets (set via `wrangler secret put` or Node env):
 * - CLOUD_RELAY_SECRET : Bearer token shared with Android Cloud Relay config
 * - GEMINI_API_KEY / AI_API_KEY : Optional server-side AI key for 24/7 offline webhook auto-replies
 * - AI_MODEL_URL : Defaults to Gemini generateContent or OpenAI-compatible chat/completions
 */

const memoryFallback = new Map();

async function kvGetJson(env, key, fallback) {
  if (env?.LEGEND_KV) {
    const raw = await env.LEGEND_KV.get(key);
    return raw ? JSON.parse(raw) : fallback;
  }
  return memoryFallback.has(key) ? memoryFallback.get(key) : fallback;
}

async function kvPutJson(env, key, value) {
  if (env?.LEGEND_KV) {
    await env.LEGEND_KV.put(key, JSON.stringify(value));
  } else {
    memoryFallback.set(key, value);
  }
}

function constantTimeEquals(a, b) {
  if (!a || !b || a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}

async function hmacSha256(secret, bodyBytes, encoding = "hex") {
  const key = await crypto.subtle.importKey(
    "raw",
    new TextEncoder().encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const sig = new Uint8Array(await crypto.subtle.sign("HMAC", key, bodyBytes));
  if (encoding === "base64") {
    let bin = "";
    sig.forEach((b) => { bin += String.fromCharCode(b); });
    return btoa(bin);
  }
  return Array.from(sig).map((b) => b.toString(16).padStart(2, "0")).join("");
}

async function verifyPlatformWebhook(platform, secret, rawBytes, headers) {
  if (!secret) return false;
  const p = String(platform || "").toUpperCase();
  if (p === "TELEGRAM") {
    return constantTimeEquals(secret, headers.get("x-telegram-bot-api-secret-token") || "");
  }
  if (p === "SHOPIFY") {
    const expected = await hmacSha256(secret, rawBytes, "base64");
    return constantTimeEquals(expected, headers.get("x-shopify-hmac-sha256") || "");
  }
  if (p === "X_TWITTER") {
    const expected = await hmacSha256(secret, rawBytes, "base64");
    const got = (headers.get("x-twitter-webhooks-signature") || "").replace(/^sha256=/, "");
    return constantTimeEquals(expected, got);
  }
  const gotHex = (
    headers.get("x-hub-signature-256") ||
    headers.get("x-legend-signature-256") ||
    headers.get("x-webhook-signature") ||
    ""
  ).replace(/^sha256=/, "").toLowerCase();
  const expectedHex = (await hmacSha256(secret, rawBytes, "hex")).toLowerCase();
  return constantTimeEquals(expectedHex, gotHex);
}

async function generateCloudAiReply(env, account, senderName, messageText) {
  const apiKey = env?.GEMINI_API_KEY || env?.AI_API_KEY || "";
  if (!apiKey) return "";
  const prompt = `You are managing ${account.platform} (${account.handle || account.id}). Style: ${account.brandVoicePrompt || "Warm, helpful, concise."}\nWrite a 1-2 sentence reply to ${senderName}: "${messageText}"`;
  const endpoint = `https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=${encodeURIComponent(apiKey)}`;
  const resp = await fetch(endpoint, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ contents: [{ role: "user", parts: [{ text: prompt }] }] }),
  });
  if (!resp.ok) return "";
  const data = await resp.json();
  return data?.candidates?.[0]?.content?.parts?.[0]?.text?.trim() || "";
}

async function dispatchPlatformPublish(account, job) {
  const p = String(account.platform || job.platform || "").toUpperCase();
  const token = account.accessToken || "";
  if (!token) return { ok: false, httpStatus: 401, retryable: false, error: "Missing OAuth/API token on worker" };
  const base = (account.apiBaseUrl || "").replace(/\/+$/, "");

  if (p === "TELEGRAM") {
    const chatId = account.externalAccountId || account.handle;
    const r = await fetch(`${base || "https://api.telegram.org"}/bot${token}/sendMessage`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ chat_id: chatId, text: job.contentText }),
    });
    const j = await r.json().catch(() => ({}));
    return { ok: r.ok, httpStatus: r.status, externalId: String(j?.result?.message_id || ""), error: r.ok ? "" : JSON.stringify(j), retryable: r.status >= 500 || r.status === 429 };
  }

  if (p === "X_TWITTER") {
    const r = await fetch("https://api.x.com/2/tweets", {
      method: "POST",
      headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
      body: JSON.stringify({ text: String(job.contentText || "").slice(0, 280) }),
    });
    const j = await r.json().catch(() => ({}));
    return { ok: r.ok, httpStatus: r.status, externalId: String(j?.data?.id || ""), error: r.ok ? "" : JSON.stringify(j), retryable: r.status >= 500 || r.status === 429 };
  }

  if (p === "FACEBOOK" || p === "INSTAGRAM") {
    const targetId = account.externalAccountId || "me";
    const endpoint = p === "FACEBOOK"
      ? `${base || "https://graph.facebook.com/v21.0"}/${targetId}/feed`
      : `${base || "https://graph.instagram.com/v21.0"}/${targetId}/media`;
    const payload = p === "FACEBOOK"
      ? { message: job.contentText }
      : { image_url: job.mediaUrl, caption: job.contentText };
    const r = await fetch(endpoint, {
      method: "POST",
      headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
      body: JSON.stringify(payload),
    });
    const j = await r.json().catch(() => ({}));
    if (p === "INSTAGRAM" && r.ok && j?.id) {
      const pub = await fetch(`${base || "https://graph.instagram.com/v21.0"}/${targetId}/media_publish`, {
        method: "POST",
        headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
        body: JSON.stringify({ creation_id: j.id }),
      });
      const pj = await pub.json().catch(() => ({}));
      return { ok: pub.ok, httpStatus: pub.status, externalId: String(pj?.id || j.id), error: pub.ok ? "" : JSON.stringify(pj), retryable: pub.status >= 500 };
    }
    return { ok: r.ok, httpStatus: r.status, externalId: String(j?.id || ""), error: r.ok ? "" : JSON.stringify(j), retryable: r.status >= 500 || r.status === 429 };
  }

  if (p === "WORDPRESS") {
    const r = await fetch(`${base}/posts`, {
      method: "POST",
      headers: { Authorization: `Bearer ${token}`, "Content-Type": "application/json" },
      body: JSON.stringify({ title: job.title || "Scheduled Update", content: job.contentText, status: "publish" }),
    });
    const j = await r.json().catch(() => ({}));
    return { ok: r.ok, httpStatus: r.status, externalId: String(j?.id || ""), error: r.ok ? "" : JSON.stringify(j), retryable: r.status >= 500 };
  }

  return { ok: false, httpStatus: 400, retryable: false, error: `Unsupported cloud worker action for ${p}` };
}

async function processDueWorkerJobs(env) {
  const accounts = await kvGetJson(env, "accounts", []);
  const jobs = await kvGetJson(env, "jobs", []);
  const now = Date.now();
  let changed = false;

  for (const job of jobs) {
    if ((job.status !== "PENDING" && job.status !== "RETRYING") || job.scheduledAtMs > now) continue;
    changed = true;
    const account = accounts.find((a) => a.id === job.accountId);
    if (!account) {
      job.status = "FAILED";
      job.lastError = "Account not synced to cloud worker";
      continue;
    }
    const res = await dispatchPlatformPublish(account, job);
    if (res.ok) {
      job.status = "COMPLETED";
      job.externalConfirmationId = res.externalId || "";
      job.lastError = "";
    } else {
      const retry = (job.retryCount || 0) + 1;
      if (res.retryable && retry <= (job.maxRetries || 3)) {
        job.status = "RETRYING";
        job.retryCount = retry;
        job.scheduledAtMs = now + Math.pow(2, retry - 1) * 120000;
        job.lastError = res.error;
      } else {
        job.status = "FAILED";
        job.lastError = res.error;
      }
    }
  }
  if (changed) await kvPutJson(env, "jobs", jobs);
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const json = (obj, status = 200) => new Response(JSON.stringify(obj), { status, headers: { "Content-Type": "application/json" } });

    if (request.method === "GET" && url.pathname === "/api/health") {
      return json({ ok: true, service: "legend-universal-account-worker", ts: Date.now() });
    }

    // Platform webhook verification challenge (Meta Hub Challenge)
    if (request.method === "GET" && url.pathname.startsWith("/webhooks/")) {
      const challenge = url.searchParams.get("hub.challenge");
      const verifyTok = url.searchParams.get("hub.verify_token");
      if (challenge && constantTimeEquals(verifyTok || "", env?.WEBHOOK_VERIFY_TOKEN || "")) {
        return new Response(challenge, { status: 200 });
      }
      return json({ error: "Verification token mismatch" }, 403);
    }

    // Authenticated Cloud Relay routes
    if (url.pathname.startsWith("/api/")) {
      const auth = (request.headers.get("authorization") || "").replace(/^Bearer\s+/i, "").trim();
      if (!env?.CLOUD_RELAY_SECRET || !constantTimeEquals(auth, env.CLOUD_RELAY_SECRET)) {
        return json({ error: "Unauthorized" }, 401);
      }

      if (request.method === "POST" && url.pathname === "/api/sync") {
        const body = await request.json();
        const accounts = Array.isArray(body.accounts) ? body.accounts : [];
        const incomingJobs = Array.isArray(body.jobs) ? body.jobs.map((j) => ({ ...j, status: "PENDING" })) : [];
        await kvPutJson(env, "accounts", accounts);
        const existingJobs = await kvGetJson(env, "jobs", []);
        const merged = [...incomingJobs, ...existingJobs.filter((ej) => !incomingJobs.some((ij) => ij.id === ej.id))].slice(0, 120);
        await kvPutJson(env, "jobs", merged);
        return json({ ok: true, syncedAccounts: accounts.length, queuedJobs: incomingJobs.length });
      }

      if (request.method === "GET" && url.pathname === "/api/webhooks/pending") {
        const events = await kvGetJson(env, "webhook_events", []);
        return json({ ok: true, events });
      }
    }

    // Incoming official platform webhooks -> HMAC verify -> AI auto-reply 24/7
    const whMatch = url.pathname.match(/^\/webhooks\/([^/]+)\/([^/]+)$/);
    if (request.method === "POST" && whMatch) {
      const [, platform, accountId] = whMatch;
      const rawBytes = new Uint8Array(await request.arrayBuffer());
      const accounts = await kvGetJson(env, "accounts", []);
      const account = accounts.find((a) => a.id === accountId);
      if (!account) return json({ error: "Unknown account" }, 404);

      const verified = await verifyPlatformWebhook(platform, account.webhookSecret, rawBytes, request.headers);
      if (!verified) return json({ error: "Invalid webhook signature" }, 401);

      const payload = JSON.parse(new TextDecoder().decode(rawBytes));
      const senderId = String(payload.senderId || payload?.entry?.[0]?.messaging?.[0]?.sender?.id || payload?.message?.chat?.id || "");
      const senderName = String(payload.senderName || payload?.message?.from?.first_name || senderId || "User");
      const messageText = String(payload.messageText || payload?.entry?.[0]?.messaging?.[0]?.message?.text || payload?.message?.text || "");

      let aiReplyText = "";
      let status = "RECEIVED";
      if (account.allowAutoReply && messageText) {
        aiReplyText = await generateCloudAiReply(env, account, senderName, messageText);
        if (aiReplyText && senderId) {
          const sendRes = await dispatchPlatformPublish(account, { contentText: aiReplyText, recipientId: senderId });
          status = sendRes.ok ? "REPLIED" : "FAILED";
        }
      }

      const events = await kvGetJson(env, "webhook_events", []);
      events.unshift({
        id: `whk_${Date.now()}`,
        accountId,
        platform: String(platform).toUpperCase(),
        senderId,
        senderName,
        messageText,
        signatureVerified: true,
        aiReplyText,
        status,
        receivedAtMs: Date.now(),
      });
      await kvPutJson(env, "webhook_events", events.slice(0, 80));
      return json({ ok: true, verified: true, status, aiReplyText });
    }

    return json({ error: "Not found" }, 404);
  },

  async scheduled(_event, env, ctx) {
    ctx.waitUntil(processDueWorkerJobs(env));
  },
};
