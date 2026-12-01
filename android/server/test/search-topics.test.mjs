import { test } from 'node:test';
import assert from 'node:assert/strict';
import { Store } from '../src/store.mjs';
import { feedTopics, TopicDesk } from '../src/search-topics.mjs';

const now = Date.UTC(2026, 11, 1, 6);
const article = {
  sourceId: 'science', title: 'Spacecraft sends new data', summary: 'The agency published the first measurements.',
  link: 'https://example.org/space#article', time: '2026-11-30T18:00:00.000Z', timeKind: 'published'
};
const aggregate = {
  sources: [{ id: 'science', category: 'science' }], articles: [article],
  unavailable: [], cached: [], requestedSourceCount: 1
};

test('hot topics use published feed entries and their own summaries without loading article pages', async () => {
  const newsSources = { async news(parameters, options) {
    assert.equal(parameters.size, 0);
    assert.deepEqual(options, { includeReaderIds: false });
    return { ...aggregate, requestedSourceCount: 2, cached: [{ id: 'cached' }], articles: [article,
      { ...article, sourceId: 'cached' }, { ...article, timeKind: 'updated' },
      { ...article, time: '2026-12-02T01:00:00Z' }, { ...article, time: '2026-11-26T16:00:00Z' },
      { ...article, link: 'http://example.org/not-https' } ] };
  } };
  const [topic, ...others] = await feedTopics(newsSources, now);
  assert.deepEqual(others, []);
  assert.equal(topic.category, '科技');
  assert.equal(topic.status, 'feed');
  assert.equal(topic.url, 'https://example.org/space');
  assert.equal(topic.quote, article.summary);
  assert.equal(topic.date, '2026-12-01');
  assert.equal(topic.publishedAt, article.time);
});

test('complete source outages and a healthy feed with no recent publication are distinguishable', async () => {
  await assert.rejects(feedTopics({ news: async () => ({ ...aggregate, cached: [{ id: 'science' }] }) }, now), /没有可用/);
  assert.deepEqual(await feedTopics({ news: async () => ({ ...aggregate, articles: [] }) }, now), []);
});

test('a shared refresh publishes even one new topic and deduplicates titles and tracked links', async t => {
  const store = new Store(':memory:');
  const [topic] = await feedTopics({ news: async () => aggregate }, now);
  const old = { ...topic, url: 'https://example.org/old', date: '2026-11-30', title: 'Yesterday’s report',
    publishedAt: '2026-11-30T04:00:00.000Z', status: 'matched' };
  let calls = 0;
  const desk = new TopicDesk(store, async () => {
    calls++;
    return [topic, { ...topic, title: 'Another headline', url: topic.url + '?utm_source=feed' },
      { ...topic, title: topic.title.toUpperCase() + '!', url: 'https://example.net/duplicate' }];
  }, () => now);
  t.after(async () => { await desk.close(); store.close(); });
  store.prepare('INSERT INTO search_topics VALUES(1,?,?)').run(now - 10 * 60000, JSON.stringify([old]));

  assert.equal(desk.snapshot().state, 'refreshing');
  assert.deepEqual(desk.snapshot().topics, [old]);
  await desk.pending;
  assert.equal(calls, 1);
  const snapshot = desk.snapshot();
  assert.deepEqual(snapshot.topics, [topic, old]);
  assert.equal(snapshot.generatedAt, now);
  assert.deepEqual(desk.lead(topic.question), {
    title: topic.title, url: topic.url, quote: topic.quote, date: topic.date, kind: 'feed'
  });
});

test('an unchanged refresh preserves the content timestamp and waits for the next check', async t => {
  const store = new Store(':memory:');
  const [topic] = await feedTopics({ news: async () => aggregate }, now);
  let time = now, calls = 0;
  const responses = [[topic], [{ ...topic, url: topic.url + '?utm_source=feed' }], []];
  const desk = new TopicDesk(store, async () => responses[calls++], () => time);
  t.after(async () => { await desk.close(); store.close(); });

  assert.deepEqual(desk.snapshot().topics, []);
  await desk.pending;
  assert.equal(desk.snapshot().generatedAt, now);
  time += 5 * 60000;
  assert.equal(desk.snapshot().state, 'refreshing');
  await desk.pending;
  assert.deepEqual(desk.snapshot(), { state: 'ready', generatedAt: now, topics: [topic] });
  time += 5 * 60000;
  desk.snapshot();
  await desk.pending;
  assert.deepEqual(desk.snapshot(), { state: 'ready', generatedAt: now, topics: [topic] });
  assert.equal(calls, 3);
});

test('an outage keeps recent topics during backoff and clears expired topics from view', async t => {
  const store = new Store(':memory:');
  const [topic] = await feedTopics({ news: async () => aggregate }, now);
  let time = now, calls = 0;
  const desk = new TopicDesk(store, async () => { calls++; throw new Error('offline'); }, () => time);
  t.after(async () => { await desk.close(); store.close(); });
  store.prepare('INSERT INTO search_topics VALUES(1,?,?)').run(now, JSON.stringify([topic]));
  desk.snapshot();
  await desk.pending;
  assert.deepEqual(desk.snapshot(), { state: 'unavailable', generatedAt: now, topics: [topic] });
  assert.equal(calls, 1);
  time += 3 * 24 * 3600000;
  assert.deepEqual(desk.snapshot().topics, []);
  assert.equal(desk.lead(topic.hint), null);
});
