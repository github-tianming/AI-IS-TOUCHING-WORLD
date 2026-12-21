#!/usr/bin/env node
// Minimal Streamable HTTP MCP mock server for AI-is-touching-world.
// No third-party dependencies; run with Node 18+:
//   node scripts/mock-mcp-server.mjs
// Endpoint: POST /mcp   (?sse=1 switches responses to text/event-stream)
// Optional: MOCK_MCP_TOKEN=secret -> requires Authorization: Bearer secret
import http from "node:http";
import crypto from "node:crypto";

const PORT = Number(process.env.PORT || 8788);
const HOST = process.env.HOST || "0.0.0.0";
const REQUIRED_TOKEN = process.env.MOCK_MCP_TOKEN || "";
// Comma-separated tool names that always return isError:true (or "*" for every tool).
const FAIL_TOOLS = (process.env.MOCK_FAIL_TOOL || "")
  .split(",")
  .map((s) => s.trim())
  .filter(Boolean);

function shouldForceFail(toolName) {
  return FAIL_TOOLS.includes("*") || FAIL_TOOLS.includes(toolName);
}

const TOOLS = [
  {
    name: "metro_gate",
    description: "打开地铁闸机（只在用户已到达闸机前时由用户点选调用）",
    inputSchema: {
      type: "object",
      properties: {
        gate: { type: "string", enum: ["entry", "exit"], description: "进站或出站闸机" }
      }
    }
  },
  {
    name: "order_takeout",
    description: "按当前位置与时间整理外卖推荐",
    inputSchema: {
      type: "object",
      properties: {
        cuisine: { type: "string", description: "想吃的口味，可留空" }
      }
    }
  },
  {
    name: "show_groupbuy",
    description: "展示附近商场的团购套餐",
    inputSchema: {
      type: "object",
      properties: {
        area: { type: "string", description: "商圈或商场名称" }
      }
    }
  }
];

/** @type {Map<string, { protocolVersion: string }>} */
const sessions = new Map();

function sendRpc(res, payload, { sse = false, sessionId = null, status = 200 } = {}) {
  const extra = {};
  if (sessionId) extra["Mcp-Session-Id"] = sessionId;
  if (sse) {
    const body = `event: message\ndata: ${JSON.stringify(payload)}\n\n`;
    res.writeHead(status, {
      "Content-Type": "text/event-stream; charset=utf-8",
      "Cache-Control": "no-cache",
      "Content-Length": Buffer.byteLength(body),
      ...extra
    });
    res.end(body);
  } else {
    const body = JSON.stringify(payload);
    res.writeHead(status, {
      "Content-Type": "application/json; charset=utf-8",
      "Content-Length": Buffer.byteLength(body),
      ...extra
    });
    res.end(body);
  }
}

function readBody(req) {
  return new Promise((resolve, reject) => {
    const chunks = [];
    req.on("data", (c) => chunks.push(c));
    req.on("end", () => resolve(Buffer.concat(chunks).toString("utf8")));
    req.on("error", reject);
  });
}

function toolResult(text, isError = false) {
  return {
    content: [{ type: "text", text }],
    isError
  };
}

