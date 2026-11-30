import { test } from 'node:test';
import assert from 'node:assert/strict';
import { checkedSynthesis } from '../src/grounded-synthesis.mjs';
import { autoReadPolicy } from '../src/news-robots.mjs';
import { eventSearch } from '../src/event-search.mjs';

test('unbound, fabricated and mismatched metric values and subjects cannot survive evidence validation', () => {
  const packet = [{ id: 'abc.0', title: 'Alpha results', subject: 'Alpha', text: 'Alpha processed 42 batches.' }];
  const support = [{ ref: 0, quote: 'processed 42 batches' }];
  const result = checkedSynthesis({ beginner: [{ text: '处理了42批。', support }, { text: '处理了420批。', support },
    { text: '处理了42批。', support: [{ ref: 3, quote: '42 batches' }] },
    { text: '处理了42批。', support: [{ ref: 0, quote: '42 million batches' }] }],
    detailed: [], dimensions: [{ name: '处理批次', cells: [{ subject: 'Alpha', ...support[0] }, { subject: 'Beta', ...support[0] }] }]
  }, packet, ['Alpha', 'Beta']);
  assert.deepEqual(result.beginner, [{ text: '处理了42批。', support: [{ ref: 'abc.0', quote: 'processed 42 batches' }] }]);
  assert.deepEqual({ ...result.dimensions[0].values }, { Alpha: 'abc.0' });
});

test('automatic reader respects publisher robots, host limits, crawl delay and unavailable policy', async () => {
  let clock = 10_000, reads = 0;
  const policy = autoReadPolicy(null, () => clock, async () => { reads++; return 'User-agent: *\nDisallow: /private\nCrawl-delay: 5\n'; });
  const hosts = ['journal.example'];
  assert.equal(await policy('https://journal.example/private', hosts), false);
  assert.equal(await policy('https://other.example/1', hosts), false);
  assert.equal(await policy('https://journal.example/article', hosts), true);
  assert.equal(await policy('https://journal.example/next', hosts), false);
  clock += 5000;
  assert.equal(await policy('https://journal.example/next', hosts), true);
  assert.equal(reads, 1);
  const offline = autoReadPolicy(null, Date.now, async () => { throw Error(); });
  assert.equal(await offline('https://journal.example/article', hosts), false);
});

test('follow-ups carry the actual parent topic and reject expired parent IDs', async () => {
  const queries = [];
  const search = eventSearch({ sources: async () => new Map(), reader: {}, now: Date.now, engines: [
    { name: 'test', read: async q => { queries.push(q); return []; } }] });
  const run = async (q, parent) => Array.fromAsync(search(new URLSearchParams({ q, mode: 'explore', ...(parent ? { parent } : {}) })));
  const first = await run('学习电池原理');
  await run('比较成本', first[0].canvas.pageId);
  assert.deepEqual(queries, ['学习电池原理', '学习电池原理 · 比较成本']);
  await assert.rejects(run('成本', '01234567-1234-1234-1234-012345678901'), { status: 410 });
});
