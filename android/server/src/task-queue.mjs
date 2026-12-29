const limit = 50;
const fail = (status, message) => Object.assign(new Error(message), { status });
const priority = value => {
  if (![0, 1, 2].includes(value)) throw fail(400, '请选择低、普通或高优先级');
  return value;
};

// Waiting tasks are separate from conversation messages. Claiming a task and
// switching its receipt to starting happen together in Store.beginRequest.
export class TaskQueue {
  constructor(store) { this.store = store; }
  get reason() { return this.store.prepare('SELECT reason FROM queue_control WHERE id=1').get().reason; }
  has(threadId) {
    return !!(threadId ? this.store.prepare('SELECT 1 FROM task_queue WHERE threadId=? LIMIT 1').get(threadId)
      : this.store.prepare('SELECT 1 FROM task_queue LIMIT 1').get());
  }
  snapshot() {
    const items = this.store.prepare(`SELECT q.requestId,q.threadId,q.priority,q.created,t.title,t.projectId,
      substr(json_extract(q.payload,'$.text'),1,140) AS preview,
      coalesce(json_array_length(q.payload,'$.attachmentIds'),0) AS images
      FROM task_queue q JOIN threads t ON t.id=q.threadId ORDER BY q.priority DESC,q.seq`).all();
    return { limit, items, reason: this.reason, paused: !!this.reason };
  }
  head() {
    return this.store.prepare('SELECT * FROM task_queue ORDER BY priority DESC,seq LIMIT 1').get();
  }
  transaction(fn) {
    this.store.db.exec('BEGIN IMMEDIATE');
    try { fn(); this.store.db.exec('COMMIT'); }
    catch (error) { this.store.db.exec('ROLLBACK'); throw error; }
  }
  enqueue(id, body, hash, workspace) {
    const { requestId, text, attachmentIds, browserContext } = body;
    const level = priority(body.priority === undefined ? 1 : body.priority);
    if (this.store.prepare('SELECT count(*) AS n FROM task_queue').get().n >= limit)
      throw fail(409, '队列已满，请等待任务完成或移除待执行项');
    const payload = JSON.stringify({ requestId, text, attachmentIds, browserContext });
    this.transaction(() => {
      const added = this.store.prepare(`INSERT INTO requests(id,threadId,state) VALUES(?,?,'queued')
        ON CONFLICT(id) DO UPDATE SET state='queued',turnId=NULL WHERE state='failed' AND threadId=excluded.threadId`).run(requestId, id);
      if (!added.changes) throw fail(409, '该任务已经提交');
      this.store.prepare('INSERT OR IGNORE INTO request_inputs VALUES(?,?,?)').run(requestId, id, hash);
      this.store.prepare('INSERT INTO task_queue(requestId,threadId,priority,created,payload,workspace) VALUES(?,?,?,?,?,?)')
        .run(requestId, id, level, Date.now(), payload, workspace);
    });
    this.store.onChange?.(id, true);
  }
  pause(reason) {
    this.store.prepare('UPDATE queue_control SET reason=? WHERE id=1').run(reason);
    this.store.onChange?.(null, true);
  }
  hold(reason) { if (this.has() && !this.reason) this.pause(reason); }
  edit(body) {
    const { action, requestId } = body || {};
    if (action === 'pause' || action === 'continue') {
      this.pause(action === 'pause' ? '已手动暂停' : null);
      return;
    }
    if (!['priority', 'remove'].includes(action) || typeof requestId !== 'string') throw fail(400, '队列操作无效');
    const row = this.store.prepare('SELECT threadId FROM task_queue WHERE requestId=?').get(requestId);
    if (!row) throw fail(409, '该任务已离开队列，请刷新后查看');
    if (action === 'priority') {
      this.store.prepare('UPDATE task_queue SET priority=? WHERE requestId=?').run(priority(body.priority), requestId);
    } else {
      this.transaction(() => {
        this.store.prepare('DELETE FROM task_queue WHERE requestId=?').run(requestId);
        this.store.prepare("UPDATE requests SET state='cancelled' WHERE id=?").run(requestId);
        if (!this.has() && this.reason !== '已手动暂停') this.store.prepare('UPDATE queue_control SET reason=NULL').run();
      });
    }
    this.store.onChange?.(row.threadId, true);
  }
}
