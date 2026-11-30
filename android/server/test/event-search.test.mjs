import assert from 'node:assert/strict';
import { test } from 'node:test';
import { eventSearch } from '../src/event-search.mjs';
import { searchEngines } from '../src/search-engines.mjs';

const article = (title, publisher, link, time = '2026-11-29T02:00:00.000Z') =>
  ({ title, publisher, link, time, timeKind: time && 'published', summary: 'Conservative coalition seeks majority in Madrid' });
const first = article('Spain election: conservative coalition wins', 'Wire A', 'https://a.example/report');
const second = article('Madrid awaits coalition after Spain votes', 'Journal B', 'https://b.example/story');

function fixture(engines) {
  return eventSearch({ sources: async () => new Map(), engines, now: Date.now, reader: { remember: () => null } });
}
async function pages(search, query) {
  return Array.fromAsync(search(new URLSearchParams({ q: query })));
}

test('stream delivers evidence before a slow engine, merges duplicate discovery, and resumes the final revision', async () => {
  const gate = Promise.withResolvers();
  let calls = 0;
  const search = fixture([
    { name: 'one', read: async () => [first, { ...first, title: 'Spain election in another year', time: '2020-01-01', link: 'https://a.example/archive' }] },
    { name: 'two', read: async () => { calls++; await gate.promise; return [{ ...first, link: first.link + '?utm_medium=rss' }, second]; } }
  ]);
  const stream = search(new URLSearchParams({ q: '西班牙大选' }));
  const initial = (await stream.next()).value;
  const early = initial.articles.length ? initial : (await stream.next()).value;
  assert.equal(early.complete, false);
  assert.equal(early.articles.length, 1);
  gate.resolve();
  const final = (await Array.fromAsync(stream)).at(-1);
  assert.ok(final.complete && final.revision > early.revision);
  assert.deepEqual(final.articles.map(a => a.publisher).sort(), ['Journal B', 'Wire A']);
  assert.deepEqual(final.articles.find(a => a.publisher === 'Wire A').via, ['one', 'two']);
  const ids = new Set(final.articles.map(a => a.id));
  for (const view of final.views) for (const group of view.groups ?? []) assert.ok(group.items.every(id => ids.has(id)));
  assert.ok(final.views.find(v => v.id === 'brief').evidence.every(e => ids.has(e.ref) && e.field === 'summary'));
  assert.deepEqual((await pages(search, '西班牙大选')).at(-1), final);
  assert.equal(calls, 1);
});

test('one and zero publisher views, undated reports, upstream failure and invalid input are distinct', async () => {
  const search = fixture([{ name: 'ok', read: async () => [{ ...first, time: null, timeKind: null }] },
    { name: 'down', read: async () => { throw Error(); } }, { name: 'off', disabled: true }]);
  const page = (await pages(search, 'Spain')).at(-1);
  assert.deepEqual(page.views.map(v => v.id), ['timeline', 'brief']);
  assert.equal(page.views[0].groups[0].title, '日期未提供');
  assert.equal(page.unavailable, 1);
  assert.deepEqual(page.engines.map(e => e.state), ['ok', 'failed', 'disabled']);
  assert.equal((await pages(search, 'xylophone')).at(-1).views.length, 0);
  for (const params of ['q=', 'q=the', 'q=1&q=2', 'q=ok&url=https://example.com', 'q=' + 'x'.repeat(101)]) {
    await assert.rejects(search(new URLSearchParams(params)).next(), { status: 400 });
  }
});

test('Google and Bing retain publishers and original targets, API providers normalize references without fetching articles', async () => {
  const link = 'https://journal.example/story';
  const google = '<rss><channel><item><title>A story - Journal</title><link>https://news.google.com/rss/articles/abc</link><source>Journal</source></item></channel></rss>';
  const bing = '<rss xmlns:News="urn:bing"><channel><item><title>A story</title><News:Source>Journal on MSN</News:Source><link>http://www.bing.com/news/apiclick.aspx?url=' +
    encodeURIComponent(link) + '</link></item></channel></rss>';
  const engines = searchEngines(async url => {
    assert.equal(url.searchParams.get('q'), '检索 & news');
    return url.hostname === 'news.google.com' ? google : bing;
  }, { WORKBENCH_BAIDU_SEARCH_KEY: 'test', WORKBENCH_BRAVE_SEARCH_KEY: 'test' }, async url =>
    String(url).includes('baidubce') ? { references: [{ title: 'A story', url: link, website: 'Journal' }] } :
      { results: [{ title: 'A story', url: link, profile: { name: 'Journal' }, page_age: '2026-11-29' }] });
  const rows = await Promise.all(engines.map(e => e.read('检索 & news').then(r => r[0])));
  assert.ok(rows.every(r => r.publisher === 'Journal' && r.title === 'A story'));
  assert.ok(rows.slice(1).every(r => r.link === link));
  assert.equal(rows[3].timeKind, 'indexed');
});
