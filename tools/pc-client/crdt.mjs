/**
 * Hybrid Logical Clock (HLC) + Operation-based LWW/Tombstone CRDT document model,
 * matching Android NoteCrdt.kt so PC keyboard edits (text, tables, code blocks)
 * and tablet handwriting strokes merge deterministically with zero conflicts.
 */
export function compareHlc(a, b) {
  if (a.wall !== b.wall) return a.wall - b.wall;
  if (a.counter !== b.counter) return a.counter - b.counter;
  return a.actor < b.actor ? -1 : a.actor > b.actor ? 1 : 0;
}

export class HlcClock {
  constructor(actorId) {
    this.actor = actorId;
    this.wall = 0;
    this.counter = 0;
  }

  tick(nowMs = Date.now()) {
    if (nowMs > this.wall) {
      this.wall = nowMs;
      this.counter = 0;
    } else {
      this.counter += 1;
    }
    return { wall: this.wall, counter: this.counter, actor: this.actor };
  }

  receive(remote, nowMs = Date.now()) {
    const maxWall = Math.max(nowMs, this.wall, remote.wall);
    if (maxWall === this.wall && maxWall === remote.wall) {
      this.counter = Math.max(this.counter, remote.counter) + 1;
    } else if (maxWall === this.wall) {
      this.counter += 1;
    } else if (maxWall === remote.wall) {
      this.wall = remote.wall;
      this.counter = remote.counter + 1;
    } else {
      this.wall = maxWall;
      this.counter = 0;
    }
    return { wall: this.wall, counter: this.counter, actor: this.actor };
  }
}

export class CrdtNoteDocument {
  constructor(noteId, actorId) {
    this.noteId = noteId;
    this.clock = new HlcClock(actorId);
    /** @type {Map<string, any>} objectId -> state */
    this.objects = new Map();
    /** @type {Map<string, any>} opId -> op */
    this.seenOps = new Map();
    /** @type {any[]} */
    this.opLog = [];
    /** @type {any[]} */
    this.offlineQueue = [];
  }

  _opId(hlc) {
    return `${hlc.wall}:${hlc.counter}:${hlc.actor}`;
  }

  createOp(kind, objectId, pageId, payload, objType = null) {
    const hlc = this.clock.tick();
    const op = {
      id: this._opId(hlc),
      hlc,
      kind, // 'add' | 'update' | 'move' | 'delete' | 'table_cell'
      objectId,
      pageId,
      objType,
      payload,
    };
    this.applyOp(op);
    this.offlineQueue.push(op);
    return op;
  }

  applyOp(op) {
    if (!op || !op.id || this.seenOps.has(op.id)) return false;
    this.seenOps.set(op.id, op);
    this.clock.receive(op.hlc);
    this.opLog.push(op);

    let obj = this.objects.get(op.objectId);
    if (!obj) {
      obj = {
        id: op.objectId,
        pageId: op.pageId || 'page-1',
        type: op.objType || 'text',
        deleted: false,
        deletedAt: null,
        createdAt: op.hlc,
        fields: {},
        fieldClocks: {},
        transform: { x: 80, y: 80, width: 360, height: 180, rotation: 0 },
        transformClock: null,
        cells: {},
        cellClocks: {},
      };
      this.objects.set(op.objectId, obj);
    }

    if (op.kind === 'add') {
      if (op.objType) obj.type = op.objType;
      if (op.pageId) obj.pageId = op.pageId;
      if (op.payload) {
        for (const [k, v] of Object.entries(op.payload)) {
          if (k === 'x' || k === 'y' || k === 'width' || k === 'height' || k === 'rotation') {
            if (!obj.transformClock || compareHlc(op.hlc, obj.transformClock) > 0) {
              obj.transform[k] = v;
            }
          } else if (k === 'cells' && v && typeof v === 'object') {
            for (const [ck, cv] of Object.entries(v)) {
              const prev = obj.cellClocks[ck];
              if (!prev || compareHlc(op.hlc, prev) > 0) {
                obj.cells[ck] = cv;
                obj.cellClocks[ck] = op.hlc;
              }
            }
          } else {
            const prev = obj.fieldClocks[k];
            if (!prev || compareHlc(op.hlc, prev) > 0) {
              obj.fields[k] = v;
              obj.fieldClocks[k] = op.hlc;
            }
          }
        }
        if ('x' in op.payload || 'y' in op.payload || 'width' in op.payload) {
          if (!obj.transformClock || compareHlc(op.hlc, obj.transformClock) > 0) {
            obj.transformClock = op.hlc;
          }
        }
      }
      if (obj.deletedAt && compareHlc(op.hlc, obj.deletedAt) > 0) {
        obj.deleted = false;
      }
    } else if (op.kind === 'update') {
      for (const [k, v] of Object.entries(op.payload || {})) {
        const prev = obj.fieldClocks[k];
        if (!prev || compareHlc(op.hlc, prev) > 0) {
          obj.fields[k] = v;
          obj.fieldClocks[k] = op.hlc;
        }
      }
    } else if (op.kind === 'move') {
      if (!obj.transformClock || compareHlc(op.hlc, obj.transformClock) > 0) {
        obj.transform = { ...obj.transform, ...(op.payload || {}) };
        obj.transformClock = op.hlc;
        if (op.pageId) obj.pageId = op.pageId;
      }
    } else if (op.kind === 'table_cell') {
      const ck = `${op.payload.row},${op.payload.col}`;
      const prev = obj.cellClocks[ck];
      if (!prev || compareHlc(op.hlc, prev) > 0) {
        obj.cells[ck] = op.payload.value;
        obj.cellClocks[ck] = op.hlc;
      }
    } else if (op.kind === 'delete') {
      if (!obj.deletedAt || compareHlc(op.hlc, obj.deletedAt) > 0) {
        obj.deleted = true;
        obj.deletedAt = op.hlc;
      }
    }
    return true;
  }

  mergeOps(ops) {
    let applied = 0;
    for (const op of ops) {
      if (this.applyOp(op)) applied++;
    }
    return applied;
  }

  drainOfflineQueue() {
    const out = this.offlineQueue.slice();
    this.offlineQueue.length = 0;
    return out;
  }

  liveObjects() {
    return Array.from(this.objects.values()).filter((o) => !o.deleted);
  }
}