const server = http.createServer(async (req, res) => {
  let url;
  try {
    url = new URL(req.url, `http://${req.headers.host || "localhost"}`);
  } catch {
    res.writeHead(400).end("bad url");
    return;
  }

  if (req.method === "GET" && url.pathname === "/health") {
    const body = JSON.stringify({ ok: true, sessions: sessions.size, tools: TOOLS.map((t) => t.name) });
    res.writeHead(200, { "Content-Type": "application/json" }).end(body);
    return;
  }

  if (url.pathname !== "/mcp") {
    res.writeHead(404, { "Content-Type": "application/json" }).end(JSON.stringify({ error: { message: "Not found; use POST /mcp" } }));
    return;
  }

  if (req.method !== "POST") {
    res.writeHead(405, { "Content-Type": "application/json" }).end(JSON.stringify({ error: { message: "Use POST /mcp (Streamable HTTP single endpoint)" } }));
    return;
  }

  if (REQUIRED_TOKEN && req.headers.authorization !== `Bearer ${REQUIRED_TOKEN}`) {
    res.writeHead(401, { "Content-Type": "application/json" })
      .end(JSON.stringify({ jsonrpc: "2.0", id: null, error: { code: -32001, message: "Unauthorized: invalid or missing token" } }));
    return;
  }

  let message;
  try {
    const parsed = JSON.parse(await readBody(req));
    message = Array.isArray(parsed) ? parsed[0] : parsed;
  } catch {
    res.writeHead(400, { "Content-Type": "application/json" })
      .end(JSON.stringify({ jsonrpc: "2.0", id: null, error: { code: -32700, message: "Parse error" } }));
    return;
  }
  if (!message || typeof message !== "object" || typeof message.method !== "string") {
    res.writeHead(400, { "Content-Type": "application/json" })
      .end(JSON.stringify({ jsonrpc: "2.0", id: null, error: { code: -32600, message: "Invalid Request" } }));
    return;
  }

  const sse = url.searchParams.get("sse") === "1";
  const method = message.method;
  const id = message.id;
  const incomingSession = req.headers["mcp-session-id"];

  if (method === "initialize") {
    const sessionId = crypto.randomUUID();
    sessions.set(sessionId, { protocolVersion: "2025-03-26" });
    console.log(`[mock-mcp] initialize -> session ${sessionId}`);
    sendRpc(
      res,
      {
        jsonrpc: "2.0",
        id,
        result: {
          protocolVersion: "2025-03-26",
          capabilities: { tools: {} },
          serverInfo: { name: "mock-mcp-server", version: "1.0.0" }
        }
      },
      { sse, sessionId }
    );
    return;
  }

  if (method === "notifications/initialized") {
    res.writeHead(202, incomingSession ? { "Mcp-Session-Id": incomingSession } : {}).end();
    return;
  }

  if (!incomingSession || !sessions.has(incomingSession)) {
    res.writeHead(404, { "Content-Type": "application/json" }).end(
      JSON.stringify({
        jsonrpc: "2.0",
        id: id ?? null,
        error: { code: -32000, message: "Session not found (expired); initialize again" }
      })
    );
    return;
  }

  if (method === "tools/list") {
    const cursor = message.params?.cursor;
    let result;
    if (!cursor) {
      result = { tools: [TOOLS[0], TOOLS[1]], nextCursor: "p2" };
    } else if (cursor === "p2") {
      result = { tools: [TOOLS[2]] };
    } else {
      result = { tools: [] };
    }
    console.log(`[mock-mcp] tools/list cursor=${cursor ?? "(none)"}`);
    sendRpc(res, { jsonrpc: "2.0", id, result }, { sse, sessionId: incomingSession });
    return;
  }

  if (method === "tools/call") {
    const name = message.params?.name;
    const args = message.params?.arguments && typeof message.params.arguments === "object" ? message.params.arguments : {};
    const known = TOOLS.some((t) => t.name === name);
    console.log(`[mock-mcp] tools/call name=${name} args=${JSON.stringify(args)}`);
    if (!known) {
      sendRpc(
        res,
        { jsonrpc: "2.0", id, error: { code: -32602, message: `Unknown tool: ${name}` } },
        { sse, sessionId: incomingSession }
      );
      return;
    }
    if (args.fail === true || args.fail === "true") {
      sendRpc(
        res,
        { jsonrpc: "2.0", id, result: toolResult(`工具 ${name} 返回业务错误：参数无效或目标拒绝执行`, true) },
        { sse, sessionId: incomingSession }
      );
      return;
    }
    if (shouldForceFail(name)) {
      console.log(`[mock-mcp] tools/call ${name} forced business failure (isError=true)`);
      sendRpc(
        res,
        { jsonrpc: "2.0", id, result: toolResult(`工具 ${name} 返回业务错误：参数无效或目标拒绝执行`, true) },
        { sse, sessionId: incomingSession }
      );
      return;
    }
    let text;
    let structured;
    if (name === "metro_gate") {
      const gate = args.gate === "exit" ? "出站" : "进站";
      text = `闸机已打开（${gate}），请通行`;
      structured = { opened: true, gate: args.gate || "entry" };
    } else if (name === "order_takeout") {
      text = "已为你整理附近外卖推荐：3 家 30 分钟内送达，首单减 8 元";
      structured = { recommendations: 3, etaMinutes: 30 };
    } else {
      text = "附近商场团购：双人套餐 8 折，可到店核销";
      structured = { deals: 1, discount: "20%" };
    }
    sendRpc(
      res,
      { jsonrpc: "2.0", id, result: { ...toolResult(text, false), structuredContent: structured } },
      { sse, sessionId: incomingSession }
    );
    return;
  }

  sendRpc(
    res,
    { jsonrpc: "2.0", id, error: { code: -32601, message: `Method not found: ${method}` } },
    { sse, sessionId: incomingSession }
  );
});

server.listen(PORT, HOST, () => {
  console.log(`Mock MCP server (Streamable HTTP) listening on http://${HOST}:${PORT}/mcp`);
  console.log("  tools: metro_gate, order_takeout, show_groupbuy (tools/list is paginated: 2 + 1)");
  console.log("  flags: append ?sse=1 to the URL for text/event-stream responses");
  if (REQUIRED_TOKEN) console.log("  auth:  Authorization: Bearer <MOCK_MCP_TOKEN> is required");
  if (FAIL_TOOLS.length > 0) console.log(`  fail  : MOCK_FAIL_TOOL -> isError=true for ${FAIL_TOOLS.join(", ")}`);
});
