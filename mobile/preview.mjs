// Local web preview and same-origin API proxy. No CORS/backend changes needed.
import http from "node:http";
import https from "node:https";
import { createReadStream } from "node:fs";
import { stat } from "node:fs/promises";
import { dirname, extname, resolve, sep } from "node:path";
import { fileURLToPath } from "node:url";
import { createGeocodingProxy } from "./geocodingProxy.mjs";

const root = resolve(dirname(fileURLToPath(import.meta.url)), "dist");
const backend = new URL(
  process.env.API_PROXY_TARGET ?? "http://localhost:8080",
);
if (!["http:", "https:"].includes(backend.protocol))
  throw new Error("API_PROXY_TARGET must be HTTP(S).");
const mime = {
  ".html": "text/html; charset=utf-8",
  ".js": "text/javascript; charset=utf-8",
  ".json": "application/json",
  ".ttf": "font/ttf",
  ".png": "image/png",
  ".css": "text/css",
};
const geocoding = createGeocodingProxy({
  base: process.env.GEOCODING_PROXY_TARGET || "https://photon.komoot.io",
});
const server = http.createServer(async (req, res) => {
  if (req.url?.startsWith("/geocoding/")) {
    await geocoding(req, res);
    return;
  }
  if (req.url?.startsWith("/api/v1/")) {
    const upstream = (backend.protocol === "https:" ? https : http).request(
      new URL(req.url, backend),
      { method: req.method, headers: { ...req.headers, host: backend.host } },
      (upstreamResponse) => {
        res.writeHead(
          upstreamResponse.statusCode ?? 502,
          upstreamResponse.headers,
        );
        upstreamResponse.pipe(res);
      },
    );
    upstream.on("error", () => {
      if (!res.headersSent)
        res.writeHead(502, { "Content-Type": "application/json" });
      res.end(JSON.stringify({ code: "BACKEND_UNAVAILABLE" }));
    });
    res.on("close", () => upstream.destroy());
    req.pipe(upstream);
    return;
  }
  try {
    const pathname = decodeURIComponent(
      new URL(req.url ?? "/", "http://localhost").pathname,
    );
    const target = resolve(
      root,
      `.${pathname === "/" ? "/index.html" : pathname}`,
    );
    if (!target.startsWith(root + sep)) {
      res.writeHead(403);
      res.end();
      return;
    }
    if (!(await stat(target)).isFile()) {
      res.writeHead(404);
      res.end();
      return;
    }
    res.writeHead(200, {
      "Content-Type": mime[extname(target)] ?? "application/octet-stream",
    });
    const stream = createReadStream(target);
    stream.on("error", () => res.destroy());
    stream.pipe(res);
  } catch {
    res.writeHead(404);
    res.end("Run npm run export:web before preview.");
  }
});
server.listen(Number(process.env.PORT ?? 4173), "127.0.0.1", () =>
  console.log("SocialShare preview: http://localhost:4173"),
);
