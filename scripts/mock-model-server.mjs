#!/usr/bin/env node
// Minimal OpenAI-compatible mock endpoint for AI-is-touching-world.
// No third-party dependencies; run with Node 18+:
//   node scripts/mock-model-server.mjs
// Optional query flags on /v1/chat/completions:
//   ?reject_audio=1   -> returns HTTP 400 when the request contains input_audio
//   ?reject_params=1  -> returns HTTP 400 when temperature / max_tokens are present
//   ?malformed=1      -> first attempt returns non-JSON prose (to exercise the format retry)
import http from "node:http";
import { readFileSync } from "node:fs";

const PORT = Number(process.env.PORT || 8787);
const HOST = process.env.HOST || "0.0.0.0";
const MODEL = process.env.MOCK_MODEL || "mock-multimodal";
const VERSION = "1.0.0";
// Environment switches mirror the query flags so an app that forbids query params on
// the model base URL can still be pointed at a failure-mode mock on a dedicated port.
const ENV_REJECT_AUDIO = process.env.MOCK_REJECT_AUDIO === "1";
const ENV_REJECT_PARAMS = process.env.MOCK_REJECT_PARAMS === "1";
const ENV_MALFORMED = process.env.MOCK_MALFORMED === "1";
const ENV_ASR_FAIL = process.env.MOCK_ASR_FAIL === "1";
const ASR_TEXT = "请帮我进站，我要坐地铁赶早高峰。";
const AUDIO_DESCRIPTION =
  "环境声：持续的地铁铁轨摩擦声与报站提示音，夹杂人群嘈杂；人声：有人提到“进站”“赶早高峰”，语气匆忙。";

const SCENES = {
  metro: {
    title: "地铁闸机前",
    summary: "你正站在地铁闸机前，准备进站乘车；画面与声音都指向通勤场景。",
    signals: ["闸机/站厅画面", "语音提到进站", "早高峰时间", "位置靠近地铁站"]
  },
  mall: {
    title: "商场里",
    summary: "你身处商场内部，接近用餐或闲逛时段，附近有不少到店团购与餐饮选择。",
    signals: ["商场室内画面", "Wi-Fi 环境", "午后时段", "位置在商圈"]
  },
  home: {
    title: "在家 · 饭点",
    summary: "你似乎在家，手机处于充电或 Wi-Fi 环境，现在正好是饭点。",
    signals: ["室内居家画面", "Wi-Fi", "充电中", "饭点时间"]
  },
  generic: {
    title: "此刻的场景",
    summary: "根据这次短片、声音与传感器读数，AI 判断你正需要一些当下可执行的选择。",
    signals: ["短片画面", "环境声音", "传感器摘要"]
  }
};

const MCP_TITLES = {
  metro_gate: {
    title: "让出行助手打开闸机",
    subtitle: "调用已连接的 MCP 工具 metro_gate",
    reason: "你就在闸机前，这是最直接的一步",
    arguments: { gate: "entry" }
  },
  order_takeout: {
    title: "让生活助手推荐外卖",
    subtitle: "调用已连接的 MCP 工具 order_takeout",
    reason: "在家且到饭点，点外卖最省事",
    arguments: {}
  },
  show_groupbuy: {
    title: "让生活助手找商场团购",
    subtitle: "调用已连接的 MCP 工具 show_groupbuy",
    reason: "你在商场里，附近团购可以马上用",
    arguments: { area: "附近商场" }
  }
};

