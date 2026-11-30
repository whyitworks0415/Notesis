#!/usr/bin/env node
/**
 * Notesis Zero-Knowledge Encrypted Relay Server (RFC 6455 WebSocket + HTTP).
 *
 * Routes AES-256-GCM encrypted envelopes by room id when tablets/PCs are on
 * different networks. The relay never receives room keys or plaintext notes;
 * it validates envelope framing and forwards opaque ciphertext between peers.
 *
 * Usage: node tools/collab-relay/server.mjs [--port 47830] [--host 0.0.0.0]
 */
import http from 'node:http';
import crypto from 'node:crypto';

const WS_GUID = '258EAFA5-E914-47DA-95CA-C5AB0DC85B11';
const MAX_FRAME_BYTES = 2 * 1024 * 1024;
const MAX_HISTORY_PER_ROOM = 512;

export function encodeWsFrame(payload, opcode = 0x1) {
  const data = Buffer.isBuffer(payload) ? payload : Buffer.from(payload, 'utf8');
  const len = data.length;
  let header;
  if (len < 126) {
    header = Buffer.alloc(2);
    header[0] = 0x80 | opcode;
    header[1] = len;
  } else if (len < 65536) {
    header = Buffer.alloc(4);
    header[0] = 0x80 | opcode;
    header[1] = 126;
    header.writeUInt16BE(len, 2);
  } else {
    header = Buffer.alloc(10);
    header[0] = 0x80 | opcode;
    header[1] = 127;
    header.writeBigUInt64BE(BigInt(len), 2);
  }
  return Buffer.concat([header, data]);
}

export function createWsFrameParser(onFrame) {
  let buf = Buffer.alloc(0);
  return function push(chunk) {
    buf = Buffer.concat([buf, chunk]);
    while (buf.length >= 2) {
      const b0 = buf[0];
      const b1 = buf[1];
      const opcode = b0 & 0x0f;
      const masked = (b1 & 0x80) !== 0;
      let payloadLen = b1 & 0x7f;
      let offset = 2;
      if (payloadLen === 126) {
        if (buf.length < 4) return;
        payloadLen = buf.readUInt16BE(2);
        offset = 4;
      } else if (payloadLen === 127) {
        if (buf.length < 10) return;
        const big = buf.readBigUInt64BE(2);
        if (big > BigInt(MAX_FRAME_BYTES)) {
          buf = Buffer.alloc(0);
          return;
        }
        payloadLen = Number(big);
        offset = 10;
      }
      if (payloadLen > MAX_FRAME_BYTES) {
        buf = Buffer.alloc(0);
        return;
      }
      const maskLen = masked ? 4 : 0;
      if (buf.length < offset + maskLen + payloadLen) return;
      const payload = Buffer.allocUnsafe(payloadLen);
      if (masked) {
        const mask = buf.subarray(offset, offset + 4);
        const start = offset + 4;
        for (let i = 0; i < payloadLen; i++) {
          payload[i] = buf[start + i] ^ mask[i & 3];
        }
      } else {
        buf.copy(payload, 0, offset, offset + payloadLen);
      }
      buf = buf.subarray(offset + maskLen + payloadLen);
      onFrame(opcode, payload);
    }
  };
}

