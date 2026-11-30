import { test } from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { Store } from '../src/store.mjs';
import { SearchJobs } from '../src/search-jobs.mjs';
import { checkResult, runSearch } from '../src/search-worker.mjs';

const sample = { title: '测试', kind: 'answer', columns: [], rows: [{ label: '依据', cells: [{ text: '一项结论', refs: ['a'] }] }],
  sources: [{ id: 'a', title: '原文', url: 'https://example.org/test', quote: 'exact words in the original' }] };

test('quotation status distinguishes exact passages, missing passages and unreadable pages', async () => {
  const check = load => checkResult(sample, new AbortController().signal, load);
  assert.equal((await check(async () => sample.sources[0].quote)).sources[0].status, 'matched');
  assert.equal((await check(async () => 'a different passage')).sources[0].status, 'unmatched');
  assert.equal((await check(async () => { throw Error(); })).sources[0].status, 'unavailable');
  const { sources } = await check(async () => 'Before. ' + sample.sources[0].quote + ' After.');
  assert.deepEqual(sources[0].passage, { before: 'Before. ', hit: sample.sources[0].quote, after: ' After.' });
  const blocked = (await check(async () => { throw Object.assign(Error(), { readReason: '来源网站返回 HTTP 403。' }); })).sources[0];
  assert.equal(blocked.reason, '来源网站返回 HTTP 403。');
  assert.equal(blocked.passage, undefined);
  const bad = structuredClone(sample);
  bad.rows[0].cells[0].refs = ['missing'];
  await assert.rejects(checkResult(bad, new AbortController().signal), /无效的引用/);
});

test('reconnect, repeated submit and cancel preserve identity and follow-up context', async t => {
  const store = new Store(':memory:');
  const calls = [];
  const jobs = new SearchJobs(store, async (input, signal, progress) => {
    calls.push(input);
    progress('searching', { queries: ['SQLite 官方文档'] });
    if (input.prior.length) await new Promise(resolve => signal.addEventListener('abort', resolve, { once: true }));
    return sample;
  });
  t.after(async () => { await jobs.close(); store.close(); });
  const first = { id: randomUUID(), question: '原问题' };
  assert.equal(jobs.start(first).state, 'starting');
  assert.equal(jobs.start(first).id, first.id);
  await jobs.active.get(first.id).promise;
  assert.equal(jobs.get(first.id).state, 'done');
  assert.throws(() => jobs.start({ ...first, question: '不同问题' }), /其他问题/);
  const follow = { id: randomUUID(), question: '追问', parent: first.id };
  jobs.start(follow);
  await Promise.resolve();
  const running = jobs.active.get(follow.id).promise;
  assert.deepEqual(jobs.get(follow.id).progress.queries, ['SQLite 官方文档']);
  assert.equal(calls.length, 2);
  assert.equal(calls[1].prior[0].question, first.question);
  assert.equal(jobs.cancel(follow.id).state, 'cancelled');
  await running;
  assert.equal(jobs.start(follow).state, 'cancelled');
  assert.equal(jobs.cancel(first.id).state, 'done');
});


test('verified excerpts arrive while another reference is pending and report order is stable', async () => {
  const result = structuredClone(sample);
  result.sources = Array.from({ length: 4 }, (_, i) => ({ ...sample.sources[0],
    id: String(i), url: 'https://example.org/' + i }));
  result.rows[0].cells[0].refs = ['0'];
  const slow = Promise.withResolvers();
  const lastStarted = Promise.withResolvers();
  const updates = [];
  const done = checkResult(result, new AbortController().signal, async url => {
    if (url.pathname === '/0') await slow.promise;
    if (url.pathname === '/3') lastStarted.resolve();
    return sample.sources[0].quote;
  }, (state, detail) => updates.push({ state, ...detail }));
  await lastStarted.promise;
  try {
    assert.equal(updates[0].total, 4);
    assert.equal(updates[1].excerpt.quote, sample.sources[0].quote);
    assert.equal(updates[1].completed, 1);
  } finally { slow.resolve(); }
  assert.deepEqual((await done).sources.map(s => s.id), ['0', '1', '2', '3']);
  assert.equal(updates.at(-1).completed, 4);
});

test('a matched section is readable before generation finishes and shares its fetched page with the final report', async () => {
  const firstSection = Promise.withResolvers();
  const resume = Promise.withResolvers();
  let reads = 0;
  const generate = async (input, signal, progress, prompt, schema, publish) => {
    publish({ ...sample.sources[0], id: 'f1', heading: '发现', text: '第一段' });
    await resume.promise;
    return { ...sample, sources: [], rows: [{ label: '依据', cells: [{ text: '', refs: ['f1'] }] }] };
  };
  const final = runSearch({}, new AbortController().signal, (_, detail) => {
    if (detail?.finding) firstSection.resolve(detail.finding);
  }, generate, async () => { reads++; return sample.sources[0].quote; });
  try { assert.equal((await firstSection.promise).text, '第一段'); }
  finally { resume.resolve(); }
  const report = await final;
  assert.equal(report.sources[0].status, 'matched');
  assert.equal(report.rows[0].cells[0].text, '第一段');
  assert.equal(reads, 1);
});

test('unmatched preliminary text is not published', async () => {
  const updates = [];
  await runSearch({}, new AbortController().signal, (_, detail) => updates.push(detail), async (i, s, p, t, schema, send) => {
    send({ ...sample.sources[0], id: 'f1', heading: '无依据', text: '猜测', quote: 'not a matching quote' });
    await new Promise(resolve => setImmediate(resolve));
    return sample;
  }, async () => sample.sources[0].quote);
  assert.ok(!updates.some(d => d?.finding?.text === '猜测'));
});

test('a waiting reader wakes on a new section, cancellation, or client disconnect', async t => {
  const store = new Store(':memory:');
  let progress;
  const jobs = new SearchJobs(store, async (_, signal, update) => {
    progress = update;
    await new Promise(resolve => signal.addEventListener('abort', resolve, { once: true }));
  });
  t.after(async () => { await jobs.close(); store.close(); });
  const job = jobs.start({id: randomUUID(), question: '搜索'});
  await Promise.resolve();
  const client = new AbortController();
  const waiting = jobs.updates(job.id, job.progress.revision, client.signal);
  progress('searching', { queries: ['new query'] });
  const next = await waiting;
  assert.ok(next.progress.revision > 0);
  const leave = jobs.updates(job.id, next.progress.revision, client.signal);
  client.abort();
  await leave;
  assert.equal(jobs.active.get(job.id).waiters.size, 0);
  const cancelled = jobs.updates(job.id, next.progress.revision, new AbortController().signal);
  jobs.cancel(job.id);
  assert.equal((await cancelled).state, 'cancelled');
});

test('rechecks a follow-up when no live lookup ran and expands duplicated explicit finding references', async () => {
  let attempts = 0;
  const source = { ...sample.sources[0], id: 'f1' };
  const produce = async (input, signal, progress, prompt, schema, publish) => {
    if (++attempts === 1) throw Object.assign(new Error(), { code: 'SEARCH_REQUIRED' });
    publish({ ...source, heading: '依据', text: '本轮检索结论' });
    return { ...sample, sources: [source], rows: [{ label: '', cells: [{ text: '', refs: ['f1'] }] }] };
  };
  const result = await runSearch({}, new AbortController().signal, () => {}, produce, async () => source.quote);
  assert.equal(attempts, 2);
  assert.equal(result.rows[0].label, '依据');
  assert.equal(result.rows[0].cells[0].text, '本轮检索结论');
  assert.equal(result.sources.length, 1);
  assert.equal(result.sources[0].status, 'matched');
});
