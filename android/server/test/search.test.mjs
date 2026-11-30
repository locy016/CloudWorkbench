import test from 'node:test';
import assert from 'node:assert/strict';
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
