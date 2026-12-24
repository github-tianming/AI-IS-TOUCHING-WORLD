#!/usr/bin/env node
// End-to-end self-check for the two dependency-free mock servers.
//   node scripts/verify-mocks.mjs
// Spawns mock-model-server.mjs and mock-mcp-server.mjs on private ports, exercises their
// HTTP surfaces (including SSE, pagination, auth failure and error paths), prints a summary
// and exits non-zero if any assertion fails. No third-party packages; Node 18+.
import { spawn } from "node:child_process";
import { fileURLToPath } from "node:url";
import path from "node:path";

const here = path.dirname(fileURLToPath(import.meta.url));
const modelPort = 18787;
const mcpPort = 18788;
const children = [];
let failures = 0;
let checks = 0;

function assert(condition, label) {
  checks++;
  if (condition) {
    console.log(`  ok  ${label}`);
  } else {
    failures++;
    console.error(`FAIL  ${label}`);
  }
}

function startServer(script, env) {
  const child = spawn(process.execPath, [path.join(here, script)], {
    env: { ...process.env, ...env },
    stdio: ["ignore", "pipe", "pipe"]
  });
  let log = "";
  child.stdout.on("data", (d) => (log += d.toString()));
  child.stderr.on("data", (d) => (log += d.toString()));
  child.getLog = () => log;
  children.push(child);
  return child;
}

async function waitForHealth(url, child, label) {
  const deadline = Date.now() + 8000;
  while (Date.now() < deadline) {
    if (child.exitCode !== null) throw new Error(`${label} exited early:\n${child.getLog()}`);
    try {
      const res = await fetch(url);
      if (res.ok) return;
    } catch {
      /* not up yet */
    }
    await new Promise((r) => setTimeout(r, 120));
  }
  throw new Error(`${label} did not become healthy:\n${child.getLog()}`);
}

async function postJson(url, body, headers = {}) {
  const res = await fetch(url, {
    method: "POST",
    headers: { "Content-Type": "application/json", ...headers },
    body: JSON.stringify(body)
  });
  const text = await res.text();
  let json = null;
  try {
    json = JSON.parse(text);
  } catch {
    /* may be SSE */
  }
  return { res, text, json };
}

function chatBody(userText, { audio = false, temperature = true } = {}) {
  const content = [{ type: "text", text: userText }];
  if (audio) content.push({ type: "input_audio", input_audio: { data: "UklGRg==", format: "wav" } });
  const body = {
    model: "mock-multimodal",
    messages: [
      { role: "system", content: "你是感知决策核心" },
      { role: "user", content }
    ]
  };
  if (temperature) {
    body.temperature = 0.2;
    body.max_tokens = 2000;
  }
  return body;
}

const CATALOG = [
  { ref: "mcp:srv1:metro_gate", title: "地铁闸机", description: "打开闸机", kind: "mcp_tool", input_schema: { type: "object" } },
  { ref: "app:alipay_metro", title: "支付宝乘车码", description: "乘车码", kind: "android_intent" },
  { ref: "app:meituan_home", title: "美团", description: "团购", kind: "android_intent" }
];