const APP_TITLES = {
  "app:alipay_metro": {
    title: "打开支付宝乘车码",
    subtitle: "弹出地铁/公交乘车码，也可在卡包用 NFC 交通卡",
    reason: "闸机前最快通行的方式"
  },
  "app:meituan_home": {
    title: "打开美团看团购",
    subtitle: "查看附近团购、到店套餐或外卖",
    reason: "商场里吃饭先看团购更划算"
  },
  "app:dianping_home": {
    title: "打开大众点评",
    subtitle: "看附近餐厅评分、排队与套餐",
    reason: "选餐厅前先看评价"
  },
  "app:eleme_home": {
    title: "打开饿了么点外卖",
    subtitle: "点外卖、买菜或看附近餐饮优惠",
    reason: "在家到饭点，直接点外卖"
  },
  "app:alipay": {
    title: "打开支付宝",
    subtitle: "付款码、卡包、出行与小程序",
    reason: "常用支付入口"
  },
  "app:wechat": {
    title: "打开微信",
    subtitle: "扫一扫、乘车码、小程序",
    reason: "常用入口"
  }
};

function sendJson(res, status, body, extraHeaders = {}) {
  const payload = JSON.stringify(body);
  res.writeHead(status, {
    "Content-Type": "application/json; charset=utf-8",
    "Content-Length": Buffer.byteLength(payload),
    ...extraHeaders
  });
  res.end(payload);
}

function readBody(req) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    req.on("data", (c) => chunks.push(c));
    req.on("end", () => resolve(Buffer.concat(chunks).toString("utf8")));
    req.on("error", reject);
  });
}

function readRawBody(req) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    req.on("data", (c) => chunks.push(c));
    req.on("end", () => resolve(Buffer.concat(chunks)));
    req.on("error", reject);
  });
}

function messageText(content) {
  if (typeof content === "string") return content;
  if (!Array.isArray(content)) return "";
  return content
    .filter((part) => part && part.type === "text" && typeof part.text === "string")
    .map((part) => part.text)
    .join("\n");
}

function hasAudioPart(body) {
  for (const message of body.messages || []) {
    if (Array.isArray(message.content)) {
      if (message.content.some((part) => part && part.type === "input_audio")) return true;
    }
  }
  return false;
}

function extractBlock(text, tag) {
  const match = new RegExp(`<${tag}>\\s*([\\s\\S]*?)\\s*</${tag}>`).exec(text);
  return match ? match[1] : "";
}

function parseCatalog(text) {
  const raw = extractBlock(text, "capability_catalog_json");
  if (!raw) return [];
  try {
    const parsed = JSON.parse(raw);
    return Array.isArray(parsed.capabilities) ? parsed.capabilities : [];
  } catch {
    return [];
  }
}

function pickScene(userText) {
  if (/地铁|闸机|进站|metro_gate|metro/i.test(userText)) return SCENES.metro;
  if (/商场|团购|逛|show_groupbuy|meituan/i.test(userText)) return SCENES.mall;
  if (/在家|外卖|饭点|order_takeout|eleme/i.test(userText)) return SCENES.home;
  return SCENES.generic;
}

function buildAnalysis(userText, catalog) {
  const scene = pickScene(userText);
  const refs = new Map(catalog.map((c) => [c.ref, c]));
  const ordered = [];

  const priority = [
    ...Object.keys(MCP_TITLES).map((name) => `::${name}`),
    ...Object.keys(APP_TITLES)
  ];

  function refMatches(ref, key) {
    if (key.startsWith("::")) {
      const toolName = key.slice(2);
      return ref.startsWith("mcp:") && ref.endsWith(`:${toolName}`);
    }
    return ref === key;
  }

  for (const key of priority) {
    for (const ref of refs.keys()) {
      if (refMatches(ref, key) && !ordered.some((o) => o.ref === ref)) {
        ordered.push({ ref, key });
        break;
      }
    }
  }
  for (const ref of refs.keys()) {
    if (!ordered.some((o) => o.ref === ref)) ordered.push({ ref, key: null });
    if (ordered.length >= 3) break;
  }

  const confidences = [0.93, 0.8, 0.64];
  const options = ordered.slice(0, 3).map((item, index) => {
    const entry = refs.get(item.ref) || {};
    const mcpName = item.ref.startsWith("mcp:") ? item.ref.split(":").slice(2).join(":") : null;
    const preset = (mcpName && MCP_TITLES[mcpName]) || APP_TITLES[item.ref] || null;
    const fallbackTitle = `试试「${entry.title || item.ref}」`;
    const option = {
      ref: item.ref,
      title: preset?.title || fallbackTitle,
      subtitle: preset?.subtitle || (entry.description || "由 Mock 模型从能力目录中挑选").slice(0, 80),
      reason: preset?.reason || `与场景「${scene.title}」相关`,
      confidence: confidences[index]
    };
    if (mcpName) {
      option.arguments = preset?.arguments || {};
    }
    return option;
  });

  return {
    scene: {
      title: scene.title,
      summary: scene.summary,
      confidence: 0.86,
      signals: scene.signals.slice(0, 6)
    },
    options
  };
}

