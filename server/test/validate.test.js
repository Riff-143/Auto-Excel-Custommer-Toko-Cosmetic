import test from "node:test";
import assert from "node:assert/strict";
import { normaliseAnalysis, normaliseSize, parseQty, totalQty } from "../src/validate.js";

test("normalises sizes without changing their meaning", () => {
  assert.equal(normaliseSize(" 36 / 37 "), "36-37");
  assert.equal(normaliseSize("40 – 41"), "40-41");
  assert.equal(normaliseSize("L"), "L");
  assert.equal(normaliseSize("all size"), "ALL SIZE");
  assert.equal(normaliseSize(null), "");
});

test("quantities are clamped and never invented", () => {
  assert.equal(parseQty(2), 2);
  assert.equal(parseQty("3 pcs"), 3);
  assert.equal(parseQty(0), null);
  assert.equal(parseQty(-1), null);
  assert.equal(parseQty(1000), null);
  assert.equal(parseQty("dua"), null);
  assert.equal(parseQty(null), null);
});

test("model/colour are uppercased and empty colours are dropped", () => {
  const result = normaliseAnalysis({
    models: [
      {
        name: " sandal cross 7 cm ",
        colors: [
          { name: "Burgandy", items: [{ size: "36 - 37", qty: 2 }] },
          { name: "BEIGE", items: [] },
        ],
      },
    ],
  });
  assert.equal(result.models.length, 1);
  assert.equal(result.models[0].name, "SANDAL CROSS 7 CM");
  assert.equal(result.models[0].colors.length, 1);
  assert.equal(result.models[0].colors[0].name, "BURGANDY");
  assert.equal(result.models[0].colors[0].items[0].size, "36-37");
  assert.equal(totalQty(result), 2);
});

test("items without size and qty are preserved as pending", () => {
  const result = normaliseAnalysis({
    models: [{ name: "SANDAL X", colors: [{ name: "BLUE", items: [{ size: "", qty: null, sourceLine: "kirim besok" }] }] }],
  });
  assert.equal(result.models.length, 0);
  assert.equal(result.pending.length, 1);
  assert.equal(result.pending[0].originalText, "kirim besok");
});

test("duplicate model names are merged, different ones are not", () => {
  const result = normaliseAnalysis({
    models: [
      { name: "SANDAL A", colors: [{ name: "BLUE", items: [{ size: "36-37", qty: 1 }] }] },
      { name: "sandal a", colors: [{ name: "BLUE", items: [{ size: "38-39", qty: 1 }] }] },
      { name: "SANDAL B", colors: [{ name: "BLUE", items: [{ size: "36-37", qty: 1 }] }] },
    ],
  });
  assert.equal(result.models.length, 2);
  assert.equal(result.models[0].colors[0].items.length, 2);
});

test("identical lines are de-duplicated", () => {
  const result = normaliseAnalysis({
    models: [
      {
        name: "SANDAL A",
        colors: [{ name: "BLUE", items: [{ size: "36-37", qty: 1 }, { size: "36-37", qty: 1 }] }],
      },
    ],
  });
  assert.equal(result.models[0].colors[0].items.length, 1);
  assert.equal(totalQty(result), 1);
});

test("marks unseen catalog values as new", () => {
  const result = normaliseAnalysis(
    { models: [{ name: "SANDAL BARU", colors: [{ name: "WARNA ANEH", items: [{ size: "36-37", qty: 1 }] }] }] },
    { knownModels: ["SANDAL LAMA"], knownColors: ["BLUE"] },
  );
  assert.equal(result.models[0].isNew, true);
  assert.equal(result.models[0].colors[0].isNew, true);
});

test("survives malformed provider output", () => {
  assert.deepEqual(normaliseAnalysis(null).models, []);
  assert.deepEqual(normaliseAnalysis({ models: "nope" }).models, []);
  // a model without a name is never dropped silently
  assert.equal(normaliseAnalysis({ models: [{ colors: [] }] }).pending.length, 1);
});
