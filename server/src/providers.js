import { SYSTEM_PROMPT, buildUserPrompt } from "./prompt.js";
import { normaliseAnalysis } from "./validate.js";

const TIMEOUT_MS = 60_000;

const withTimeout = async (url, init) => {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), TIMEOUT_MS);
  try {
    return await fetch(url, { ...init, signal: controller.signal });
  } finally {
    clearTimeout(timer);
  }
};

const extractJson = (text) => {
  if (typeof text !== "string") throw new Error("empty response");
  const trimmed = text.trim().replace(/^```(?:json)?/i, "").replace(/```$/, "").trim();
  if (trimmed.startsWith("{") && trimmed.endsWith("}")) return JSON.parse(trimmed);
  const start = trimmed.indexOf("{");
  const end = trimmed.lastIndexOf("}");
  if (start >= 0 && end > start) return JSON.parse(trimmed.slice(start, end + 1));
  throw new Error("provider did not return JSON");
};

async function callGemini({ apiKey, model, userPrompt }) {
  const url = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(model)}:generateContent`;
  const response = await withTimeout(url, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      "x-goog-api-key": apiKey,
    },
    body: JSON.stringify({
      systemInstruction: { parts: [{ text: SYSTEM_PROMPT }] },
      contents: [{ role: "user", parts: [{ text: userPrompt }] }],
      generationConfig: {
        temperature: 0,
        topP: 0.1,
        responseMimeType: "application/json",
        maxOutputTokens: 8192,
      },
      safetySettings: [],
    }),
  });
  if (!response.ok) {
    const detail = await response.text();
    throw Object.assign(new Error(`Gemini error ${response.status}`), { status: response.status, detail });
  }
  const data = await response.json();
  const text = data?.candidates?.[0]?.content?.parts?.map((part) => part.text || "").join("") || "";
  return extractJson(text);
}

async function callOpenAi({ apiKey, model, userPrompt, baseUrl }) {
  const root = (baseUrl || "https://api.openai.com/v1").replace(/\/+$/, "");
  const response = await withTimeout(`${root}/chat/completions`, {
    method: "POST",
    headers: {
      "Content-Type": "application/json",
      Authorization: `Bearer ${apiKey}`,
    },
    body: JSON.stringify({
      model,
      temperature: 0,
      response_format: { type: "json_object" },
      messages: [
        { role: "system", content: SYSTEM_PROMPT },
        { role: "user", content: userPrompt },
      ],
    }),
  });
  if (!response.ok) {
    const detail = await response.text();
    throw Object.assign(new Error(`OpenAI error ${response.status}`), { status: response.status, detail });
  }
  const data = await response.json();
  return extractJson(data?.choices?.[0]?.message?.content || "");
}

/** Deterministic provider used for tests and for demos without an API key. */
async function callMock({ userPrompt }) {
  const lines = userPrompt
    .split("\n")
    .filter((line) => /^\d+\|/.test(line))
    .map((line) => {
      const [, number, body] = line.match(/^(\d+)\|\s?(.*)$/);
      return { numberNumber: Number(number), body };
    });

  const models = [];
  const pending = [];
  let currentModel = null;
  let currentColor = null;

  for (const { body, numberNumber } of lines) {
    const text = body.trim();
    if (!text) continue;
    if (/[❤♥💙💚💛🧡🤍🖤💜]/u.test(text)) {
      currentModel = {
        name: text.replace(/[^\p{L}\p{N}\s/&+.-]/gu, "").trim().toUpperCase(),
        isNew: false,
        colors: [],
      };
      models.push(currentModel);
      currentColor = null;
      continue;
    }
    if (/[✨⭐🌟]/u.test(text)) {
      if (!currentModel) continue;
      currentColor = { name: text.replace(/[^\p{L}\p{N}\s/&+.-]/gu, "").trim().toUpperCase(), isNew: false, items: [] };
      currentModel.colors.push(currentColor);
      continue;
    }
    const match = text.match(/(\d{1,2}\s*[-/]\s*\d{1,2}|\d{2}|ALL\s?SIZE)\s*[=:]\s*(\d{1,3})/i);
    if (match && currentModel && currentColor) {
      currentColor.items.push({
        size: match[1].replace(/\s*[-/]\s*/, "-"),
        qty: Number(match[2]),
        sourceLine: text,
        lineNumber: numberNumber,
        confidence: 0.99,
      });
      continue;
    }
    pending.push({ originalText: text, reason: "mock: baris tidak dikenali", lineNumber: numberNumber });
  }

  return { models, pending, warnings: ["Dijawab oleh provider mock (tanpa AI)."] };
}

/**
 * Runs the configured provider and returns a normalised analysis.
 * @param {{provider: string, apiKey: string, model: string, baseUrl?: string}} config
 * @param {{text: string, customerName: string, knownModels: string[], knownColors: string[], locale?: string}} input
 */
export async function analyseOrder(config, input) {
  const userPrompt = buildUserPrompt(input);
  const payload = { userPrompt, apiKey: config.apiKey, model: config.model, baseUrl: config.baseUrl };

  let raw;
  switch (config.provider) {
    case "openai":
      raw = await callOpenAi(payload);
      break;
    case "mock":
      raw = await callMock(payload);
      break;
    case "gemini":
    default:
      raw = await callGemini(payload);
      break;
  }

  const analysis = normaliseAnalysis(raw, {
    knownModels: input.knownModels || [],
    knownColors: input.knownColors || [],
    fallbackText: input.text,
  });

  return {
    ...analysis,
    provider: config.provider,
    model: config.model,
  };
}

export const providers = { callGemini, callOpenAi, callMock };