function completionResponse(content) {
  return {
    id: `chatcmpl-mock-${Date.now()}`,
    object: "chat.completion",
    created: Math.floor(Date.now() / 1000),
    model: MODEL,
    choices: [
      {
        index: 0,
        message: { role: "assistant", content },
        finish_reason: "stop"
      }
    ],
    usage: { prompt_tokens: 0, completion_tokens: 0, total_tokens: 0 }
  };
}

const server = http.createServer(async (req, res) => {
  let url;
  try {
    url = new URL(req.url, `http://${req.headers.host || "localhost"}`);
  } catch {
    return sendJson(res, 400, { error: { message: "bad request url" } });
  }

  if (req.method === "GET" && url.pathname === "/health") {
    return sendJson(res, 200, { ok: true, model: MODEL, version: VERSION });
  }

  if (req.method === "GET" && url.pathname === "/v1/models") {
    return sendJson(res, 200, {
      object: "list",
      data: [
        { id: MODEL, object: "model", owned_by: "mock" },
        { id: "mock-multimodal-mini", object: "model", owned_by: "mock" }
      ]
    });
  }

  if (
    req.method === "POST" &&
    (url.pathname === "/v1/speech_to_text" || url.pathname === "/v1/audio/transcriptions")
  ) {
    const auth = req.headers.authorization || "";
    if (!/^Bearer\s+\S+/i.test(auth)) {
      return sendJson(res, 401, { error: { message: "Missing API key (Authorization: Bearer ...)", type: "authentication_error" } });
    }
    const raw = await readRawBody(req);
    if (ENV_ASR_FAIL) {
      console.log(`[mock-model] ${url.pathname} forced failure -> 500 (MOCK_ASR_FAIL=1)`);
      return sendJson(res, 500, { error: { message: "mock speech analysis failure", type: "server_error" } });
    }
    // Multipart part headers may include extra lines (e.g. OkHttp sends Content-Length) before the blank line.
    const modelMatch = /name="model"(?:\r\n[^\r\n]+)*\r\n\r\n([^\r\n]+)/.exec(raw.toString("latin1"));
    const hasWav = raw.includes(Buffer.from("RIFF")) && raw.includes(Buffer.from("WAVE"));
    if (!hasWav) {
      return sendJson(res, 400, { error: { message: "file (wav) is required", type: "invalid_request_error" } });
    }
    const model = modelMatch ? modelMatch[1] : "(none)";
    console.log(`[mock-model] ${url.pathname} model=${model} bytes=${raw.length} wav=true -> text=${ASR_TEXT}`);
    return sendJson(res, 200, { text: ASR_TEXT, duration: 6.0, trace_id: `mock-asr-${Date.now()}` });
  }

  if (req.method === "POST" && url.pathname === "/v1/chat/completions") {
    const auth = req.headers.authorization || "";
    if (!/^Bearer\s+\S+/i.test(auth)) {
      return sendJson(res, 401, { error: { message: "Missing API key (Authorization: Bearer ...)", type: "authentication_error" } });
    }

    let body;
    try {
      body = JSON.parse(await readBody(req));
    } catch {
      return sendJson(res, 400, { error: { message: "Invalid JSON body", type: "invalid_request_error" } });
    }
    if (!body || typeof body !== "object" || !Array.isArray(body.messages)) {
      return sendJson(res, 400, { error: { message: "messages is required", type: "invalid_request_error" } });
    }

    const messages = body.messages;
    const systemText = messageText(messages.find((m) => m.role === "system")?.content);
    const userMessages = messages.filter((m) => m.role === "user");
    const userText = userMessages.map((m) => messageText(m.content)).join("\n");
    const hasAssistant = messages.some((m) => m.role === "assistant");

    if ((url.searchParams.get("reject_audio") === "1" || ENV_REJECT_AUDIO) && hasAudioPart(body)) {
      console.log(`[mock-model] reject audio -> 400 (messages=${messages.length}, images=${countParts(messages, "image_url")}, audio=true)`);
      return sendJson(res, 400, {
        error: { message: "input_audio is not supported by this mock endpoint", type: "invalid_request_error" }
      });
    }

    if (
      (url.searchParams.get("reject_params") === "1" || ENV_REJECT_PARAMS) &&
      (body.temperature !== undefined || body.max_tokens !== undefined)
    ) {
      console.log(`[mock-model] reject params -> 400 (temperature/max_tokens present)`);
      return sendJson(res, 400, {
        error: { message: "Unsupported parameter: temperature", type: "invalid_request_error" }
      });
    }

    // Audio-understanding stage: an audio-carrying request with no capability catalog asks only
    // for a plain-text description of speech + ambient sound (not the scene-analysis JSON).
    if (hasAudioPart(body) && !userText.includes("capability_catalog_json")) {
      console.log(
        `[mock-model] audio understanding: plain-text description (messages=${messages.length}, images=${countParts(messages, "image_url")}) -> ${AUDIO_DESCRIPTION}`
      );
      return sendJson(res, 200, completionResponse(AUDIO_DESCRIPTION));
    }

    if ((url.searchParams.get("malformed") === "1" || ENV_MALFORMED) && !hasAssistant) {
      console.log(`[mock-model] malformed first attempt -> 200 non-JSON prose`);
      const content = "好的，我先随便说说：这里看起来像是地铁站或者商场，但我忘记了输出 JSON。";
      return sendJson(res, 200, completionResponse(content));
    }

    const catalog = parseCatalog(userText);
    const analysis = buildAnalysis(userText, catalog);
    const content = JSON.stringify(analysis);
    const analysisKind = /"audioAnalysisKind"\s*:\s*"([a-z_]+)"/.exec(userText)?.[1] || "none";
    console.log(
      `[mock-model] chat: ${messages.length} messages, images=${countParts(messages, "image_url")}, audio=${hasAudioPart(body)}, analysis=${analysisKind}, catalog=${catalog.length}, scene=${analysis.scene.title}, options=${analysis.options.map((o) => o.ref).join("|") || "(none)"}`
    );
    return sendJson(res, 200, completionResponse(content));
  }

  sendJson(res, 404, { error: { message: `Not found: ${req.method} ${url.pathname}` } });
});

function countParts(messages, type) {
  let n = 0;
  for (const m of messages) {
    if (Array.isArray(m.content)) n += m.content.filter((p) => p && p.type === type).length;
  }
  return n;
}

server.listen(PORT, HOST, () => {
  console.log(`Mock OpenAI-compatible endpoint listening on http://${HOST}:${PORT}/v1 (model: ${MODEL})`);
  console.log("  GET  /v1/models");
  console.log("  POST /v1/chat/completions");
  console.log("  POST /v1/speech_to_text  (multipart: model + file)");
  console.log("  POST /v1/audio/transcriptions  (OpenAI-style alias)");
  console.log("  flags: ?reject_audio=1  ?reject_params=1  ?malformed=1");
  console.log(`  env   : MOCK_REJECT_AUDIO=${ENV_REJECT_AUDIO ? 1 : 0}  MOCK_REJECT_PARAMS=${ENV_REJECT_PARAMS ? 1 : 0}  MOCK_MALFORMED=${ENV_MALFORMED ? 1 : 0}  MOCK_ASR_FAIL=${ENV_ASR_FAIL ? 1 : 0}`);
});
