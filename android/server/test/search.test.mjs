import test from 'node:test';
import assert from 'node:assert/strict';
import { searchView } from '../src/search-view.mjs';
import { collectPassages, bindResult } from '../src/search.mjs';

const docs = [
  { title: 'Manufacturer A', url: 'https://example.org/a', snippet: 'Up to 20 hours of video playback.' },
  { title: 'Manufacturer B', url: 'https://example.net/b', snippet: 'Up to 22 hours of video playback.' }
];

test('keeps engine evidence and collapses duplicate tracking links', () => {
  const passages = [];
  collectPassages([...docs, { ...docs[0], url: docs[0].url + '?utm_source=test#top' },
    { ...docs[1], url: 'javascript:alert(1)' }], passages);
  assert.equal(passages.length, 2);
  assert.equal(passages[0].quote, docs[0].snippet);
});

test('comparison requires evidence for the measurement on each side', () => {
  const passages = [];
  collectPassages(docs, passages);
  const spec = { kind: 'comparison', subjects: ['A','B'], rows: [{ label: '播放时长', cells: [
    { subject: 'A', text: '最长 20 小时', refs: [{ id: 1, quote: docs[0].snippet }] },
    { subject: 'B', text: '最长 22 小时', refs: [{ id: 2, quote: docs[1].snippet }, { id: 999, quote: docs[1].snippet }] }
  ] }] };
  assert.equal(bindResult(spec, passages).rows[0].cells[1].sources[0].url, docs[1].url);
  spec.rows[0].cells[1].refs = [{ id: 1, quote: docs[0].snippet }];
  assert.deepEqual(bindResult(spec, passages).rows, []);
});

test('binds the exact excerpt to the correct subject and orders columns consistently', () => {
  const passages = [];
  collectPassages(docs, passages);
  const a = { subject: 'Manufacturer A', text: '20 小时', refs: [{ id: 1, quote: '20 hours of video playback' }] };
  const b = { subject: 'Manufacturer B', text: '22 小时', refs: [{ id: 2, quote: '22 hours of video playback' }] };
  const spec = { kind: 'comparison', subjects: [a.subject, b.subject], rows: [{ label: '播放', cells: [b, a] }] };
  const [row] = bindResult(spec, passages).rows;
  assert.deepEqual(row.cells.map(cell => cell.subject), spec.subjects);
  assert.equal(row.cells[0].sources[0].quote, a.refs[0].quote);
  a.refs = [{ id: 1, quote: '20 hours of streaming' }];
  assert.deepEqual(bindResult(spec, passages).missing, ['播放']);
  a.text = b.text;
  a.refs = b.refs;
  assert.equal(bindResult(spec, passages).rows.length, 0);
});

test('a matching numeral with a conflicting duration unit is insufficient', () => {
  const passages = [];
  collectPassages(docs, passages);
  const cell = { text: '可播放 20 分钟', refs: [{ id: 1, quote: docs[0].snippet }] };
  assert.deepEqual(bindResult({ kind: 'answer', rows: [{ label: '时长', cells: [cell] }] }, passages).rows, []);
});

test('requires the requested publisher even when a reseller repeats its figures', () => {
  const passages = [];
  collectPassages(docs, passages);
  const spec = { kind: 'answer', sourceDomains: ['example.net'], rows: [{ label: '播放时长',
    cells: [{ text: '20 小时', refs: [{ id: 1, quote: docs[0].snippet }] }] }] };
  assert.equal(bindResult(spec, passages).rows.length, 0);
  assert.equal(bindResult(spec, passages, 'official playback site:example.org').rows.length, 1);
});

test('one event edition keeps cross-year milestones while excluding earlier elections', () => {
  const passages = [];
  collectPassages(docs, passages);
  const cells = [{ text: '记录了表决结果', refs: [{ id: 1, quote: docs[0].snippet }] }];
  const spec = { kind: 'timeline', timelineScope: 'singleOccurrence', rows: [
    { label: '2023-07-23', anchor: '2023-07-23', edition: '2023 大选', cells },
    { label: '2026-12-06', anchor: '2026-12-06', edition: '2026 大选', cells },
    { label: '2027-01-04', anchor: '2026-12-06', edition: '2026 大选', cells }
  ] };
  assert.deepEqual(bindResult(spec, passages, 'Spain election').rows.map(r => r.label), ['2026-12-06', '2027-01-04']);
  assert.equal(bindResult(spec, passages, '2023 Spain election').scope, '2023 大选');
  assert.equal(bindResult(spec, passages, '2019 Spain election').rows.length, 0);
});

test('the same evidence can drive distinct server-authored interactions', () => {
  const rows = [{ label: '2023-09-27', cells: [{ subject: '甲' }] }, { label: '2023-09-29', cells: [{ subject: '乙' }] }];
  const seq = { type: 'sequence', rows: rows.map(row => row.label).reverse() };
  const compare = { type: 'beside', title: '两轮表决', children: rows.map(row => ({ type: 'fact', row: row.label })) };
  const alternatives = { type: 'choose', children: [seq, compare] };
  const view = searchView(alternatives, rows);
  assert.equal(view.type, 'choose');
  assert.deepEqual(view.children.map(node => node.type), ['sequence', 'beside']);
  assert.deepEqual(view.children[0].rows, rows.map(row => row.label));
  assert.equal(searchView({ type: 'sources', row: '未通过核对' }, rows), null);
  assert.equal(searchView({ type: 'fact', row: rows[0].label, subject: '第三方' }, rows), null);
  assert.equal(searchView({ type: 'html', html: '<p>text</p>' }, rows), null);
});

test('a generated chart may only plot bound measurements in the same unit', () => {
  const rows = [{ label: '续航', cells: [{ subject: 'A', text: '最长 20 小时。' }, { subject: 'B', text: '最长 22 小时。' }] }];
  const bars = { type: 'bars', row: '续航', unit: '小时', values: [{ subject: 'B', value: 22 }, { subject: 'A', value: 20 }] };
  assert.deepEqual(searchView(bars, rows).children.map(c => c.value), [20, 22]);
  assert.equal(searchView({ ...bars, unit: '分钟' }, rows), null);
  bars.values[0].value = 24;
  assert.equal(searchView(bars, rows), null);
});
