import assert from 'node:assert/strict';
import { test } from 'node:test';
import { planSearch } from '../src/query-plan.mjs';
import { eventSearch } from '../src/event-search.mjs';
import { searchCanvas } from '../src/search-canvas.mjs';
import { knowledgeEngines } from '../src/search-engines.mjs';

test('open queries generate different tasks and compare named subjects without requiring a catalog of events', () => {
  assert.deepEqual(planSearch('固态电池和锂离子电池有什么区别？').subjects, ['固态电池', '锂离子电池']);
  for (const [q, intent] of [['京都三日游', 'travel'], ['什么是光合作用', 'learn'], ['开源笔记工具', 'tools'],
    ['西班牙大选', 'event'], ['月面照片', 'media'], ['城市更新', 'explore']]) {
    const p = planSearch(q);
    assert.equal(p.intent, intent);
    assert.ok(p.queries.length > 1);
  }
});

test('streamed page patches reference exact excerpts; missed fields stay empty and following a snapshot needs no second search', async () => {
  let plans = 0;
  const plan = planSearch('Alpha vs Beta');
  const providers = p => p.subjects.map(subject => ({ name: 'Doc ' + subject, subject, read: async () => [{
    title: subject, summary: subject + (subject === 'Alpha' ? ' consists of fibers. Used for weaving.' : ' has a different shape.'),
    publisher: 'Library', link: 'https://library.example/' + subject, time: null, kind: 'document'
  }] }));
  const search = eventSearch({ sources: async () => new Map(), engines: [], extraEngines: providers, reader: {}, now: Date.now,
    modelPlan: async () => { plans++; return { ...plan, layout: ['matrix'] }; } });
  const params = new URLSearchParams({ q: 'Alpha vs Beta', mode: 'explore' });
  const frames = await Array.fromAsync(search(params));
  const first = frames[0], last = frames.at(-1);
  assert.equal(first.type, 'page');
  assert.equal(last.complete, true);
  for (let index = 1; index < frames.length; index++) assert.equal(frames[index].baseRevision, frames[index - 1].revision);
  const final = (await Array.fromAsync(search(params)))[0];
  assert.equal(plans, 1);
  assert.equal(final.canvas.planner, 'model');
  const matrix = final.canvas.blocks.find(b => b.id === 'matrix');
  assert.equal(matrix.cells.length, 2);
  assert.ok(matrix.rows.find(r => r.label === '结构与原理').values.Alpha);
  assert.equal(matrix.rows.find(r => r.label === '结构与原理').values.Beta, undefined);
  for (const e of final.canvas.evidence) {
    const a = final.articles.find(a => a.id === e.source_id);
    assert.ok(a.summary.includes(e.text));
  }
});

test('similar concept queries reuse planning but keep relevant modifiers separate', async () => {
  let reads = 0;
  const search = eventSearch({ sources: async () => new Map(), now: Date.now, reader: {}, engines: [
    { name: 'provider', read: async () => { reads++; return []; } }
  ] });
  for (const q of ['什么是光合作用？', '光合作用是什么', '弱光下的光合作用是什么']) {
    const frames = await Array.fromAsync(search(new URLSearchParams({ q, mode: 'explore' })));
    assert.equal(frames[0].query, q);
  }
  assert.equal(reads, 2);
});

test('numeric differences point to both sources and do not infer a corrected value', () => {
  const articles = ['投票率为42%', '投票率约为48%'].map((summary,i) =>
    ({ id: String(i), title: '选举', summary, time: '2026-11-30', publisher: String(i), via: [], link: 'https://news.example/' + i }));
  const canvas = searchCanvas(planSearch('选举'), articles, [articles], Date.now());
  assert.deepEqual(canvas.blocks.find(b => b.id === 'differences').cells[0].refs, ['0.0', '1.0']);
});

test('targeted document search returns original passages and dates only when known', async () => {
  const engines = knowledgeEngines(planSearch('什么是光合作用'), null, async url => {
    assert.equal(url.hostname, 'zh.wikipedia.org');
    assert.equal(url.searchParams.get('gsrsearch'), '光合作用');
    return { query: { pages: [{ title: '光合作用', extract: '<b>叶绿体</b>中的过程。', fullurl: 'https://zh.wikipedia.org/wiki/Test' }] } };
  });
  const doc = (await engines[0].read())[0];
  assert.equal(doc.summary, '叶绿体中的过程。');
  assert.equal(doc.time, null);
});
