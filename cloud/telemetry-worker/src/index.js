/**
 * Cloudflare Worker — безопасный приёмник логов неисправностей от ТВ-приложений New Smart.
 *
 * Зачем нужен этот слой:
 * - В APK никогда не хранится GitHub-токен (токен лежит в зашифрованных Secrets Cloudflare).
 * - Проверяет HMAC-SHA256 подпись (X-NewSmart-Signature + X-NewSmart-Timestamp) и размер тела.
 * - Повторно вырезает любые случайные API-ключи / токены / email.
 * - Дедуплицирует сбои по fingerprint: если открытый Issue уже существует, добавляет комментарий +1,
 *   а если сбой новый — создаёт GitHub Issue с меткой `auto-bug`, который автоматически подхватывает
 *   облачный ИИ-агент GitHub Actions (cloud-ai-fixer.yml).
 *
 * Необходимые Secrets (wrangler secret put):
 *   - GITHUB_TOKEN       : Fine-grained PAT с правами Issues: Read & Write для Wladawa/new-smart-tv
 *   - APP_SHARED_SECRET  : Общий секрет для HMAC-подписи (такой же как DIAGNOSTICS_APP_SECRET в APK)
 */

const SECRET_PATTERNS = [
  [/AIza[0-9A-Za-z_\-]{20,}/g, "[REDACTED_GOOGLE_KEY]"],
  [/AQ\.[0-9A-Za-z_\-]{20,}/g, "[REDACTED_GOOGLE_KEY]"],
  [/gh[pousr]_[0-9A-Za-z_]{20,}/g, "[REDACTED_GH_TOKEN]"],
  [/github_pat_[0-9A-Za-z_]{20,}/g, "[REDACTED_GH_PAT]"],
  [/sk-[0-9A-Za-z_\-]{16,}/g, "[REDACTED_API_KEY]"],
  [/(Bearer\s+)[0-9A-Za-z._\-]{12,}/gi, "$1[REDACTED_TOKEN]"],
  [/([?&](?:key|api_key|apikey|token|secret|password|auth)=)[^&\s"']+/gi, "$1[REDACTED]"],
  [/[A-Za-z0-9._%+\-]+@[A-Za-z0-9.\-]+\.[A-Za-z]{2,}/g, "[REDACTED_EMAIL]"],
];

function redact(value, maxLen = 8000) {
  let s = String(value ?? "");
  for (const [re, rep] of SECRET_PATTERNS) {
    s = s.replace(re, rep);
  }
  return s.length > maxLen ? s.slice(0, maxLen) + "\n...[truncated]" : s;
}

function timingSafeEqualHex(a, b) {
  if (!a || !b || a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) {
    diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  }
  return diff === 0;
}

async function verifyHmac(timestampSec, bodyText, signatureHex, secret) {
  if (!secret) return true; // Если секрет не задан — допускаем (для локальной отладки)
  const tsNum = Number(timestampSec);
  const nowSec = Math.floor(Date.now() / 1000);
  if (!Number.isFinite(tsNum) || Math.abs(nowSec - tsNum) > 900) {
    return false;
  }
  const enc = new TextEncoder();
  const key = await crypto.subtle.importKey(
    "raw",
    enc.encode(secret),
    { name: "HMAC", hash: "SHA-256" },
    false,
    ["sign"]
  );
  const sigBuf = await crypto.subtle.sign("HMAC", key, enc.encode(`${timestampSec}.${bodyText}`));
  const expectedHex = [...new Uint8Array(sigBuf)]
    .map((b) => b.toString(16).padStart(2, "0"))
    .join("");
  return timingSafeEqualHex(expectedHex, (signatureHex || "").toLowerCase());
}

function jsonResponse(obj, status = 200) {
  return new Response(JSON.stringify(obj), {
    status,
    headers: {
      "Content-Type": "application/json; charset=utf-8",
      "Access-Control-Allow-Origin": "*",
    },
  });
}

function ghHeaders(token) {
  return {
    Authorization: `Bearer ${token}`,
    Accept: "application/vnd.github+json",
    "User-Agent": "NewSmart-Telemetry-Worker/1.0",
    "X-GitHub-Api-Version": "2022-11-28",
    "Content-Type": "application/json; charset=utf-8",
  };
}

function formatIssueBody(report) {
  const d = report.device || {};
  const crumbs = Array.isArray(report.breadcrumbs) ? report.breadcrumbs.slice(-30) : [];
  const lines = [
    `<!-- new-smart-fingerprint:${redact(report.fingerprint, 32)} -->`,
    `### Автоматический отчёт о неисправности New Smart`,
    "",
    `| Параметр | Значение |`,
    `|---|---|`,
    `| **Fingerprint** | \`${redact(report.fingerprint, 32)}\` |`,
    `| **Версия приложения** | \`v${redact(report.app_version, 24)}\` (code \`${Number(report.version_code) || 0}\`) |`,
    `| **Критичность / Категория** | \`${redact(report.severity, 24)}\` / \`${redact(report.category, 32)}\` / \`${redact(report.code, 64)}\` |`,
    `| **Устройство** | \`${redact(d.manufacturer, 40)} ${redact(d.model, 48)}\` (\`${redact(d.device, 32)}\`) |`,
    `| **Android / Сборка** | Android \`${redact(d.android_release, 16)}\` (API \`${Number(d.api_level) || 0}\`), \`${redact(d.build_display, 80)}\` |`,
    `| **ОС / Форм-фактор / Профиль** | \`${redact(d.os_kind, 24)}\` / \`${redact(d.form_factor, 24)}\` / \`${redact(d.hardware_tier, 24)}\` |`,
    `| **Память (ОЗУ / Свободно)** | \`${Number(d.total_ram_mb) || 0} МБ\` / \`${Number(d.free_storage_mb) || 0} МБ\` |`,
    `| **Спец. возможности / Home** | Accessibility: \`${Boolean(d.accessibility_enabled)}\`, Home: \`${redact(d.resolved_home_pkg, 80)}\` |`,
    `| **Время (UTC)** | \`${redact(report.timestamp_utc, 40)}\` |`,
    "",
    "#### Сообщение",
    "```text",
    redact(report.message, 1500),
    "```",
  ];

  if (report.stack_trace) {
    lines.push("", "#### Stack Trace", "```text", redact(report.stack_trace, 6000), "```");
  }

  if (report.extra && typeof report.extra === "object" && Object.keys(report.extra).length > 0) {
    const extraLines = Object.entries(report.extra).map(([k, v]) => `- **${redact(k, 40)}:** ${redact(v, 500)}`);
    lines.push("", "#### Контекст действия (Expected vs Actual)", ...extraLines);
  }

  const keyTrace = Array.isArray(report.key_trace) ? report.key_trace.slice(-20) : [];
  if (keyTrace.length > 0) {
    lines.push("", "#### Последние нажатия пульта (Key Trace)", "```text", redact(keyTrace.join("\n"), 2500), "```");
  }

  if (crumbs.length > 0) {
    lines.push("", "#### Последние события (Breadcrumbs)", "```text", redact(crumbs.join("\n"), 4000), "```");
  }

  if (report.logcat_tail) {
    lines.push(
      "",
      "<details><summary>Logcat (PID приложения)</summary>",
      "",
      "```text",
      redact(report.logcat_tail, 5000),
      "```",
      "</details>"
    );
  }

  return lines.join("\n");
}

async function findExistingOpenIssue(repo, token, fingerprint) {
  const url = `https://api.github.com/repos/${repo}/issues?state=open&labels=auto-bug&per_page=50`;
  const resp = await fetch(url, { headers: ghHeaders(token) });
  if (!resp.ok) return null;
  const issues = await resp.json();
  if (!Array.isArray(issues)) return null;
  const marker = `new-smart-fingerprint:${fingerprint}`;
  return issues.find((it) => typeof it.body === "string" && it.body.includes(marker)) || null;
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    const repo = env.GITHUB_REPO || "Wladawa/new-smart-tv";

    if (request.method === "GET" && (url.pathname === "/health" || url.pathname === "/")) {
      return jsonResponse({ ok: true, service: "new-smart-telemetry", repo });
    }

    if (request.method === "OPTIONS") {
      return new Response(null, {
        status: 204,
        headers: {
          "Access-Control-Allow-Origin": "*",
          "Access-Control-Allow-Methods": "POST, GET, OPTIONS",
          "Access-Control-Allow-Headers": "Content-Type, X-NewSmart-Timestamp, X-NewSmart-Signature",
        },
      });
    }

    if (request.method !== "POST" || url.pathname !== "/report") {
      return jsonResponse({ ok: false, error: "Not found" }, 404);
    }

    if (!env.GITHUB_TOKEN) {
      return jsonResponse({ ok: false, error: "Worker GITHUB_TOKEN secret not configured" }, 500);
    }

    const bodyText = await request.text();
    const maxBytes = Number(env.MAX_BODY_BYTES || 65536);
    if (!bodyText || bodyText.length > maxBytes) {
      return jsonResponse({ ok: false, error: "Invalid payload size" }, 413);
    }

    const tsHeader = request.headers.get("X-NewSmart-Timestamp") || "";
    const sigHeader = request.headers.get("X-NewSmart-Signature") || "";
    const validSig = await verifyHmac(tsHeader, bodyText, sigHeader, env.APP_SHARED_SECRET || "");
    if (!validSig) {
      return jsonResponse({ ok: false, error: "Invalid signature" }, 401);
    }

    let report;
    try {
      report = JSON.parse(bodyText);
    } catch {
      return jsonResponse({ ok: false, error: "Malformed JSON" }, 400);
    }

    if (report.app_id !== "com.example.smarttvtuner" || !report.fingerprint) {
      return jsonResponse({ ok: false, error: "Unknown app_id or missing fingerprint" }, 400);
    }

    const reqCategory = String(report.category || "").trim().toLowerCase();
    const reqCode = String(report.code || "").trim().toLowerCase();
    const reqMsg = String(report.message || "").replace(/\s+/g, " ").trim().toLowerCase();
    const hasTrace = Boolean(String(report.stack_trace || "").trim());
    const genericPlaceholders = new Set([
      "пользователь сообщил о неисправности в new smart",
      "пользователь сообщил о неисправности без текста",
      "пользователь предложил улучшение new smart",
      "ручная отправка диагностики с тв",
    ]);
    if (
      reqCategory === "user_report" &&
      (reqCode === "user_general" || reqCode === "general" || !reqCode) &&
      !hasTrace &&
      (!reqMsg || reqMsg.length < 4 || genericPlaceholders.has(reqMsg))
    ) {
      return jsonResponse({ ok: false, error: "Empty bug description" }, 400);
    }

    const fp = redact(report.fingerprint, 32).replace(/[^a-fA-F0-9_-]/g, "");
    const existing = await findExistingOpenIssue(repo, env.GITHUB_TOKEN, fp);

    if (existing) {
      const d = report.device || {};
      const commentBody = [
        `**+1 повторный отчёт** (\`${redact(report.timestamp_utc, 40)}\`)`,
        `- Устройство: \`${redact(d.manufacturer, 40)} ${redact(d.model, 48)}\`, Android \`${redact(d.android_release, 16)}\` (API \`${Number(d.api_level) || 0}\`)`,
        `- Версия приложения: \`v${redact(report.app_version, 24)}\``,
        `- Сообщение: \`${redact(report.message, 400)}\``,
      ].join("\n");

      await fetch(`https://api.github.com/repos/${repo}/issues/${existing.number}/comments`, {
        method: "POST",
        headers: ghHeaders(env.GITHUB_TOKEN),
        body: JSON.stringify({ body: commentBody }),
      });

      return jsonResponse({
        ok: true,
        deduplicated: true,
        issue_number: existing.number,
        issue_url: existing.html_url,
      });
    }

    const category = redact(report.category || "runtime", 24).toLowerCase().replace(/[^a-z0-9_-]/g, "");
    const severity = redact(report.severity || "non-fatal", 16).toLowerCase().replace(/[^a-z0-9_-]/g, "");
    const model = redact(report.device?.model || "AndroidTV", 36);
    const code = redact(report.code || "fault", 48);
    const ver = redact(report.app_version || "?", 16);
    const isFeature = category === "feature_request" || severity === "feature";

    const shortIdea = redact(report.message || code, 64).replace(/\s+/g, " ").trim();
    const title = isFeature
      ? `[💡 Пожелание] ${shortIdea} — ${model} (v${ver})`
      : `[${category}] ${code} — ${model} (v${ver})`;
    const labels = isFeature
      ? ["feature-request", "awaiting-approval", "cat:feature_request"]
      : ["auto-bug", `severity:${severity}`, `cat:${category}`];
    const issueBody = formatIssueBody(report);

    const createResp = await fetch(`https://api.github.com/repos/${repo}/issues`, {
      method: "POST",
      headers: ghHeaders(env.GITHUB_TOKEN),
      body: JSON.stringify({ title, body: issueBody, labels }),
    });

    if (!createResp.ok) {
      const errText = await createResp.text();
      return jsonResponse({ ok: false, error: `GitHub API ${createResp.status}`, detail: errText.slice(0, 300) }, 502);
    }

    const created = await createResp.json();
    return jsonResponse({
      ok: true,
      deduplicated: false,
      issue_number: created.number,
      issue_url: created.html_url,
    });
  },
};
