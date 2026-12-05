import test from "node:test";
import assert from "node:assert/strict";
import { createApp } from "../src/index.js";

const sampleText = `♥️SANDAL CROSS 7 CM
✨BLUE
36 - 37 = 1
✨ Burgandy
34 - 35 = 1
36 - 37 = 2
❤️SANDAL CROCS ANAK POLKA
✨TOSCA
34-35 = 1`;

async function startServer(overrides) {
  const app = createApp({ provider: "mock", appToken: "", ...overrides });
  const server = await new Promise((resolve) => {
    const s = app.listen(0, "127.0.0.1", () => resolve(s));
  });
  const { port } = server.address();
  return { server, baseUrl: `http://127.0.0.1:${port}` };
}

test("health endpoint reports the configured provider", async () => {
  const { server, baseUrl } = await startServer({});
  try {
    const response = await fetch(`${baseUrl}/health`);
    assert.equal(response.status, 200);
    const body = await response.json();
    assert.equal(body.status, "ok");
    assert.equal(body.provider, "mock");
    assert.match(body.version, /^\d+\.\d+\.\d+$/);
  } finally {
    server.close();
  }
});

test("analyze returns models, colours and quantities", async () => {
  const { server, baseUrl } = await startServer({});
  try {
    const response = await fetch(`${baseUrl}/api/analyze`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ text: sampleText, customerName: "Bu Iin", knownModels: [], knownColors: [] }),
    });
    assert.equal(response.status, 200);
    const body = await response.json();
    assert.equal(body.models.length, 2);
    assert.equal(body.models[0].name, "SANDAL CROSS 7 CM");
    assert.equal(body.models[0].colors[0].name, "BLUE");
    assert.equal(body.models[0].colors[0].items[0].qty, 1);
    assert.equal(body.provider, "mock");
  } finally {
    server.close();
  }
});

test("empty text is rejected with 400", async () => {
  const { server, baseUrl } = await startServer({});
  try {
    const response = await fetch(`${baseUrl}/api/analyze`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ text: "   " }),
    });
    assert.equal(response.status, 400);
  } finally {
    server.close();
  }
});

test("app token is enforced when configured", async () => {
  const { server, baseUrl } = await startServer({ appToken: "rahasia" });
  try {
    const denied = await fetch(`${baseUrl}/api/analyze`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ text: sampleText }),
    });
    assert.equal(denied.status, 401);

    const allowed = await fetch(`${baseUrl}/api/analyze`, {
      method: "POST",
      headers: { "Content-Type": "application/json", "X-App-Token": "rahasia" },
      body: JSON.stringify({ text: sampleText }),
    });
    assert.equal(allowed.status, 200);
  } finally {
    server.close();
  }
});

test("long text is rejected with 413", async () => {
  const { server, baseUrl } = await startServer({});
  try {
    const response = await fetch(`${baseUrl}/api/analyze`, {
      method: "POST",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify({ text: "x".repeat(20_001) }),
    });
    assert.equal(response.status, 413);
  } finally {
    server.close();
  }
});

test("unknown routes return 404 json", async () => {
  const { server, baseUrl } = await startServer({});
  try {
    const response = await fetch(`${baseUrl}/nope`);
    assert.equal(response.status, 404);
    assert.equal((await response.json()).error, "not_found");
  } finally {
    server.close();
  }
});
