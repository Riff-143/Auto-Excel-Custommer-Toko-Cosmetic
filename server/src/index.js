import express from "express";
import { pathToFileURL } from "node:url";
import { analyseOrder } from "./providers.js";
import { totalQty } from "./validate.js";

export const config = {
  provider: (process.env.AI_PROVIDER || "gemini").toLowerCase(),
  geminiKey: process.env.GEMINI_API_KEY || "",
  geminiModel: process.env.GEMINI_MODEL || "gemini-2.0-flash",
  openAiKey: process.env.OPENAI_API_KEY || "",
  openAiModel: process.env.OPENAI_MODEL || "gpt-4o-mini",
  openAiBaseUrl: process.env.OPENAI_BASE_URL || "https://api.openai.com/v1",
  appToken: process.env.APP_TOKEN || "",
  corsOrigin: process.env.CORS_ORIGIN || "*",
  rateLimitMax: Number(process.env.RATE_LIMIT_MAX || 60),
  rateLimitWindowMs: Number(process.env.RATE_LIMIT_WINDOW_MS || 600_000),
  version: "1.0.0",
};

const MAX_TEXT_LENGTH = 20_000;

export function resolveProvider(cfg = config) {
  if (cfg.provider === "mock") {
    return { provider: "mock", apiKey: "mock", model: "mock-order-reader", baseUrl: "" };
  }
  if (cfg.provider === "openai") {
    if (!cfg.openAiKey) throw new Error("OPENAI_API_KEY belum diatur di server.");
    return {
      provider: "openai",
      apiKey: cfg.openAiKey,
      model: cfg.openAiModel,
      baseUrl: cfg.openAiBaseUrl,
    };
  }
  if (!cfg.geminiKey) throw new Error("GEMINI_API_KEY belum diatur di server.");
  return { provider: "gemini", apiKey: cfg.geminiKey, model: cfg.geminiModel };
}

/** Very small in-memory rate limiter (enough for a single shop). */
function createRateLimiter({ max, windowMs }) {
  const hits = new Map();
  return (req, res, next) => {
    const key = req.headers["x-forwarded-for"]?.split(",")[0]?.trim() || req.ip || "unknown";
    const now = Date.now();
    const entry = hits.get(key) || { count: 0, resetAt: now + windowMs };
    if (now > entry.resetAt) {
      entry.count = 0;
      entry.resetAt = now + windowMs;
    }
    entry.count += 1;
    hits.set(key, entry);
    if (entry.count > max) {
      res.status(429).json({
        error: "rate_limited",
        message: "Terlalu banyak permintaan. Coba lagi beberapa saat lagi.",
      });
      return;
    }
    next();
  };
}

export function createApp(overrides = {}) {
  const activeConfig = { ...config, ...overrides };
  const app = express();
  app.disable("x-powered-by");
  app.use(express.json({ limit: "512kb" }));

  app.use((req, res, next) => {
    res.setHeader("Access-Control-Allow-Origin", activeConfig.corsOrigin);
    res.setHeader("Access-Control-Allow-Headers", "Content-Type, X-App-Token");
    res.setHeader("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
    if (req.method === "OPTIONS") {
      res.sendStatus(204);
      return;
    }
    next();
  });

  const requireToken = (req, res, next) => {
    if (!activeConfig.appToken) return next();
    const token = req.header("x-app-token") || "";
    if (token !== activeConfig.appToken) {
      res.status(401).json({ error: "unauthorized", message: "Token aplikasi tidak valid." });
      return;
    }
    next();
  };

  app.get("/health", (req, res) => {
    const provider = activeConfig.provider;
    const configured =
      provider === "mock" ||
      (provider === "openai" ? Boolean(activeConfig.openAiKey) : Boolean(activeConfig.geminiKey));
    res.json({
      status: configured ? "ok" : "missing_api_key",
      provider,
      model:
        provider === "openai"
          ? activeConfig.openAiModel
          : provider === "mock"
            ? "mock-order-reader"
            : activeConfig.geminiModel,
      version: activeConfig.version,
    });
  });

  app.post(
    "/api/analyze",
    requireToken,
    createRateLimiter({ max: activeConfig.rateLimitMax, windowMs: activeConfig.rateLimitWindowMs }),
    async (req, res) => {
      const started = Date.now();
      try {
        const { text, customerName, knownModels, knownColors } = req.body || {};
        if (typeof text !== "string" || text.trim().length === 0) {
          res.status(400).json({ error: "empty_text", message: "Teks pesanan kosong." });
          return;
        }
        if (text.length > MAX_TEXT_LENGTH) {
          res.status(413).json({
            error: "text_too_long",
            message: `Teks melebihi ${MAX_TEXT_LENGTH} karakter.`,
          });
          return;
        }

        const providerConfig = resolveProvider(activeConfig);

        const analysis = await analyseOrder(providerConfig, {
          text,
          customerName: typeof customerName === "string" ? customerName.slice(0, 80) : "",
          knownModels: Array.isArray(knownModels) ? knownModels.filter((m) => typeof m === "string").slice(0, 100) : [],
          knownColors: Array.isArray(knownColors) ? knownColors.filter((c) => typeof c === "string").slice(0, 100) : [],
        });

        const qty = totalQty(analysis);
        console.log(
          JSON.stringify({
            event: "analyze",
            provider: providerConfig.provider,
            model: providerConfig.model,
            chars: text.length,
            models: analysis.models.length,
            pending: analysis.pending.length,
            qty,
            ms: Date.now() - started,
          }),
        );
        res.json(analysis);
      } catch (error) {
        const status = error.status && error.status >= 400 && error.status < 600 ? 502 : 500;
        console.error(JSON.stringify({ event: "analyze_error", message: error.message, detail: error.detail }));
        res.status(status).json({
          error: "ai_failed",
          message:
            error.message === "fetch failed" || error.name === "AbortError"
              ? "Server tidak dapat menghubungi penyedia AI."
              : error.message,
        });
      }
    },
  );

  app.use((req, res) => {
    res.status(404).json({ error: "not_found" });
  });

  return app;
}

const isMain = (() => {
  try {
    return process.argv[1] && import.meta.url === pathToFileURL(process.argv[1]).href;
  } catch {
    return false;
  }
})();
if (isMain) {
  const port = Number(process.env.PORT || 8080);
  createApp().listen(port, "0.0.0.0", () => {
    console.log(`ORDERLIST AI backend listening on :${port} (provider: ${config.provider})`);
  });
}

export default createApp();
