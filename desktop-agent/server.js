import fs from "node:fs/promises";
import path from "node:path";
import { fileURLToPath } from "node:url";
import Fastify from "fastify";
import cors from "@fastify/cors";
import multipart from "@fastify/multipart";
import fastifyStatic from "@fastify/static";
import websocket from "@fastify/websocket";
import mime from "mime-types";
import { nanoid } from "nanoid";

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const rootDir = path.resolve(__dirname, "..");
const mobileDir = path.join(rootDir, "mobile-ar", "dist");
const libraryDir = path.join(rootDir, "shared-library");
const apkPath = path.join(rootDir, "work", "hand-camera-ar-debug.apk");
const host = process.env.HOST || "0.0.0.0";
const port = Number(process.env.PORT || 8787);

await fs.mkdir(libraryDir, { recursive: true });

const app = Fastify({ logger: true });
await app.register(cors, { origin: true });
await app.register(multipart, { limits: { fileSize: 1024 * 1024 * 500 } });
await app.register(websocket);

const clients = new Set();

function broadcast(message) {
  const payload = JSON.stringify(message);
  for (const client of clients) {
    if (client.readyState === 1) {
      client.send(payload);
    }
  }
}

async function listAssets() {
  const entries = await fs.readdir(libraryDir, { withFileTypes: true });
  const assets = [];
  for (const entry of entries) {
    if (!entry.isFile()) continue;
    const filePath = path.join(libraryDir, entry.name);
    const stat = await fs.stat(filePath);
    assets.push({
      id: path.parse(entry.name).name,
      name: entry.name,
      size: stat.size,
      type: mime.lookup(entry.name) || "application/octet-stream",
      url: `/api/assets/${encodeURIComponent(entry.name)}`,
    });
  }
  return assets.sort((a, b) => a.name.localeCompare(b.name));
}

app.get("/api/health", async () => ({
  ok: true,
  service: "hand-camera-desktop-agent",
}));

app.get("/api/assets", async () => listAssets());

app.post("/api/assets", async (request, reply) => {
  const data = await request.file();
  if (!data) {
    return reply.code(400).send({ error: "missing file" });
  }

  const safeName = data.filename.replace(/[<>:"/\\|?*\x00-\x1F]/g, "_");
  const fileName = `${nanoid(8)}-${safeName}`;
  const filePath = path.join(libraryDir, fileName);
  await fs.writeFile(filePath, await data.toBuffer());

  const asset = {
    id: path.parse(fileName).name,
    name: fileName,
    size: (await fs.stat(filePath)).size,
    type: mime.lookup(fileName) || data.mimetype || "application/octet-stream",
    url: `/api/assets/${encodeURIComponent(fileName)}`,
  };

  broadcast({ type: "asset-added", asset });
  return asset;
});

app.get("/api/assets/:name", async (request, reply) => {
  const fileName = path.basename(request.params.name);
  const filePath = path.join(libraryDir, fileName);
  return reply.type(mime.lookup(fileName) || "application/octet-stream").send(await fs.readFile(filePath));
});

app.get("/hand-camera-ar-debug.apk", async (_request, reply) => {
  return reply
    .header("Content-Disposition", "attachment; filename=\"hand-camera-ar-debug.apk\"")
    .type("application/vnd.android.package-archive")
    .send(await fs.readFile(apkPath));
});

app.register(async (server) => {
  server.get("/ws", { websocket: true }, (socket) => {
    clients.add(socket);
    socket.send(JSON.stringify({ type: "hello", assetsUrl: "/api/assets" }));
    socket.on("message", (raw) => {
      try {
        broadcast({ type: "peer-message", payload: JSON.parse(raw.toString()) });
      } catch {
        broadcast({ type: "peer-message", payload: raw.toString() });
      }
    });
    socket.on("close", () => clients.delete(socket));
  });
});

try {
  await fs.access(mobileDir);
  await app.register(fastifyStatic, {
    root: mobileDir,
    prefix: "/",
    cacheControl: false,
    setHeaders(response) {
      response.setHeader("Cache-Control", "no-store");
    },
  });
  app.setNotFoundHandler((request, reply) => {
    if (request.raw.url?.startsWith("/api/") || request.raw.url?.startsWith("/ws")) {
      reply.code(404).send({ error: "not found" });
      return;
    }
    reply.sendFile("index.html");
  });
} catch {
  app.get("/", async () => ({
    ok: true,
    message: "Build mobile-ar first with npm run build in mobile-ar.",
  }));
}

await app.listen({ host, port });
console.log(`Desktop agent running at http://localhost:${port}`);
