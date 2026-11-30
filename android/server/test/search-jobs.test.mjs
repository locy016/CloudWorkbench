import { test } from 'node:test';
import assert from 'node:assert/strict';
import { randomUUID } from 'node:crypto';
import { Store } from '../src/store.mjs';
import { SearchJobs } from '../src/search-jobs.mjs';
import { checkResult } from '../src/search-worker.mjs';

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
    progress('searching');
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
  assert.equal(calls.length, 2);
  assert.equal(calls[1].prior[0].question, first.question);
  assert.equal(jobs.cancel(follow.id).state, 'cancelled');
  await running;
  assert.equal(jobs.start(follow).state, 'cancelled');
  assert.equal(jobs.cancel(first.id).state, 'done');
});

