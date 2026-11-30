#!/usr/bin/env node
/**
 * Notesis PC Companion Client Server (zero external dependencies).
 *
 * Serves the keyboard-first PC web workspace for simultaneous editing of
 * text boxes, structured tables, and syntax-highlighted code blocks alongside
 * a tablet's live handwriting over LAN direct or encrypted relay connections.
 *
 * Usage: node tools/pc-client/server.mjs [--port 47840]
 */
import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const PUBLIC_DIR = path.join(__dirname, 'public');

const MIME = {
  '.html': 'text/html; charset=utf-8',
  '.js': 'application/javascript; charset=utf-8',
  '.mjs': 'application/javascript; charset=utf-8',
  '.css': 'text/css; charset=utf-8',
  '.json': 'application/json; charset=utf-8',
  '.svg': 'image/svg+xml',
};

export function createPcClientServer() {
  return http.createServer((req, res) => {
    const url = new URL(req.url || '/', 'http://localhost');
    let reqPath = url.pathname === '/' ? '/index.html' : url.pathname;
    if (reqPath === '/crdt.mjs') {
      const file = path.join(__dirname, 'crdt.mjs');
      res.writeHead(200, { 'Content-Type': MIME['.mjs'] });
      fs.createReadStream(file).pipe(res);
      return;
    }
    const safe = path.normalize(reqPath).replace(/^(\.\.[/\\])+/, '');
    const full = path.join(PUBLIC_DIR, safe);
    if (!full.startsWith(PUBLIC_DIR) || !fs.existsSync(full) || fs.statSync(full).isDirectory()) {
      res.writeHead(404, { 'Content-Type': 'text/plain' });
      res.end('Not found');
      return;
    }
    const ext = path.extname(full);
    res.writeHead(200, { 'Content-Type': MIME[ext] || 'application/octet-stream' });
    fs.createReadStream(full).pipe(res);
  });
}

const isMain = process.argv[1] && import.meta.url.endsWith(process.argv[1].replace(/\\/g, '/'));
if (isMain) {
  const portIdx = process.argv.indexOf('--port');
  const port = portIdx >= 0 ? parseInt(process.argv[portIdx + 1], 10) : 47840;
  const server = createPcClientServer();
  server.listen(port, '127.0.0.1', () => {
    console.log(`Notesis PC client ready at http://127.0.0.1:${port}`);
  });
}
