const http = require("node:http");
const fs = require("node:fs");
const path = require("node:path");

process.env.FUNCTIONS_EMULATOR = "true";

const argv = process.argv.slice(2);
const portArgIndex = argv.findIndex((a) => a === "--port" || a === "-p");
const port = Number(
  portArgIndex !== -1 && argv[portArgIndex + 1] ? argv[portArgIndex + 1] : process.env.PORT || 4000
);
const host = process.env.HOST || "0.0.0.0";

const { miraMediaApi } = require("./index.js");

const publicDir = path.join(__dirname, "..", "public");

const MIME = {
  ".html": "text/html; charset=utf-8",
  ".js": "text/javascript; charset=utf-8",
  ".css": "text/css; charset=utf-8",
  ".json": "application/json; charset=utf-8",
  ".jpg": "image/jpeg",
  ".jpeg": "image/jpeg",
  ".png": "image/png",
  ".svg": "image/svg+xml",
  ".ico": "image/x-icon",
};

function serveStatic(req, res) {
  const urlPath = decodeURIComponent((req.url || "/").split("?")[0]);
  let filePath = path.join(publicDir, urlPath);
  if (!filePath.startsWith(publicDir)) {
    res.writeHead(403).end("Forbidden");
    return;
  }
  if (fs.existsSync(filePath) && fs.statSync(filePath).isDirectory()) {
    filePath = path.join(filePath, "index.html");
  }
  if (!fs.existsSync(filePath) || !fs.statSync(filePath).isFile()) {
    res.writeHead(404, { "Content-Type": "text/plain; charset=utf-8" }).end("Not found");
    return;
  }
  const ext = path.extname(filePath).toLowerCase();
  res.writeHead(200, { "Content-Type": MIME[ext] || "application/octet-stream" });
  fs.createReadStream(filePath).pipe(res);
}

const server = http.createServer((req, res) => {
  const urlPath = (req.url || "/").split("?")[0];
  if (urlPath === "/" || urlPath === "/index.html") {
    serveStatic(req, res);
    return;
  }
  if (urlPath.startsWith("/v1/") || urlPath === "/health" || urlPath === "/miraMediaApi") {
    miraMediaApi(req, res);
    return;
  }
  serveStatic(req, res);
});

server.listen(port, host, () => {
  console.log(`MIRA AI dev server listening on http://${host}:${port}`);
});