export function createRelayServer() {
  /** @type {Map<string, Set<{socket: import('node:net').Socket, peerId: string}>>} */
  const rooms = new Map();
  /** @type {Map<string, string[]>} */
  const history = new Map();

  function getRoom(roomId) {
    let set = rooms.get(roomId);
    if (!set) {
      set = new Set();
      rooms.set(roomId, set);
    }
    return set;
  }

  function recordEnvelope(roomId, rawJson) {
    let list = history.get(roomId);
    if (!list) {
      list = [];
      history.set(roomId, list);
    }
    list.push(rawJson);
    if (list.length > MAX_HISTORY_PER_ROOM) {
      list.splice(0, list.length - MAX_HISTORY_PER_ROOM);
    }
  }

  function broadcast(roomId, rawJson, excludeSocket = null) {
    const frame = encodeWsFrame(rawJson, 0x1);
    const set = rooms.get(roomId);
    if (!set) return 0;
    let sent = 0;
    for (const client of set) {
      if (client.socket === excludeSocket || client.socket.destroyed) continue;
      try {
        client.socket.write(frame);
        sent++;
      } catch {
        // Ignore broken peer sockets; cleaned up on close.
      }
    }
    return sent;
  }

  const server = http.createServer((req, res) => {
    const url = new URL(req.url || '/', 'http://localhost');
    if (url.pathname === '/health') {
      res.writeHead(200, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify({ ok: true, rooms: rooms.size }));
      return;
    }
    // HTTP fallback for restricted networks: POST /room/<id>/send and GET /room/<id>/poll?since=<n>
    const m = url.pathname.match(/^\/room\/([A-Za-z0-9_.-]{1,64})\/(send|poll)$/);
    if (m) {
      const roomId = m[1];
      const action = m[2];
      res.setHeader('Access-Control-Allow-Origin', '*');
      res.setHeader('Access-Control-Allow-Headers', 'Content-Type');
      if (req.method === 'OPTIONS') {
        res.writeHead(204);
        res.end();
        return;
      }
      if (action === 'poll' && req.method === 'GET') {
        const since = Math.max(0, parseInt(url.searchParams.get('since') || '0', 10) || 0);
        const list = history.get(roomId) || [];
        const items = list.slice(since).map((s) => JSON.parse(s));
        res.writeHead(200, { 'Content-Type': 'application/json' });
        res.end(JSON.stringify({ ok: true, cursor: list.length, envelopes: items }));
        return;
      }
      if (action === 'send' && req.method === 'POST') {
        const chunks = [];
        let total = 0;
        req.on('data', (c) => {
          total += c.length;
          if (total <= MAX_FRAME_BYTES) chunks.push(c);
        });
        req.on('end', () => {
          try {
            const raw = Buffer.concat(chunks).toString('utf8');
            const env = JSON.parse(raw);
            if (!env || env.v !== 1 || typeof env.iv !== 'string' || typeof env.ct !== 'string') {
              res.writeHead(400, { 'Content-Type': 'application/json' });
              res.end(JSON.stringify({ ok: false, error: 'Invalid encrypted envelope' }));
              return;
            }
            env.room = roomId;
            const serialized = JSON.stringify(env);
            recordEnvelope(roomId, serialized);
            const forwarded = broadcast(roomId, serialized);
            res.writeHead(200, { 'Content-Type': 'application/json' });
            res.end(JSON.stringify({ ok: true, forwarded, cursor: (history.get(roomId) || []).length }));
          } catch {
            res.writeHead(400, { 'Content-Type': 'application/json' });
            res.end(JSON.stringify({ ok: false, error: 'Malformed JSON' }));
          }
        });
        return;
      }
    }
    res.writeHead(404, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({ ok: false, error: 'Not found' }));
  });

  server.on('upgrade', (req, socket) => {
    const key = req.headers['sec-websocket-key'];
    const url = new URL(req.url || '/', 'http://localhost');
    const roomId = (url.searchParams.get('room') || '').replace(/[^A-Za-z0-9_.-]/g, '').slice(0, 64);
    const peerId = (url.searchParams.get('peer') || crypto.randomUUID()).slice(0, 64);
    if (!key || !roomId) {
      socket.write('HTTP/1.1 400 Bad Request\r\n\r\n');
      socket.destroy();
      return;
    }
    const accept = crypto.createHash('sha1').update(key + WS_GUID).digest('base64');
    socket.write(
      'HTTP/1.1 101 Switching Protocols\r\n' +
      'Upgrade: websocket\r\n' +
      'Connection: Upgrade\r\n' +
      `Sec-WebSocket-Accept: ${accept}\r\n\r\n`,
    );

    const entry = { socket, peerId };
    const set = getRoom(roomId);
    set.add(entry);

    // Replay buffered encrypted envelopes so late/offline peers catch up immediately.
    const existing = history.get(roomId);
    if (existing && existing.length > 0) {
      for (const raw of existing) {
        try { socket.write(encodeWsFrame(raw, 0x1)); } catch { break; }
      }
    }

    const parse = createWsFrameParser((opcode, payload) => {
      if (opcode === 0x8) {
        socket.end(encodeWsFrame(Buffer.alloc(0), 0x8));
        return;
      }
      if (opcode === 0x9) {
        socket.write(encodeWsFrame(payload, 0xA)); // pong
        return;
      }
      if (opcode !== 0x1) return;
      try {
        const text = payload.toString('utf8');
        const env = JSON.parse(text);
        if (!env || env.v !== 1 || typeof env.iv !== 'string' || typeof env.ct !== 'string') return;
        env.room = roomId;
        const serialized = JSON.stringify(env);
        // Only store persistent ops/comments/proposals (not ephemeral cursor/voice frames if flagged).
        if (!env.ephemeral) recordEnvelope(roomId, serialized);
        broadcast(roomId, serialized, socket);
      } catch {
        // Ignore malformed messages.
      }
    });

    socket.on('data', parse);
    const cleanup = () => {
      set.delete(entry);
      if (set.size === 0) rooms.delete(roomId);
    };
    socket.on('close', cleanup);
    socket.on('error', cleanup);
  });

  return server;
}

const isMain = process.argv[1] && import.meta.url.endsWith(process.argv[1].replace(/\\/g, '/'));
if (isMain) {
  const portIdx = process.argv.indexOf('--port');
  const hostIdx = process.argv.indexOf('--host');
  const port = portIdx >= 0 ? parseInt(process.argv[portIdx + 1], 10) : 47830;
  const host = hostIdx >= 0 ? process.argv[hostIdx + 1] : '0.0.0.0';
  const server = createRelayServer();
  server.listen(port, host, () => {
    console.log(`Notesis encrypted relay listening on http://${host}:${port}`);
  });
}
