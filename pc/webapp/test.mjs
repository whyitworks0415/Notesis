import assert from 'node:assert/strict';
import { createWebAppServer } from './server.mjs';

async function main() {
  const app = createWebAppServer({ port: 0 });
  const port = await app.listen();
  const base = `http://127.0.0.1:${port}`;
  try {
    let res = await fetch(`${base}/api/todo/add`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ text: 'Sync with Tablet', assignee: 'PC Web' }),
    });
    let state = await res.json();
    assert.equal(state.todos.length, 1);
    const todoId = state.todos[0].id;

    res = await fetch(`${base}/api/todo/toggle`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ id: todoId }),
    });
    state = await res.json();
    assert.equal(state.todos[0].done, true);

    res = await fetch(`${base}/api/note/save`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ title: 'Shared Roadmap', body: 'PC + Tablet + Phone' }),
    });
    state = await res.json();
    assert.equal(state.notes.length, 1);
    assert.equal(state.notes[0].title, 'Shared Roadmap');

    const html = await (await fetch(`${base}/`)).text();
    assert.ok(html.includes('Notesis PC Web App'));

    console.log('ALL PC WEB APP TESTS PASSED');
  } finally {
    await app.close();
  }
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
