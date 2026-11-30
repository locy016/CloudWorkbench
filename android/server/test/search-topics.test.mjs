import { test } from 'node:test';
import assert from 'node:assert/strict';
import { Store } from '../src/store.mjs';
import { TopicDesk, verifiedTopics, curate } from '../src/search-topics.mjs';

const now = Date.UTC(2026, 10, 29, 17);
const topic = { headline: '新进展', category: '科技', keyword: '卫星', question: '这个变化带来什么影响？', hint: '有哪些新数据？',
  date: '2026-11-30', title: '报道', url: 'https://example.org/news', quote: 'original words from the news report' };
const edition = Array.from({ length: 8 }, (_, i) => ({ ...topic, headline: '新闻' + i, url: topic.url + i }));
test('topic selection checks date, URL, original text and duplicate sources', async () => {
  const topics = await verifiedTopics([topic, topic, { ...topic, date: '2026-11-27' }, { ...topic, date: '2026-12-01' },
    { ...topic, headline: '另一题', url: 'https://example.org/other', quote: 'a fabricated passage' }],
    now, new AbortController().signal, async () => topic.quote);
  assert.deepEqual(topics, [{ ...topic, status: 'matched', passage: { before: '', hit: topic.quote, after: '' } }]);
});
test('concurrent readers share a refresh and retain the last verified edition during an outage', async t => {
  const store = new Store(':memory:'); let time = now, calls = 0;
  const desk = new TopicDesk(store, async () => {
    if (++calls > 1) throw Error('offline');
    return edition;
  }, () => time);
  t.after(async () => { await desk.close(); store.close(); });
  assert.equal(desk.snapshot().state, 'refreshing');
  assert.deepEqual(desk.snapshot().topics, []);
  await desk.pending;
  assert.equal(calls, 1);
  assert.deepEqual(desk.snapshot().topics, edition);
  time += 31 * 60000;
  assert.equal(desk.snapshot().state, 'refreshing');
  await desk.pending;
  assert.equal(desk.snapshot().state, 'unavailable');
  assert.deepEqual(desk.snapshot().topics, edition);
  assert.equal(calls, 2);
  time += 86400000;
  assert.deepEqual(desk.snapshot().topics, []);
});

test('refreshes cached editions from before keywords while retaining their headlines', async t => {
  const store = new Store(':memory:');
  const desk = new TopicDesk(store, async () => edition, () => now);
  t.after(async () => { await desk.close(); store.close(); });
  const { keyword, ...legacy } = topic;
  store.prepare('INSERT INTO search_topics VALUES(1,?,?)').run(now, JSON.stringify([legacy]));
  const pending = desk.snapshot();
  assert.equal(pending.state, 'refreshing');
  assert.equal(pending.topics[0].headline, legacy.headline);
  await desk.pending;
  assert.equal(desk.snapshot().topics[0].keyword, keyword);
});

test('supplemental searches keep the verified set unique and cap the edition at nine', async () => {
  const extra = edition.map((t, i) => ({ ...t, headline: '补充' + i, url: t.url + 'b' }));
  let calls = 0;
  const results = await curate(now, new AbortController().signal, [], async input => {
    if (++calls === 1) return edition.slice(0, 4);
    assert.ok(input.excluded.some(t => t.headline === edition[0].headline));
    return [edition[0], ...extra];
  }, async () => topic.quote);
  assert.equal(results.length, 9);
  assert.equal(new Set(results.map(t => t.url)).size, 9);
  assert.equal(calls, 2);
});
test('a short refresh cannot replace a complete edition', async t => {
  const store = new Store(':memory:');
  const desk = new TopicDesk(store, async () => edition.slice(0, 6), () => now);
  t.after(async () => { await desk.close(); store.close(); });
  store.prepare('INSERT INTO search_topics VALUES(1,?,?)').run(now - 3600000, JSON.stringify(edition));
  desk.snapshot();
  await desk.pending;
  assert.deepEqual(desk.snapshot().topics, edition);
});