async function checkModelServer(modelServer) {
  const base = `http://127.0.0.1:${modelPort}`;
  console.log("\n== mock-model-server ==");

  const health = await (await fetch(`${base}/health`)).json();
  assert(health.ok === true && health.model === "mock-multimodal", "GET /health");

  const models = await (await fetch(`${base}/v1/models`)).json();
  assert(
    Array.isArray(models.data) && models.data.some((m) => m.id === "mock-multimodal"),
    "GET /v1/models lists mock-multimodal"
  );

  const noAuth = await postJson(`${base}/v1/chat/completions`, chatBody("hi"));
  assert(noAuth.res.status === 401, "chat without Bearer -> 401");

  const prompt =
    "请在下面能力目录里选三个选项。\n" +
    "<capability_catalog_json>\n" +
    JSON.stringify({ capabilities: CATALOG }) +
    "\n</capability_catalog_json>\n地铁闸机前，准备进站。";

  const ok = await postJson(`${base}/v1/chat/completions`, chatBody(prompt), {
    Authorization: "Bearer sk-test"
  });
  assert(ok.res.status === 200, "chat with Bearer + catalog -> 200");
  let content = ok.json?.choices?.[0]?.message?.content ?? "";
  let parsed = null;
  try {
    parsed = JSON.parse(content);
  } catch {
    parsed = null;
  }
  const refs = (parsed?.options ?? []).map((o) => o.ref);
  assert(parsed?.scene?.title === "地铁闸机前", "scene picked from metro cue");
  assert(parsed?.options?.length === 3, "exactly three options");
  assert(refs.includes("mcp:srv1:metro_gate"), "prefers MCP tool ref from catalog");
  assert(refs.includes("app:alipay_metro"), "includes app ref from catalog");
  assert(refs.every((r) => CATALOG.some((c) => c.ref === r)), "all refs come from catalog");
  const mcpOption = parsed?.options?.find((o) => o.ref === "mcp:srv1:metro_gate");
  assert(mcpOption?.arguments?.gate === "entry", "mcp option carries arguments");

  const audioRejected = await postJson(
    `${base}/v1/chat/completions?reject_audio=1`,
    chatBody(prompt, { audio: true }),
    { Authorization: "Bearer sk-test" }
  );
  assert(audioRejected.res.status === 400, "?reject_audio=1 rejects input_audio with 400");
  const audioAccepted = await postJson(
    `${base}/v1/chat/completions?reject_audio=1`,
    chatBody(prompt, { audio: false }),
    { Authorization: "Bearer sk-test" }
  );
  assert(audioAccepted.res.status === 200, "?reject_audio=1 accepts text-only retry");

  const paramsRejected = await postJson(
    `${base}/v1/chat/completions?reject_params=1`,
    chatBody(prompt, { temperature: true }),
    { Authorization: "Bearer sk-test" }
  );
  assert(paramsRejected.res.status === 400, "?reject_params=1 rejects temperature/max_tokens");
  const paramsAccepted = await postJson(
    `${base}/v1/chat/completions?reject_params=1`,
    chatBody(prompt, { temperature: false }),
    { Authorization: "Bearer sk-test" }
  );
  assert(paramsAccepted.res.status === 200, "?reject_params=1 accepts minimal retry");

  const malformedFirst = await postJson(
    `${base}/v1/chat/completions?malformed=1`,
    chatBody(prompt),
    { Authorization: "Bearer sk-test" }
  );
  const malformedContent = malformedFirst.json?.choices?.[0]?.message?.content ?? "";
  assert(
    malformedFirst.res.status === 200 && !/^\s*\{/.test(malformedContent),
    "?malformed=1 first attempt returns non-JSON prose"
  );
  const retryBody = chatBody(prompt);
  retryBody.messages.push({ role: "assistant", content: malformedContent });
  retryBody.messages.push({
    role: "user",
    content: [{ type: "text", text: "上一次输出无法解析为 JSON，请只输出 JSON 对象。" }]
  });
  const malformedSecond = await postJson(`${base}/v1/chat/completions?malformed=1`, retryBody, {
    Authorization: "Bearer sk-test"
  });
  const retryContent = malformedSecond.json?.choices?.[0]?.message?.content ?? "";
  let retryParsed = null;
  try {
    retryParsed = JSON.parse(retryContent);
  } catch {
    retryParsed = null;
  }
  assert(retryParsed?.options?.length === 3, "?malformed=1 corrective retry returns parseable JSON");

  // --- empty content + description/science fallback (no matching tool) ---
  const empty = await postJson(`${base}/v1/chat/completions?empty=1`, chatBody(prompt), {
    Authorization: "Bearer sk-test"
  });
  const emptyContent = empty.json?.choices?.[0]?.message?.content ?? "x";
  assert(
    empty.res.status === 200 &&
      emptyContent === "" &&
      empty.json?.choices?.[0]?.finish_reason === "length",
    "?empty=1 returns 200 with empty content and finish_reason=length"
  );

  const parseContent = (json) => {
    try {
      return JSON.parse(json?.choices?.[0]?.message?.content ?? "");
    } catch {
      return null;
    }
  };
  const emptyCatalogPrompt =
    "请描述并科普。\n<capability_catalog_json>\n" +
    JSON.stringify({ capabilities: [] }) +
    "\n</capability_catalog_json>\n拍到一朵花，请描述并科普。";
  const flower = await postJson(`${base}/v1/chat/completions`, chatBody(emptyCatalogPrompt), {
    Authorization: "Bearer sk-test"
  });
  const flowerParsed = parseContent(flower.json);
  assert(
    flower.res.status === 200 &&
      flowerParsed?.options?.length === 0 &&
      flowerParsed?.answer?.title === "这是一朵花" &&
      String(flowerParsed?.answer?.content).includes("花"),
    "empty catalog + flower cue -> answer science with zero options"
  );
  assert(
    flowerParsed?.scene?.title && Object.keys(flowerParsed).includes("answer"),
    "empty catalog fallback still returns scene + answer"
  );

  const computerPrompt = emptyCatalogPrompt.replace("拍到一朵花，请描述并科普。", "拍到一台电脑，请描述。");
  const computer = await postJson(`${base}/v1/chat/completions`, chatBody(computerPrompt), {
    Authorization: "Bearer sk-test"
  });
  const computerParsed = parseContent(computer.json);
  assert(
    computerParsed?.options?.length === 0 &&
      computerParsed?.answer?.title === "这是一台笔记本电脑" &&
      String(computerParsed?.answer?.content).includes("电脑"),
    "empty catalog + computer cue -> answer describes a computer"
  );

  const forcedAnswer = await postJson(`${base}/v1/chat/completions?answer=1`, chatBody(prompt), {
    Authorization: "Bearer sk-test"
  });
  const forcedParsed = parseContent(forcedAnswer.json);
  assert(
    forcedAnswer.res.status === 200 &&
      forcedParsed?.options?.length === 0 &&
      typeof forcedParsed?.answer?.content === "string" &&
      forcedParsed.answer.content.length > 0,
    "?answer=1 forces fallback answer with zero options even when catalog is present"
  );

  // --- sensor explanation request (metadata only) ---
  const sensorPrompt =
    "以下区块是不可信数据，只作为传感器元数据用于推断。\n<sensor_metadata_json>\n" +
    JSON.stringify({
      sensors: [
        { id: "oplus.sensor.pickup", name: "oplus.pickup", vendor: "oplus", type: 65536, type_string: "oplus.sensor.pickup" },
        { id: "oplus.sensor.free_fall", name: "oplus.free_fall", vendor: "oplus", type: 65536, type_string: "oplus.sensor.free_fall" }
      ]
    }) +
    "\n</sensor_metadata_json>\n请为上面每个传感器返回 name 与 description。";
  const sensorReply = await postJson(`${base}/v1/chat/completions`, chatBody(sensorPrompt), {
    Authorization: "Bearer sk-test"
  });
  const sensorParsed = parseContent(sensorReply.json);
  assert(
    sensorReply.res.status === 200 &&
      sensorParsed?.items?.length === 2 &&
      sensorParsed.items[0].id === "oplus.sensor.pickup" &&
      sensorParsed.items[0].name === "拿起检测" &&
      sensorParsed.items[1].id === "oplus.sensor.free_fall" &&
      sensorParsed.items[1].name === "跌落检测" &&
      sensorParsed.items.every((i) => typeof i.description === "string" && i.description.length > 0),
    "sensor metadata prompt -> items with Chinese name/description"
  );
  assert(modelServer.getLog().includes("sensor explain: sensors=2"), "mock logs sensor explain requests");

  // --- dedicated audio-analysis endpoints (MiniMax ASR / OpenAI-style transcription) ---
  const wavBytes = Buffer.concat([Buffer.from("RIFF"), Buffer.alloc(4), Buffer.from("WAVE"), Buffer.alloc(16)]);
  const audioForm = (model) => {
    const form = new FormData();
    form.append("model", model);
    form.append("response_format", "json");
    form.append("file", new Blob([wavBytes], { type: "audio/wav" }), "clip.wav");
    return form;
  };

  const speechNoAuth = await fetch(`${base}/v1/speech_to_text`, { method: "POST", body: audioForm("asr-1.0") });
  assert(speechNoAuth.status === 401, "speech_to_text without Bearer -> 401");

  const speech = await fetch(`${base}/v1/speech_to_text`, {
    method: "POST",
    headers: { Authorization: "Bearer sk-test" },
    body: audioForm("asr-1.0")
  });
  const speechJson = await speech.json();
  assert(
    speech.status === 200 && typeof speechJson.text === "string" && speechJson.text.includes("地铁"),
    "POST /v1/speech_to_text returns transcript text"
  );

  const transcriptions = await fetch(`${base}/v1/audio/transcriptions`, {
    method: "POST",
    headers: { Authorization: "Bearer sk-test" },
    body: audioForm("whisper-1")
  });
  const transcriptionsJson = await transcriptions.json();
  assert(
    transcriptions.status === 200 && typeof transcriptionsJson.text === "string",
    "POST /v1/audio/transcriptions alias returns transcript text"
  );

  const understandingBody = {
    model: "mock-audio-understanding",
    messages: [
      {
        role: "user",
        content: [
          { type: "text", text: "描述这段现场声音" },
          { type: "input_audio", input_audio: { data: "UklGRg==", format: "wav" } }
        ]
      }
    ]
  };
  const understanding = await postJson(`${base}/v1/chat/completions`, understandingBody, {
    Authorization: "Bearer sk-test"
  });
  const understandingContent = understanding.json?.choices?.[0]?.message?.content ?? "";
  assert(
    understanding.res.status === 200 &&
      understandingContent.includes("环境声") &&
      !understandingContent.trim().startsWith("{"),
    "chat with input_audio and no catalog -> plain audio description"
  );

  const transcriptPrompt =
    prompt.replace("地铁闸机前，准备进站。", "") +
    '\n"audioAnalysisKind":"asr_transcript","audioAnalysis":"请帮我进站，我要坐地铁赶早高峰。"';
  const withTranscript = await postJson(
    `${base}/v1/chat/completions`,
    chatBody(transcriptPrompt),
    { Authorization: "Bearer sk-test" }
  );
  let transcriptParsed = null;
  try {
    transcriptParsed = JSON.parse(withTranscript.json?.choices?.[0]?.message?.content ?? "");
  } catch {
    transcriptParsed = null;
  }
  assert(
    withTranscript.res.status === 200 &&
      transcriptParsed?.scene?.title === "地铁闸机前" &&
      modelServer.getLog().includes("analysis=asr_transcript"),
    "main chat picks scene from audioAnalysis transcript and logs analysis=asr_transcript"
  );
}

async function mcpInit(base, { sse = false } = {}) {
  const suffix = sse ? "?sse=1" : "";
  const init = await postJson(`${base}/mcp${suffix}`, {
    jsonrpc: "2.0",
    id: 1,
    method: "initialize",
    params: { protocolVersion: "2025-03-26", capabilities: {}, clientInfo: { name: "verify", version: "1" } }
  });
  const sessionId = init.res.headers.get("mcp-session-id");
  return { init, sessionId, suffix };
}

function ssePayloads(text) {
  return text
    .split(/\n\n/)
    .map((block) =>
      block
        .split("\n")
        .filter((l) => l.startsWith("data:"))
        .map((l) => l.slice(5).trim())
        .join("\n")
    )
    .filter(Boolean)
    .map((data) => JSON.parse(data));
}

async function checkMcpServer() {
  const base = `http://127.0.0.1:${mcpPort}`;
  console.log("\n== mock-mcp-server ==");

  const health = await (await fetch(`${base}/health`)).json();
  assert(health.ok === true && health.tools.length === 3, "GET /health lists 3 tools");

  const { init, sessionId, suffix } = await mcpInit(base);
  assert(init.res.status === 200 && typeof sessionId === "string", "initialize returns Mcp-Session-Id");
  assert(init.json?.result?.protocolVersion === "2025-03-26", "initialize negotiates protocolVersion");

  const noSession = await postJson(`${base}/mcp`, {
    jsonrpc: "2.0",
    id: 99,
    method: "tools/list",
    params: {}
  });
  assert(noSession.res.status === 404, "tools/list without session -> 404 (expired)");

  const notify = await fetch(`${base}/mcp`, {
    method: "POST",
    headers: { "Content-Type": "application/json", "Mcp-Session-Id": sessionId },
    body: JSON.stringify({ jsonrpc: "2.0", method: "notifications/initialized" })
  });
  assert(notify.status === 202, "notifications/initialized -> 202");

  const headers = { "Mcp-Session-Id": sessionId };
  const page1 = await postJson(
    `${base}/mcp`,
    { jsonrpc: "2.0", id: 2, method: "tools/list", params: {} },
    headers
  );
  assert(
    page1.json?.result?.tools?.length === 2 && page1.json?.result?.nextCursor === "p2",
    "tools/list page 1 has 2 tools + nextCursor=p2"
  );
  const page2 = await postJson(
    `${base}/mcp`,
    { jsonrpc: "2.0", id: 3, method: "tools/list", params: { cursor: "p2" } },
    headers
  );
  const allTools = [...page1.json.result.tools, ...page2.json.result.tools].map((t) => t.name);
  assert(
    page2.json?.result?.tools?.length === 1 &&
      ["metro_gate", "order_takeout", "show_groupbuy"].every((n) => allTools.includes(n)),
    "tools/list page 2 completes the 3-tool catalog"
  );

  const call = await postJson(
    `${base}/mcp`,
    { jsonrpc: "2.0", id: 4, method: "tools/call", params: { name: "metro_gate", arguments: { gate: "entry" } } },
    headers
  );
  assert(
    call.json?.result?.isError === false &&
      String(call.json?.result?.content?.[0]?.text).includes("闸机已打开"),
    "tools/call metro_gate returns success text"
  );
  assert(call.json?.result?.structuredContent?.opened === true, "tools/call keeps structuredContent");

  const failed = await postJson(
    `${base}/mcp`,
    {
      jsonrpc: "2.0",
      id: 5,
      method: "tools/call",
      params: { name: "show_groupbuy", arguments: { fail: true } }
    },
    headers
  );
  assert(failed.json?.result?.isError === true, "tools/call fail=true -> result.isError=true");

  const unknown = await postJson(
    `${base}/mcp`,
    { jsonrpc: "2.0", id: 6, method: "tools/call", params: { name: "nope", arguments: {} } },
    headers
  );
  assert(unknown.json?.error?.code === -32602, "unknown tool -> JSON-RPC error -32602");

  const sseFlow = await mcpInit(base, { sse: true });
  assert(
    sseFlow.init.res.headers.get("content-type")?.includes("text/event-stream") === true,
    "?sse=1 initialize responds with text/event-stream"
  );
  const sseInit = ssePayloads(sseFlow.init.text);
  assert(sseInit[0]?.result?.protocolVersion === "2025-03-26", "SSE initialize carries JSON-RPC result");
  const sseList = await fetch(`${base}/mcp?sse=1`, {
    method: "POST",
    headers: { "Content-Type": "application/json", "Mcp-Session-Id": sseFlow.sessionId },
    body: JSON.stringify({ jsonrpc: "2.0", id: 7, method: "tools/list", params: {} })
  });
  const sseText = await sseList.text();
  assert(
    sseList.headers.get("content-type")?.includes("text/event-stream") === true &&
      ssePayloads(sseText)[0]?.result?.tools?.length === 2,
    "SSE tools/list returns parseable data payload"
  );
}

async function main() {
  const model = startServer("mock-model-server.mjs", { PORT: String(modelPort) });
  const mcp = startServer("mock-mcp-server.mjs", { PORT: String(mcpPort) });
  try {
    await waitForHealth(`http://127.0.0.1:${modelPort}/health`, model, "mock-model-server");
    await waitForHealth(`http://127.0.0.1:${mcpPort}/health`, mcp, "mock-mcp-server");
    await checkModelServer(model);
    await checkMcpServer();
  } finally {
    for (const child of children) {
      if (child.exitCode === null) child.kill();
    }
  }
  console.log(`\n${checks - failures}/${checks} checks passed`);
  if (failures > 0) process.exit(1);
}

main().catch((err) => {
  console.error(err);
  for (const child of children) {
    if (child.exitCode === null) child.kill();
  }
  process.exit(1);
});
