import { runSearch } from './search-worker.mjs';

const failure = (status, message) => Object.assign(new Error(message), { status });
const uuid = /^[a-f\d]{8}(?:-[a-f\d]{4}){3}-[a-f\d]{12}$/i;

export class SearchJobs {
  active = new Map();
  constructor(store, run = runSearch, lookupTopic = () => null) {
    this.store = store;
    this.run = run;
    this.lookupTopic = lookupTopic;
    store.db.exec(`CREATE TABLE IF NOT EXISTS search_jobs(id TEXT PRIMARY KEY, question TEXT NOT NULL,
      parent TEXT, state TEXT NOT NULL, result TEXT, error TEXT);
      UPDATE search_jobs SET state='failed',error='网关重启，本次检索已中断'
      WHERE state IN ('starting','searching','checking')`);
  }
  get(id) {
    const row = this.store.prepare('SELECT * FROM search_jobs WHERE id=?').get(id);
    if (!row) throw failure(404, '搜索任务不存在');
    return { ...row, progress: this.active.get(id)?.live, result: row.result && JSON.parse(row.result) };
  }
  async updates(id, revision, signal) {
    const job = this.active.get(id);
    if (job && !signal.aborted && job.live.revision === revision) {
      await new Promise(resolve => {
        const finish = () => {
          clearTimeout(timer);
          job.waiters.delete(finish);
          signal.removeEventListener('abort', finish);
          resolve();
        };
        const timer = setTimeout(finish, 4000);
        job.waiters.add(finish);
        signal.addEventListener('abort', finish, { once: true });
      });
    }
    return this.get(id);
  }
  start(input) {
    let { id, question, parent = null } = input ?? {};
    if (typeof id !== 'string' || !uuid.test(id) || typeof question !== 'string' || !question.trim() ||
        question.length > 1500 || (parent !== null && (typeof parent !== 'string' || !uuid.test(parent))))
      throw failure(400, '请输入有效的搜索问题');
    question = question.trim();
    const existing = this.store.prepare('SELECT question,parent FROM search_jobs WHERE id=?').get(id);
    if (existing) {
      if (existing.question !== question || existing.parent !== parent) throw failure(409, '任务编号已用于其他问题');
      return this.get(id);
    }
    if (this.active.size >= 2) throw failure(429, '已有两项搜索正在执行，请稍后重试');
    const prior = [];
    for (let cursor = parent; cursor && prior.length < 3;) {
      const job = this.get(cursor);
      if (job.state !== 'done') throw failure(409, '原搜索尚未完成');
      prior.unshift({ question: job.question, title: job.result.title, columns: job.result.columns,
        rows: job.result.rows, sources: job.result.sources.filter(s => s.status === 'matched') });
      cursor = job.parent;
    }
    this.store.prepare("INSERT INTO search_jobs(id,question,parent,state) VALUES(?,?,?,'starting')").run(id, question, parent);
    const controller = new AbortController();
    const signal = AbortSignal.any([controller.signal, AbortSignal.timeout(240000)]);
    let phase = 'starting';
    const hotTopic = !parent && this.lookupTopic(question) || null;
    const live = { revision: 0, queries: [], findings: [], excerpts: [], hotTopic, total: 0, completed: 0 };
    const waiters = new Set();
    const notify = () => { live.revision++; for (const wake of waiters) wake(); };
    const progress = (state, detail = {}) => {
      if (signal.aborted) return;
      let changed = state != null && phase !== state;
      if (changed) {
        this.store.prepare('UPDATE search_jobs SET state=? WHERE id=?').run(state, id);
        phase = state;
      }
      for (const query of detail.queries || []) {
        if (!live.queries.includes(query)) { live.queries.push(query); changed = true; }
      }
      if (live.queries.length > 8) live.queries = live.queries.slice(-8);
      if (detail.finding && live.findings.length < 6 && !live.findings.some(f => f.url === detail.finding.url && f.quote === detail.finding.quote)) {
        live.findings.push(detail.finding);
        changed = true;
      }
      if (detail.total !== undefined) live.total = detail.total;
      if (detail.completed !== undefined) live.completed = detail.completed;
      if (detail.excerpt) live.excerpts.push(detail.excerpt);
      if (changed || detail.completed !== undefined) notify();
    };
    const promise = Promise.resolve().then(() => this.run({ question, prior, ...(hotTopic ? { hotTopic } : {}) }, signal, progress))
      .then(result => {
        signal.throwIfAborted();
        this.store.prepare("UPDATE search_jobs SET state='done',result=? WHERE id=?").run(JSON.stringify(result), id);
      }).catch(() => {
        if (!controller.signal.aborted) this.store.prepare("UPDATE search_jobs SET state='failed',error=? WHERE id=?")
          .run(signal.aborted ? '检索超时，请重试' : '未能生成有效的联网搜索结果，请重试', id);
      }).finally(() => { this.active.delete(id); notify(); });
    this.active.set(id, { controller, promise, live, waiters });
    return this.get(id);
  }
  cancel(id) {
    const job = this.active.get(id);
    if (job) {
      this.store.prepare("UPDATE search_jobs SET state='cancelled' WHERE id=? AND state IN ('starting','checking','searching')").run(id);
      job.controller.abort();
      for (const wake of job.waiters) wake();
    }
    return this.get(id);
  }
  async close() {
    const promises = [];
    for (const [id, job] of this.active) {
      this.cancel(id);
      promises.push(job.promise);
    }
    await Promise.all(promises);
  }
}
