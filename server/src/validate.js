/**
 * Server side normalisation of the AI answer.
 *
 * The model is never trusted blindly: every field is trimmed, typed and bounded here, and
 * anything that cannot be understood is moved to `pending` instead of being thrown away.
 */
const MAX_MODELS = 120;
const MAX_COLORS = 80;
const MAX_ITEMS = 600;
const MAX_PENDING = 200;

const cleanText = (value, max = 200) => {
  if (typeof value !== "string") return "";
  return value.replace(/[\u0000-\u001F\u007F]/g, " ").replace(/\s+/g, " ").trim().slice(0, max);
};

export const normaliseSize = (value) => {
  if (value === null || value === undefined) return "";
  let size = cleanText(String(value), 24).toUpperCase();
  size = size.replace(/\s*[-–—/]\s*/g, "-").replace(/\s*,\s*/g, ",");
  return size.replace(/^[-,\s]+|[-,\s]+$/g, "");
};

export const parseQty = (value) => {
  if (typeof value === "number" && Number.isFinite(value)) {
    const qty = Math.trunc(value);
    return qty > 0 && qty <= 999 ? qty : null;
  }
  if (typeof value === "string") {
    const digits = value.replace(/[^\d]/g, "");
    if (!digits) return null;
    const qty = Number.parseInt(digits, 10);
    return qty > 0 && qty <= 999 ? qty : null;
  }
  return null;
};

const asArray = (value) => (Array.isArray(value) ? value : []);

/**
 * @param {unknown} raw parsed JSON coming from the model
 * @param {{knownModels?: string[], knownColors?: string[], fallbackText?: string}} options
 */
export function normaliseAnalysis(raw, options = {}) {
  const { knownModels = [], knownColors = [], fallbackText = "" } = options;
  const source = raw && typeof raw === "object" ? raw : {};
  const pending = [];
  const warnings = [];

  asArray(source.warnings).forEach((warning) => {
    const text = cleanText(warning, 240);
    if (text) warnings.push(text);
  });

  const seenModels = new Set();
  const models = [];

  asArray(source.models).slice(0, MAX_MODELS).forEach((model) => {
    const name = cleanText(model?.name, 120).toUpperCase();
    if (!name) {
      if (model && typeof model === "object") {
        pending.push({
          originalText: cleanText(JSON.stringify(model), 400),
          reason: "Model tanpa nama",
          lineNumber: 0,
        });
      }
      return;
    }
    const modelKey = name.replace(/[^A-Z0-9]/gi, "").toLowerCase();
    let target = models.find((entry) => entry.key === modelKey);
    if (!target) {
      target = {
        key: modelKey,
        name,
        isNew: Boolean(model.isNew) || (knownModels.length > 0 && !knownModels.some((known) => known.replace(/[^A-Z0-9]/gi, "").toLowerCase() === modelKey)),
        colors: [],
        note: cleanText(model.note, 160),
      };
      models.push(target);
      seenModels.add(modelKey);
    }

    asArray(model.colors).slice(0, MAX_COLORS).forEach((color) => {
      const colorName = cleanText(color?.name, 60).toUpperCase() || "TANPA WARNA";
      const colorKey = colorName.replace(/[^A-Z0-9]/gi, "").toLowerCase();
      let colorTarget = target.colors.find((entry) => entry.key === colorKey);
      if (!colorTarget) {
        colorTarget = {
          key: colorKey,
          name: colorName,
          isNew: Boolean(color.isNew) || (knownColors.length > 0 && !knownColors.some((known) => known.replace(/[^A-Z0-9]/gi, "").toLowerCase() === colorKey)),
          items: [],
        };
        target.colors.push(colorTarget);
      }

      asArray(color.items).slice(0, MAX_ITEMS).forEach((item) => {
        const size = normaliseSize(item?.size);
        const qty = parseQty(item?.qty);
        const sourceLine = cleanText(item?.sourceLine, 240);
        const note = cleanText(item?.note, 200);
        if (!size && qty === null) {
          pending.push({
            originalText: sourceLine || cleanText(JSON.stringify(item), 300),
            reason: "Ukuran dan qty tidak terbaca",
            lineNumber: Number.isFinite(item?.lineNumber) ? Math.trunc(item.lineNumber) : 0,
          });
          return;
        }
        const duplicate = colorTarget.items.find((entry) => entry.size === size && entry.qty === qty);
        if (duplicate) return;
        colorTarget.items.push({
          size,
          qty,
          note,
          sourceLine,
          lineNumber: Number.isFinite(item?.lineNumber) ? Math.trunc(item.lineNumber) : 0,
          confidence: Number.isFinite(item?.confidence) ? Math.min(1, Math.max(0, Number(item.confidence))) : 0.9,
        });
      });
    });
  });

  asArray(source.pending).slice(0, MAX_PENDING).forEach((entry) => {
    const originalText = cleanText(entry?.originalText, 400);
    if (!originalText) return;
    if (pending.some((item) => item.originalText === originalText)) return;
    pending.push({
      originalText,
      reason: cleanText(entry?.reason, 160) || "Baris tidak dapat dipahami",
      lineNumber: Number.isFinite(entry?.lineNumber) ? Math.trunc(entry.lineNumber) : 0,
    });
  });

  const trimmedModels = models
    .map((model) => ({
      name: model.name,
      isNew: model.isNew,
      note: model.note,
      colors: model.colors
        .filter((color) => color.items.length > 0)
        .map((color) => ({ name: color.name, isNew: color.isNew, items: color.items })),
    }))
    .filter((model) => model.colors.length > 0);

  if (trimmedModels.length === 0 && pending.length === 0 && fallbackText.trim()) {
    warnings.push("AI tidak menemukan pesanan pada teks ini.");
  }

  return {
    customerName: cleanText(source.customerName, 80),
    models: trimmedModels,
    pending,
    warnings,
  };
}

/** Total quantity, used for server logs and sanity checks. */
export function totalQty(analysis) {
  return analysis.models.reduce(
    (sum, model) => sum + model.colors.reduce((inner, color) => inner + color.items.reduce((acc, item) => acc + (item.qty || 0), 0), 0),
    0,
  );
}
