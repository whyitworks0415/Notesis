/**
 * Notesis PC Web App server (zero external dependencies).
 * Serves the responsive PC Web App (Shared Notes, Shared Todo, Device Linking,
 * Encrypted Relay & C++ Hub sync, and future PC Terminal Bridge preview).
 */
import http from 'node:http';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const __dirname = path.dirname(fileURLToPath(import.meta.url));
const PUBLIC_DIR = path.join(__dirname, 'public');

export class SharedWorkspaceMemory {
  constructor(actorId = 'pc-web') {
    this.actorId = actorId;
    this.wall = 0;
    this.counter = 0;
    this.todos = new Map();
    this.notes = new Map();
    this.devices = new Map();
  }

  tick(nowMs = Date.now()) {
    if (nowMs > this.wall) {
      this.wall = nowMs;
      this.counter = 0;
    } else {
      this.counter += 1;
    }
    return { wall: this.wall, counter: this.counter, actor: this.actorId };
  }

  compareHlc(a, b) {
    if (a.wall !== b.wall) return a.wall - b.wall;
    if (a.counter !== b.counter) return a.counter - b.counter;
    return a.actor < b.actor ? -1 : a.actor > b.actor ? 1 : 0;
  }

  addTodo(text, assignee = 'PC Web') {
    const id = `todo-${Date.now().toString(16)}-${Math.random().toString(16).slice(2, 8)}`;
    const item = { id, text: text.trim(), done: false, assignee, dueDate: '', deleted: false, hlc: this.tick() };
    this.todos.set(id, item);
    return item;
  }

  toggleTodo(id) {
    const cur = this.todos.get(id);
    if (!cur) return null;
    const next = { ...cur, done: !cur.done, hlc: this.tick() };
    this.todos.set(id, next);
    return next;
  }

  deleteTodo(id) {
    const cur = this.todos.get(id);
    if (!cur) return null;
    const next = { ...cur, deleted: true, hlc: this.tick() };
    this.todos.set(id, next);
    return next;
  }

  upsertNote(id, title, body) {
    const nid = id || `note-${Date.now().toString(16)}-${Math.random().toString(16).slice(2, 8)}`;
    const item = { id: nid, title: (title || 'Untitled').trim(), body: body || '', tags: [], deleted: false, hlc: this.tick() };
    this.notes.set(nid, item);
    return item;
  }

  mergeState(state) {
    let applied = 0;
    for (const t of state.todos || []) {
      const cur = this.todos.get(t.id);
      if (!cur || this.compareHlc(t.hlc || { wall: 0, counter: 0, actor: '' }, cur.hlc) > 0) {
        this.todos.set(t.id, t);
        applied++;
      }
    }
    for (const n of state.notes || []) {
      const cur = this.notes.get(n.id);
      if (!cur || this.compareHlc(n.hlc || { wall: 0, counter: 0, actor: '' }, cur.hlc) > 0) {
        this.notes.set(n.id, n);
        applied++;
      }
    }
    return applied;
  }

  exportState() {
    return {
      todos: Array.from(this.todos.values()),
      notes: Array.from(this.notes.values()),
      devices: Array.from(this.devices.values()),
    };
  }
}

export function createWebAppServer({ port = 47880 } = {}) {
  const workspace = new SharedWorkspaceMemory('pc-web');
  const server = http.createServer((req, res) => {
    const url = new URL(req.url || '/', 'http://127.0.0.1');
    res.setHeader('Access-Control-Allow-Origin', '*');
    res.setHeader('Access-Control-Allow-Methods', 'GET, POST, OPTIONS');
    res.setHeader('Access-Control-Allow-Headers', 'Content-Type');
    if (req.method === 'OPTIONS') { res.writeHead(204); res.end(); return; }

    if (req.method === 'GET' && url.pathname === '/api/state') {
      res.writeHead(200, { 'Content-Type': 'application/json' });
      res.end(JSON.stringify(workspace.exportState()));
      return;
    }

    if (req.method === 'POST' && url.pathname.startsWith('/api/')) {
      const chunks = [];
      req.on('data', (c) => chunks.push(c));
      req.on('end', () => {
        try {
          const body = JSON.parse(Buffer.concat(chunks).toString('utf8') || '{}');
          if (url.pathname === '/api/sync') {
            workspace.mergeState(body);
          } else if (url.pathname === '/api/todo/add' && body.text) {
            workspace.addTodo(body.text, body.assignee || 'PC Web');
          } else if (url.pathname === '/api/todo/toggle' && body.id) {
            workspace.toggleTodo(body.id);
          } else if (url.pathname === '/api/todo/delete' && body.id) {
            workspace.deleteTodo(body.id);
          } else if (url.pathname === '/api/note/save' && body.title) {
            workspace.upsertNote(body.id, body.title, body.body);
          }
          res.writeHead(200, { 'Content-Type': 'application/json' });
          res.end(JSON.stringify(workspace.exportState()));
        } catch (err) {
          res.writeHead(400, { 'Content-Type': 'application/json' });
          res.end(JSON.stringify({ ok: false, error: err.message }));
        }
      });
      return;
    }

    const filePath = path.join(PUBLIC_DIR, url.pathname === '/' ? 'index.html' : url.pathname);
    if (filePath.startsWith(PUBLIC_DIR) && fs.existsSync(filePath) && fs.statSync(filePath).isFile()) {
      const ext = path.extname(filePath);
      const mime = ext === '.html' ? 'text/html; charset=utf-8' : ext === '.js' ? 'application/javascript' : 'text/plain';
      res.writeHead(200, { 'Content-Type': mime });
      fs.createReadStream(filePath).pipe(res);
      return;
    }
    res.writeHead(404);
    res.end('Not found');
  });

  return {
    server,
    workspace,
    listen: () => new Promise((resolve) => server.listen(port, '0.0.0.0', () => resolve(server.address().port))),
    close: () => new Promise((resolve) => server.close(resolve)),
  };
}

if (process.argv[1] && path.resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  const port = Number(process.env.PORT || 47880);
  const app = createWebAppServer({ port });
  app.listen().then((bound) => {
    console.log(`Notesis PC Web App running at http://127.0.0.1:${bound}`);
  });
}
