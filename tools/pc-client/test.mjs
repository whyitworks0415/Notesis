import assert from 'node:assert/strict';
import net from 'node:net';
import crypto from 'node:crypto';
import { createRelayServer, encodeWsFrame, createWsFrameParser } from '../collab-relay/server.mjs';
import { deriveRoomKey, encryptEnvelope, decryptEnvelope } from './crypto.mjs';
import { CrdtNoteDocument } from './crdt.mjs';

function connectWs(port, room, peer) {
  return new Promise((resolve, reject) => {
    const socket = net.connect(port, '127.0.0.1');
    const key = crypto.randomBytes(16).toString('base64');
    let upgraded = false;
    const messages = [];
    let waiter = null;
    const parser = createWsFrameParser((opcode, payload) => {
      if (opcode === 0x1) {
        const msg = payload.toString('utf8');
        if (waiter) { const w = waiter; waiter = null; w(msg); }
        else messages.push(msg);
      }
    });
    socket.on('connect', () => {
      socket.write(
        `GET /?room=${room}&peer=${peer} HTTP/1.1\r\n` +
        `Host: 127.0.0.1:${port}\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n` +
        `Sec-WebSocket-Key: ${key}\r\nSec-WebSocket-Version: 13\r\n\r\n`,
      );
    });
    socket.on('data', (chunk) => {
      if (!upgraded) {
        const idx = chunk.indexOf('\r\n\r\n');
        if (idx >= 0) {
          upgraded = true;
          const rest = chunk.subarray(idx + 4);
          if (rest.length > 0) parser(rest);
          resolve({
            socket,
            sendJson(obj) {
              const data = Buffer.from(JSON.stringify(obj), 'utf8');
              const mask = crypto.randomBytes(4);
              const masked = Buffer.allocUnsafe(data.length);
              for (let i = 0; i < data.length; i++) masked[i] = data[i] ^ mask[i & 3];
              const hdr = data.length < 126
                ? Buffer.from([0x81, 0x80 | data.length])
                : Buffer.from([0x81, 0x80 | 126, (data.length >> 8) & 255, data.length & 255]);
              socket.write(Buffer.concat([hdr, mask, masked]));
            },
            nextMessage() {
              if (messages.length > 0) return Promise.resolve(messages.shift());
              return new Promise((res) => { waiter = res; });
            },
            close() { socket.destroy(); },
          });
        }
      } else {
        parser(chunk);
      }
    });
    socket.on('error', reject);
  });
}

async function run() {
  // 1. AES-256-GCM encryption + tamper rejection
  const key = deriveRoomKey('note-1', 'secret-pair');
  const env = encryptEnvelope('note-1', 'tablet-a', 1, key, { type: 'op', payload: { hello: '한글' } });
  assert.equal(decryptEnvelope(env, key).payload.hello, '한글');
  const wrongKey = deriveRoomKey('note-1', 'wrong');
  assert.throws(() => decryptEnvelope(env, wrongKey));

  // 2. Offline concurrent CRDT merge (tablet handwriting + PC table cells)
  const tablet = new CrdtNoteDocument('note-1', 'tablet-1');
  const pc = new CrdtNoteDocument('note-1', 'pc-1');
  const strokeOp = tablet.createOp('add', 'stroke-1', 'p1', { points: [[10, 20], [50, 80]], color: '#000' }, 'stroke');
  const tableOp = pc.createOp('add', 'tbl-1', 'p1', { rows: 2, cols: 2, cells: { '0,0': 'Task' } }, 'table');
  const cellA = tablet.createOp('table_cell', 'tbl-1', 'p1', { row: 1, col: 0, value: 'Draw' }, 'table');
  const cellB = pc.createOp('table_cell', 'tbl-1', 'p1', { row: 1, col: 1, value: 'Code' }, 'table');

  tablet.mergeOps([tableOp, cellB]);
  pc.mergeOps([strokeOp, cellA]);
  assert.equal(tablet.liveObjects().length, 2);
  assert.equal(pc.liveObjects().length, 2);
  assert.equal(tablet.objects.get('tbl-1').cells['1,0'], 'Draw');
  assert.equal(tablet.objects.get('tbl-1').cells['1,1'], 'Code');
  assert.equal(pc.objects.get('tbl-1').cells['1,0'], 'Draw');
  assert.equal(pc.objects.get('tbl-1').cells['1,1'], 'Code');

  // 3. End-to-end encrypted relay forwarding
  const relay = createRelayServer();
  await new Promise((res) => relay.listen(0, '127.0.0.1', res));
  const port = relay.address().port;
  const c1 = await connectWs(port, 'room-e2e', 'tablet-1');
  const c2 = await connectWs(port, 'room-e2e', 'pc-1');
  const roomKey = deriveRoomKey('room-e2e', 'pair-code-42');
  const wire = encryptEnvelope('room-e2e', 'tablet-1', 1, roomKey, { type: 'op', payload: strokeOp });
  c1.sendJson(wire);
  const receivedRaw = await c2.nextMessage();
  const decoded = decryptEnvelope(JSON.parse(receivedRaw), roomKey);
  assert.equal(decoded.payload.objectId, 'stroke-1');
  c1.close();
  c2.close();
  relay.close();
  console.log('ALL PC CLIENT & ENCRYPTED RELAY TESTS PASSED');
}

run().catch((err) => { console.error(err); process.exit(1); });
